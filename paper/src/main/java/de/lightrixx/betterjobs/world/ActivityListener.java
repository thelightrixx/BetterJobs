package de.lightrixx.betterjobs.world;

import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.Work;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Item;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.function.BiConsumer;

public final class ActivityListener implements Listener {
    private final BiConsumer<Player, Work> record;

    public ActivityListener(BiConsumer<Player, Work> record) {
        this.record = record;
    }

    private void count(Player player, ActivityType type) {
        if (player != null && type != null && player.getGameMode() == GameMode.SURVIVAL
                && player.hasPermission("betterjobs.use")) {
            record.accept(player, new Work(type));
        }
    }

    static ActivityType blockType(Material material) {
        return switch (material) {
            case OAK_LOG, DARK_OAK_LOG, PALE_OAK_LOG, POPLAR_LOG, SPRUCE_LOG, JUNGLE_LOG, ACACIA_LOG,
                    BIRCH_LOG, MANGROVE_LOG, CHERRY_LOG, CRIMSON_STEM, WARPED_STEM -> ActivityType.BREAK_LOG;
            case COAL_ORE, COPPER_ORE, IRON_ORE, GOLD_ORE, LAPIS_ORE, REDSTONE_ORE, DIAMOND_ORE,
                    EMERALD_ORE, DEEPSLATE_COAL_ORE, DEEPSLATE_COPPER_ORE, DEEPSLATE_IRON_ORE,
                    DEEPSLATE_GOLD_ORE, DEEPSLATE_LAPIS_ORE, DEEPSLATE_REDSTONE_ORE, DEEPSLATE_DIAMOND_ORE,
                    DEEPSLATE_EMERALD_ORE, NETHER_GOLD_ORE, NETHER_QUARTZ_ORE, ANCIENT_DEBRIS -> ActivityType.BREAK_ORE;
            default -> null;
        };
    }

    static boolean mature(BlockState state) {
        return switch (state.getType()) {
            case WHEAT, POTATOES, CARROTS, BEETROOTS, NETHER_WART, COCOA ->
                    state.getBlockData() instanceof Ageable crop && crop.getAge() == crop.getMaximumAge();
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (blockType(block.getType()) != null) PlacedBlocks.mark(block, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) moved(block, event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) moved(block, event.getDirection());
    }

    private void moved(Block block, BlockFace direction) {
        if (blockType(block.getType()) != null) PlacedBlocks.mark(block.getRelative(direction), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void harvest(BlockDropItemEvent event) {
        var state = event.getBlockState();
        ActivityType type = blockType(state.getType());
        if (type != null && PlacedBlocks.mark(event.getBlock(), false)) return;
        if (event.getItems().isEmpty()) return;
        if (type != null) count(event.getPlayer(), type);
        else if (mature(state)) count(event.getPlayer(), ActivityType.HARVEST);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        var stack = item.getItemStack();
        count(event.getPlayer(), switch (stack.getType()) {
            case COD, SALMON, PUFFERFISH, TROPICAL_FISH -> ActivityType.CATCH_FISH;
            case ENCHANTED_BOOK, NAME_TAG, NAUTILUS_SHELL, SADDLE -> ActivityType.CATCH_TREASURE;
            case BOW, FISHING_ROD -> stack.getEnchantments().isEmpty() ? null : ActivityType.CATCH_TREASURE;
            default -> null;
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hunt(EntityDeathEvent event) {
        if (event.getEntity() instanceof Monster monster
                && monster.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL) {
            count(monster.getKiller(), ActivityType.HUNT);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void breed(EntityBreedEvent event) {
        if (event.getEntity() instanceof Animals && event.getBreeder() instanceof Player player) {
            count(player, ActivityType.BREED);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void shear(PlayerShearEntityEvent event) {
        if (event.getEntity() instanceof Sheep) count(event.getPlayer(), ActivityType.SHEAR);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explore(PlayerMoveEvent event) {
        if (event instanceof PlayerTeleportEvent) return;
        var from = event.getFrom();
        var to = event.getTo();
        int x = to.getBlockX() >> 9;
        int z = to.getBlockZ() >> 9;
        if (x == (from.getBlockX() >> 9) && z == (from.getBlockZ() >> 9)) return;
        var player = event.getPlayer();
        if (player.getGameMode() != GameMode.SURVIVAL || !player.hasPermission("betterjobs.use")
                || player.isInsideVehicle() || player.isFlying() || player.isGliding()
                || from.getWorld() != to.getWorld() || from.distanceSquared(to) > 16) return;
        record.accept(player, new Work(ActivityType.EXPLORE, new Work.Region(to.getWorld().getUID(), x, z)));
    }
}
