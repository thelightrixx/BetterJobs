package de.lightrixx.betterjobs.world;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;

import java.util.BitSet;

/** Eine Markierung reist mit dem Chunk. Pro 16³-Abschnitt sind höchstens 512 Byte Nutzdaten nötig. */
final class PlacedBlocks {
    private PlacedBlocks() { }

    static boolean mark(Block block, boolean placed) {
        var data = block.getChunk().getPersistentDataContainer();
        var key = new NamespacedKey("betterjobs", "placed_" + (block.getY() >> 4));
        int position = (block.getX() & 15) | ((block.getZ() & 15) << 4) | ((block.getY() & 15) << 8);
        var stored = data.get(key, PersistentDataType.BYTE_ARRAY);
        if (stored == null && !placed) return false;
        var bits = stored == null ? new BitSet() : BitSet.valueOf(stored);
        boolean previous = bits.get(position);
        if (previous != placed) {
            bits.set(position, placed);
            if (bits.isEmpty()) data.remove(key);
            else data.set(key, PersistentDataType.BYTE_ARRAY, bits.toByteArray());
        }
        return previous;
    }
}
