package de.lightrixx.betterjobs.world;

import de.lightrixx.betterjobs.model.ActivityType;
import de.lightrixx.betterjobs.model.Work;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityListenerTest {
    @Test void reifeFeldfruechteUndRohstoffeWerdenUnterschieden() {
        assertEquals(ActivityType.BREAK_LOG, ActivityListener.blockType(Material.POPLAR_LOG));
        assertEquals(ActivityType.BREAK_ORE, ActivityListener.blockType(Material.DEEPSLATE_IRON_ORE));
        assertNull(ActivityListener.blockType(Material.STRIPPED_BIRCH_LOG));
        assertNull(ActivityListener.blockType(Material.IRON_BLOCK));
        var block = mock(BlockState.class);
        var crop = mock(Ageable.class);
        when(block.getType()).thenReturn(Material.WHEAT);
        when(block.getBlockData()).thenReturn(crop);
        when(crop.getMaximumAge()).thenReturn(7);
        when(crop.getAge()).thenReturn(6, 7);
        assertFalse(ActivityListener.mature(block));
        assertTrue(ActivityListener.mature(block));
    }

    @Test void markierungenBleibenJeAbschnittUndPositionGetrennt() {
        var stored = new HashMap<NamespacedKey, byte[]>();
        var data = mock(PersistentDataContainer.class);
        when(data.get(any(), eq(PersistentDataType.BYTE_ARRAY))).thenAnswer(call -> stored.get(call.getArgument(0)));
        doAnswer(call -> stored.put(call.getArgument(0), call.getArgument(2)))
                .when(data).set(any(), eq(PersistentDataType.BYTE_ARRAY), any());
        doAnswer(call -> stored.remove(call.getArgument(0))).when(data).remove(any(NamespacedKey.class));
        var chunk = mock(Chunk.class);
        when(chunk.getPersistentDataContainer()).thenReturn(data);
        var block = mock(Block.class);
        when(block.getChunk()).thenReturn(chunk);
        when(block.getX()).thenReturn(-1);
        when(block.getY()).thenReturn(-1);
        assertFalse(PlacedBlocks.mark(block, true));
        when(block.getY()).thenReturn(15);
        assertFalse(PlacedBlocks.mark(block, false));
        when(block.getY()).thenReturn(-1);
        when(block.getX()).thenReturn(-2);
        assertFalse(PlacedBlocks.mark(block, true));
        when(block.getX()).thenReturn(-1);
        assertTrue(PlacedBlocks.mark(block, false));
        assertFalse(PlacedBlocks.mark(block, false));
        when(block.getX()).thenReturn(-2);
        assertTrue(PlacedBlocks.mark(block, false));
        assertTrue(stored.isEmpty());
    }

    @Test void jagdWertetNurNatuerlicheMonsterMitRechtInSurvival() {
        var work = new ArrayList<Work>();
        var listener = new ActivityListener((player, action) -> work.add(action));
        var event = mock(EntityDeathEvent.class);
        var monster = mock(Monster.class);
        var player = mock(Player.class);
        when(event.getEntity()).thenReturn(monster);
        when(monster.getKiller()).thenReturn(player);
        when(monster.getEntitySpawnReason()).thenReturn(SpawnReason.SPAWNER, SpawnReason.NATURAL);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE, GameMode.SURVIVAL);
        when(player.hasPermission("betterjobs.use")).thenReturn(false, true);
        for (int i = 0; i < 3; i++) listener.hunt(event);
        assertTrue(work.isEmpty());
        listener.hunt(event);
        assertEquals(List.of(new Work(ActivityType.HUNT)), work);
    }
}
