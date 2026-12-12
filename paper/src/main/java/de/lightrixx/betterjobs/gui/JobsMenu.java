package de.lightrixx.betterjobs.gui;

import de.lightrixx.betterjobs.BetterJobsPlugin;
import de.lightrixx.betterjobs.config.Settings;
import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.JobDefinition;
import de.lightrixx.betterjobs.model.Reward;
import de.lightrixx.betterjobs.storage.JobRepository.Membership;
import de.lightrixx.betterjobs.storage.JobRepository.MenuData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class JobsMenu implements Listener {
    private static final int PAGE_SIZE = 21;
    private final BetterJobsPlugin plugin;

    static final class Session implements InventoryHolder {
        final UUID owner;
        final Settings settings;
        final MenuData data;
        final Map<Integer, String> jobs = new HashMap<>();
        final int page;
        final int pages;
        Inventory inventory;
        boolean busy;

        Session(UUID owner, Settings settings, MenuData data, int page, int pages) {
            this.owner = owner;
            this.settings = settings;
            this.data = data;
            this.page = page;
            this.pages = pages;
        }

        @Override public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public JobsMenu(BetterJobsPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        var owner = player.getUniqueId();
        Settings settings = plugin.settings();
        var previous = player.getOpenInventory().getTopInventory();
        plugin.storage(player, "Berufsmenü", storage -> storage.menu(owner, settings.catalogue()), data -> {
            if (settings == plugin.settings() && player.hasPermission("betterjobs.use")
                    && previous.equals(player.getOpenInventory().getTopInventory())) {
                show(player, data, 0);
            }
        });
    }

    private void show(Player player, MenuData data, int page) {
        var memberships = data.memberships();
        var settings = plugin.settings();
        var catalogue = settings.catalogue();
        var entries = new LinkedHashMap<String, Membership>();
        for (var member : memberships) entries.put(member.job(), member);
        for (var job : catalogue.available()) entries.putIfAbsent(job.id(), null);
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        var session = new Session(player.getUniqueId(), settings, data, page, pages);
        var title = settings.render("menu-title", Map.of("count", Integer.toString(memberships.size()),
                "limit", Integer.toString(settings.maxActive()), "page", (page + 1) + "/" + pages), false);
        session.inventory = plugin.getServer().createInventory(session, 54, title);
        var visible = entries.entrySet().stream().skip((long) page * PAGE_SIZE).limit(PAGE_SIZE).toList();
        int columns = visible.size() <= 9 ? 3 : 7;
        for (int i = 0; i < visible.size(); i++) {
            var entry = visible.get(i);
            String id = entry.getKey();
            var member = entry.getValue();
            var job = catalogue.find(id).filter(JobDefinition::enabled);
            var lore = new ArrayList<Component>();
            job.ifPresent(definition -> {
                lore.add(line("menu-description", Map.of("description", definition.description())));
                lore.add(line("reward", rewardValues(definition)));
                lore.add(line("menu-top", Map.of()));
            });
            if (member != null) {
                lore.add(line("progress", progressValues(member)));
                job.ifPresent(definition -> {
                    lore.add(line("wage", Map.of("wage", plugin.format(definition.reward().wage(member.xp())))));
                    advancement(definition.reward(), member.xp(), false).ifPresent(lore::add);
                });
            } else if (data.previousXp().containsKey(id)) {
                job.ifPresent(definition -> lore.add(returning(definition.reward(), data.previousXp().get(id))));
            }
            lore.add(line(member == null ? "menu-join" : job.isPresent() ? "menu-leave" : "menu-inactive", Map.of()));
            Material icon = job.map(definition -> icon(definition.activities().stream().min(Enum::compareTo).orElseThrow()))
                    .orElse(Material.BARRIER);
            int slot = 9 + (9 - columns) / 2 + i / columns * 9 + i % columns;
            session.jobs.put(slot, id);
            var item = item(icon, line("menu-job", Map.of("name", catalogue.displayName(id), "job", id)), lore);
            if (member != null) item.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            session.inventory.setItem(slot, item);
        }
        if (page > 0) button(session, 45, Material.ARROW, "menu-previous");
        button(session, 48, Material.BOOK, "menu-profile");
        button(session, 50, Material.GOLD_INGOT, "menu-payments");
        if (page + 1 < pages) button(session, 53, Material.ARROW, "menu-next");
        player.openInventory(session.inventory);
    }

    public Map<String, String> rewardValues(JobDefinition job) {
        var reward = job.reward();
        return Map.of("xp", Integer.toString(reward.xp()), "wage", plugin.format(reward.base()),
                "increase", plugin.format(reward.increase()));
    }

    public Map<String, String> progressValues(Membership member) {
        int level = Reward.level(member.xp());
        return Map.of("xp", Long.toString(member.xp()), "level", Integer.toString(level),
                "next", level == Reward.MAX_LEVEL ? "Höchstlevel" : Reward.remaining(member.xp()) + " XP bis zum Aufstieg",
                "earned", plugin.format(member.earned()));
    }

    Component returning(Reward reward, long xp) {
        return line("menu-return", Map.of("level", Integer.toString(Reward.level(xp)), "xp", Long.toString(xp),
                "wage", plugin.format(reward.wage(xp))));
    }

    public Optional<Component> advancement(Reward reward, long xp, boolean chat) {
        return reward.nextAdvancement(xp).map(next -> {
            String key = next.actions() == 1 ? "advance-one" : "advance-many";
            var values = Map.of("count", Long.toString(next.actions()), "level", Integer.toString(next.level()),
                    "wage", plugin.format(next.wage()));
            return chat ? plugin.settings().render(key, values) : line(key, values);
        });
    }

    private Component line(String key, Map<String, String> values) {
        return plugin.settings().render(key, values, false).decoration(TextDecoration.ITALIC, false);
    }

    private void button(Session session, int slot, Material material, String key) {
        session.inventory.setItem(slot, item(material, line(key, Map.of()), List.of()));
    }

    private ItemStack item(Material material, Component title, List<Component> lore) {
        var item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(title);
            meta.lore(lore);
        });
        return item;
    }

    private Material icon(ActivityType type) {
        return switch (type) {
            case BREAK_LOG -> Material.OAK_LOG;
            case BREAK_ORE -> Material.DIAMOND_ORE;
            case HARVEST -> Material.WHEAT;
            case CATCH_FISH -> Material.FISHING_ROD;
            case HUNT -> Material.BONE;
            case BREED -> Material.GOLDEN_CARROT;
            case SHEAR -> Material.SHEARS;
            case EXPLORE -> Material.COMPASS;
            case CATCH_TREASURE -> Material.ENCHANTED_BOOK;
        };
    }

    @EventHandler public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Session) event.setCancelled(true);
    }

    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Session session)) return;
        event.setCancelled(true);
        if (session.busy || !(event.getWhoClicked() instanceof Player player)
                || !player.getUniqueId().equals(session.owner)) return;
        int slot = event.getRawSlot();
        ClickType click = event.getClick();
        String action = action(session, slot, click);
        if (action == null) return;
        session.busy = true;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != session) return;
            if (session.settings != plugin.settings() || !player.hasPermission("betterjobs.use")) {
                player.closeInventory();
                return;
            }
            if (action.equals("page")) {
                show(player, session.data, session.page + (slot == 45 ? -1 : 1));
            } else {
                player.closeInventory();
                Objects.requireNonNull(plugin.getCommand("betterjobs")).execute(player, "betterjobs", action.split(" "));
            }
        });
    }

    static String action(Session session, int slot, ClickType click) {
        if (click == ClickType.LEFT) {
            if ((slot == 45 && session.page > 0) || (slot == 53 && session.page + 1 < session.pages)) return "page";
            if (slot == 48) return "profile";
            if (slot == 50) return "payments";
        }
        String id = session.jobs.get(slot);
        if (id == null) return null;
        boolean joined = session.data.memberships().stream().anyMatch(member -> member.job().equals(id));
        if (click == ClickType.RIGHT && joined) return "leave " + id;
        if (click == ClickType.LEFT && !joined) return "join " + id;
        if (click == ClickType.SHIFT_LEFT && session.settings.catalogue().find(id).filter(JobDefinition::enabled).isPresent()) {
            return "top " + id;
        }
        return null;
    }

    public void closeAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Session) player.closeInventory();
        }
    }
}
