package de.lightrixx.betterjobs.command;

import de.lightrixx.betterjobs.BetterJobsPlugin;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Reward;
import de.lightrixx.betterjobs.storage.PayoutJournal.Entry;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Rechte, Argumentzahl und Spielerpflicht prüft die gemeinsame FamilienBefehle-Schicht. */
public final class JobsCommand implements TabExecutor {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM. HH:mm:ss").withZone(ZoneId.systemDefault());
    private final BetterJobsPlugin plugin;

    public JobsCommand(BetterJobsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        var settings = plugin.settings();
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "version" -> plugin.send(sender, "version", Map.of(
                    "version", plugin.getPluginMeta().getVersion(), "paper", plugin.getServer().getMinecraftVersion(),
                    "java", Integer.toString(Runtime.version().feature())));
            case "list" -> {
                plugin.send(sender, "list-header", Map.of("limit", Integer.toString(settings.maxActive())));
                for (var job : settings.catalogue().available()) {
                    plugin.send(sender, "job-line", Map.of("job", job.id(), "name", job.name(), "description", job.description()));
                }
                if (settings.catalogue().available().isEmpty()) plugin.send(sender, "empty");
                if (sender instanceof Player) plugin.send(sender, "menu-hint");
            }
            case "menu" -> plugin.menu().open((Player) sender);
            case "payments" -> {
                var player = ((Player) sender).getUniqueId();
                plugin.storage(sender, "Buchungsverlauf", storage -> storage.journal().history(player), entries -> {
                    plugin.send(sender, "payments-header");
                    var now = Instant.now();
                    for (var entry : entries) {
                        showPayment(sender, entry, now);
                    }
                    if (entries.isEmpty()) plugin.send(sender, "empty");
                });
            }
            case "info", "join", "top" -> {
                String id = args[1].toLowerCase(Locale.ROOT);
                var job = settings.catalogue().find(id).filter(JobDefinition::enabled);
                if (job.isEmpty()) {
                    plugin.send(sender, "unknown-job", Map.of("job", id));
                    return true;
                }
                var definition = job.orElseThrow();
                if (args[0].equalsIgnoreCase("top")) {
                    plugin.storage(sender, "Rangliste", storage -> storage.top(id), ranking -> {
                        plugin.send(sender, "top-header", Map.of("name", definition.name()));
                        int rank = 0;
                        for (var row : ranking) {
                            plugin.send(sender, "top-line", Map.of("rank", Integer.toString(++rank),
                                    "name", row.name(), "xp", Long.toString(row.xp()),
                                    "level", Integer.toString(Reward.level(row.xp()))));
                        }
                        if (ranking.isEmpty()) plugin.send(sender, "empty");
                    });
                } else if (args[0].equalsIgnoreCase("info")) {
                    plugin.send(sender, "job-info", Map.of("job", id, "name", definition.name(),
                            "description", definition.description(), "state", "beitretbar",
                            "activities", String.join(", ", definition.activities().stream()
                                    .map(type -> settings.messages().get("activity-" + type.name().toLowerCase(Locale.ROOT)))
                                    .sorted().toList())));
                    plugin.send(sender, "reward", plugin.menu().rewardValues(definition));
                } else {
                    var player = ((Player) sender).getUniqueId();
                    plugin.storage(sender, "Jobbeitritt", storage -> storage.join(player, id, settings.maxActive()), result -> {
                        switch (result) {
                            case JOINED -> plugin.send(sender, "joined", Map.of("name", definition.name()));
                            case ALREADY_JOINED -> plugin.send(sender, "already-joined");
                            case LIMIT_REACHED -> plugin.send(sender, "limit-reached");
                        }
                    });
                }
            }
            case "leave" -> {
                String id = args[1].toLowerCase(Locale.ROOT);
                try {
                    JobDefinition.requireId(id);
                } catch (IllegalArgumentException invalid) {
                    plugin.send(sender, "unknown-job", Map.of("job", id));
                    return true;
                }
                var player = ((Player) sender).getUniqueId();
                plugin.storage(sender, "Jobaustritt", storage -> storage.leave(player, id), left ->
                        plugin.send(sender, left ? "left" : "not-joined", Map.of("job", id)));
            }
            case "profile" -> {
                var player = ((Player) sender).getUniqueId();
                plugin.storage(sender, "Jobprofil", storage -> storage.list(player), memberships -> {
                    plugin.send(sender, "profile-header", Map.of("count", Integer.toString(memberships.size()),
                            "limit", Integer.toString(plugin.settings().maxActive())));
                    for (var membership : memberships) {
                        plugin.send(sender, "profile-line", Map.of("job", membership.job(),
                                "name", plugin.settings().catalogue().displayName(membership.job())));
                        plugin.send(sender, "progress", plugin.menu().progressValues(membership));
                        plugin.settings().catalogue().find(membership.job()).filter(JobDefinition::enabled)
                                .ifPresentOrElse(job -> {
                                    plugin.send(sender, "wage", Map.of("wage", plugin.format(job.reward().wage(membership.xp()))));
                                    plugin.menu().advancement(job.reward(), membership.xp(), true).ifPresent(sender::sendMessage);
                                }, () -> plugin.send(sender, "paused"));
                    }
                    if (memberships.isEmpty()) plugin.send(sender, "empty");
                });
            }
            case "reload" -> plugin.reloadSettings(sender);
            case "diagnostics" -> plugin.diagnostics(sender);
            default -> plugin.send(sender, "standard-unbekannt", Map.of("eingabe", args[0], "befehl", "/betterjobs help"));
        }
        return true;
    }

    void showPayment(CommandSender sender, Entry entry, Instant now) {
        plugin.send(sender, "payment", Map.of("date", DATE.format(entry.created()),
                "state", entry.paid() ? "gebucht" : "offen", "amount", plugin.format(entry.amount()),
                "id", entry.transaction().toString()));
        if (entry.paid()) return;

        String reason = switch (entry.lastResult()) {
            case null -> entry.attempts() == 0 ? "payment-queued" : "payment-unconfirmed";
            case "BALANCE_LIMIT" -> "payment-limit";
            case "READ_ONLY" -> "payment-denied";
            case "INVALID" -> "payment-invalid";
            default -> "payment-unconfirmed";
        };
        String state = plugin.settings().messages().get(reason);
        if (entry.retryAt() == null) {
            plugin.send(sender, "payment-unknown", Map.of("state", state));
        } else if (entry.retryAt().isAfter(now)) {
            plugin.send(sender, "payment-wait", Map.of("state", state, "date", DATE.format(entry.retryAt())));
        } else {
            plugin.send(sender, "payment-due", Map.of("state", state));
        }
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && List.of("info", "join", "top", "leave").contains(args[0].toLowerCase(Locale.ROOT))) {
            return plugin.settings().catalogue().available().stream().map(JobDefinition::id)
                    .filter(id -> id.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
