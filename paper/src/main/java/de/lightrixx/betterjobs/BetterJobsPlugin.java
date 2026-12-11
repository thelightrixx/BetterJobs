package de.lightrixx.betterjobs;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import de.lightrixx.betterjobs.command.FamilienBefehle;
import de.lightrixx.betterjobs.command.JobsCommand;
import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.economy.EconomySystemAdapter;
import de.lightrixx.betterjobs.economy.PayoutService;
import de.lightrixx.betterjobs.gui.JobsMenu;
import de.lightrixx.betterjobs.model.Reward;
import de.lightrixx.betterjobs.model.Work;
import de.lightrixx.betterjobs.storage.JobRepository;
import de.lightrixx.betterjobs.update.PluginUpdater;
import de.lightrixx.betterjobs.world.ActivityListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BetterJobsPlugin extends JavaPlugin implements Listener {
    private volatile Settings settings;
    private EconomySystemAdapter economy;
    private PluginUpdater updater;
    private final List<ThreadPoolExecutor> workers = new ArrayList<>();
    private final Map<UUID, List<Work>> actions = new HashMap<>();
    private final Map<UUID, Integer> counts = new HashMap<>();
    private JobsMenu menu;
    private PayoutService payouts;
    private volatile JobRepository repository;
    private HikariDataSource pool;
    private volatile boolean stopping;
    private String databaseState = "wird verbunden";

    @Override public void onEnable() {
        try {
            settings = Settings.load(this);
            economy = new EconomySystemAdapter(getServer());
            var executor = new JobsCommand(this);
            var command = Objects.requireNonNull(getCommand("betterjobs"), "Hauptbefehl fehlt.");
            command.setExecutor(executor);
            command.setTabCompleter(executor);
            updater = PluginUpdater.starten(this, getFile().toPath(), "betterjobs", "betterjobs.update");
            FamilienBefehle.registrieren(this, (sender, key, values) -> settings.send(sender, key, values));
            getServer().getPluginManager().registerEvents(this, this);
            menu = new JobsMenu(this);
            getServer().getPluginManager().registerEvents(menu, this);
            getServer().getPluginManager().registerEvents(new ActivityListener(this::record), this);
            getServer().getScheduler().runTaskTimer(this, () -> {
                flushAll();
                counts.clear();
            }, 100, 100);
            getServer().getScheduler().runTaskTimer(this, () -> {
                if (payouts != null && economy.available()) payouts.poll();
            }, 20, 20);
            var database = settings.database();
            // Pro UUID bleiben Abbau, Beitritt und Austritt in der Reihenfolge des Serverthreads.
            for (int i = 0; i < database.poolSize(); i++) {
                workers.add(new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(128),
                        Thread.ofPlatform().daemon().name("BetterJobs-MySQL-" + i).factory()));
            }
            workers.getFirst().execute(() -> connect(database));
            getSLF4JLogger().info("BetterJobs {} aktiviert. MySQL wird im Hintergrund verbunden.",
                    getPluginMeta().getVersion());
        } catch (Exception failure) {
            getSLF4JLogger().error("BetterJobs konnte nicht aktiviert werden. Konfiguration und EconomySystem prüfen.", failure);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void connect(Settings.Database database) {
        HikariDataSource candidate = null;
        boolean installed = false;
        try {
            var config = new HikariConfig();
            config.setPoolName("BetterJobs");
            config.setJdbcUrl(database.jdbcUrl());
            config.setUsername(database.username());
            config.setPassword(database.password());
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            config.setMaximumPoolSize(database.poolSize());
            config.setMinimumIdle(1);
            config.setConnectionTimeout(database.connectionTimeout());
            config.setInitializationFailTimeout(1);
            config.addDataSourceProperty("connectTimeout", database.connectionTimeout());
            config.addDataSourceProperty("socketTimeout", 10000);
            candidate = new HikariDataSource(config);
            var storage = new JobRepository(candidate);
            storage.initialize();
            synchronized (this) {
                if (stopping) return;
                pool = candidate;
                repository = storage;
                installed = true;
            }
            onServer(() -> {
                databaseState = "bereit";
                payouts = new PayoutService(storage.journal(), economy, workers.getFirst(), this::onServer, getSLF4JLogger());
                getSLF4JLogger().info("BetterJobs-MySQL ist bereit. Schemaversion 2.");
            });
        } catch (Exception failure) {
            getSLF4JLogger().error("BetterJobs-MySQL konnte nicht initialisiert werden. Zugang, TLS und Datenbankrechte prüfen; danach neu starten.", failure);
            onServer(() -> databaseState = "nicht verfügbar");
        } finally {
            if (!installed && candidate != null) candidate.close();
        }
    }

    public Settings settings() {
        return settings;
    }

    public JobsMenu menu() {
        return menu;
    }

    public String format(BigDecimal amount) {
        return economy.format(amount);
    }

    private void record(Player player, Work action) {
        if (repository == null || stopping) return;
        UUID id = player.getUniqueId();
        int count = counts.getOrDefault(id, 0);
        if (count >= 64) return;
        counts.put(id, count + 1);
        actions.computeIfAbsent(id, ignored -> new ArrayList<>()).add(action);
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        flush(event.getPlayer());
    }

    private void flushAll() {
        for (UUID id : List.copyOf(actions.keySet())) {
            Player player = getServer().getPlayer(id);
            if (player != null) flush(player);
            else actions.remove(id);
        }
    }

    private void flush(Player player) {
        UUID id = player.getUniqueId();
        var batch = actions.remove(id);
        if (batch == null) return;
        var catalogue = settings.catalogue();
        String name = player.getName();
        submit(player, "Tätigkeiten für " + id, storage -> storage.work(id, name, catalogue, batch), awards -> {
            var gains = new ArrayList<Component>();
            for (var award : awards) {
                var job = catalogue.find(award.job()).orElseThrow();
                int level = Reward.level(award.totalXp());
                gains.add(settings.render("gain", Map.of("name", job.name(),
                        "xp", Long.toString(award.totalXp() - award.previousXp()), "level", Integer.toString(level),
                        "amount", format(award.amount())), false));
                if (level > Reward.level(award.previousXp())) {
                    send(player, "level-up", Map.of("name", job.name(), "level", Integer.toString(level),
                            "wage", format(job.reward().wage(award.totalXp()))));
                }
            }
            if (!gains.isEmpty()) player.sendActionBar(Component.join(JoinConfiguration.separator(Component.space()), gains));
        });
    }

    public void send(CommandSender sender, String key) {
        settings.send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, String> values) {
        settings.send(sender, key, values);
    }

    @FunctionalInterface
    public interface StorageTask<T> {
        T run(JobRepository repository) throws Exception;
    }

    public <T> void storage(CommandSender sender, String operation, StorageTask<T> task, Consumer<T> success) {
        if (sender instanceof Player player) flush(player);
        submit(sender, operation, task, success);
    }

    private <T> void submit(CommandSender sender, String operation, StorageTask<T> task, Consumer<T> success) {
        JobRepository storage = repository;
        if (storage == null) {
            send(sender, databaseState.equals("wird verbunden") ? "starting" : "unavailable");
            return;
        }
        try {
            int index = sender instanceof Player player ? Math.floorMod(player.getUniqueId().hashCode(), workers.size()) : 0;
            workers.get(index).execute(() -> {
                try {
                    T result = task.run(storage);
                    onServer(() -> {
                        if (!(sender instanceof Player player) || player.isOnline()) success.accept(result);
                    });
                } catch (Exception failure) {
                    getSLF4JLogger().error("BetterJobs-Datenbankauftrag fehlgeschlagen: {}", operation, failure);
                    onServer(() -> {
                        databaseState = "Verbindung gestört";
                        send(sender, "storage-error");
                    });
                }
            });
        } catch (RejectedExecutionException full) {
            getSLF4JLogger().warn("Warteschlange voll. Auftrag abgelehnt: {}", operation);
            send(sender, "busy");
        }
    }

    public void reloadSettings(CommandSender sender) {
        try {
            Settings next = Settings.load(this);
            var update = updater.vorbereiten();
            if (!next.database().equals(settings.database())) {
                throw new IllegalArgumentException("Die Datenbankverbindung wurde geändert; ein Neustart ist erforderlich.");
            }
            flushAll();
            updater.uebernehmen(update);
            settings = next;
        } catch (Exception failure) {
            getSLF4JLogger().warn("BetterJobs-Reload abgebrochen. Die bisherigen Werte bleiben aktiv.", failure);
            send(sender, "reload-error");
            return;
        }
        menu.closeAll();
        send(sender, "reloaded");
    }

    public void diagnostics(CommandSender sender) {
        send(sender, "diagnostics", Map.of(
                "version", getPluginMeta().getVersion(), "economy", economy.available() ? "verbunden" : "nicht verfügbar",
                "database", databaseState, "count", Integer.toString(settings.catalogue().available().size()),
                "limit", Integer.toString(settings.maxActive())));
        if (repository != null) {
            storage(sender, "Verbindungsdiagnose", storage -> {
                storage.ping();
                return storage.journal().pending();
            }, pending -> {
                databaseState = "bereit";
                send(sender, "database-ok");
                send(sender, "pending", Map.of("count", Long.toString(pending)));
            });
        }
    }

    private void onServer(Runnable callback) {
        if (stopping) return;
        try {
            getServer().getScheduler().runTask(this, () -> {
                if (!stopping) callback.run();
            });
        } catch (IllegalPluginAccessException shutdown) {
            getSLF4JLogger().debug("BetterJobs-Rückmeldung beim Abschalten verworfen.", shutdown);
        }
    }

    @EventHandler public void economyDisabled(PluginDisableEvent event) {
        if (event.getPlugin().getName().equals("EconomySystem") && !stopping) {
            getSLF4JLogger().warn("EconomySystem wurde deaktiviert; BetterJobs wird ebenfalls beendet.");
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override public void onDisable() {
        flushAll();
        if (menu != null) menu.closeAll();
        HikariDataSource close;
        synchronized (this) {
            stopping = true;
            repository = null;
            close = pool;
            pool = null;
        }
        if (updater != null) updater.beenden();
        workers.forEach(ThreadPoolExecutor::shutdown);
        if (close != null) {
            Thread.ofPlatform().name("BetterJobs-Abschluss").start(() -> {
                try {
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                    for (var worker : workers) {
                        if (!worker.awaitTermination(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                            getSLF4JLogger().warn("Zeitlimit beim Beenden. {} Aufträge verworfen.", worker.shutdownNow().size());
                        }
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    getSLF4JLogger().warn("Abschluss der Datenbankaufträge unterbrochen.", interrupted);
                } finally {
                    close.close();
                }
            });
        }
    }
}
