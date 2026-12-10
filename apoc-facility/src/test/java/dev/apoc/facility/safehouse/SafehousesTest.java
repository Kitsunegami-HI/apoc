package dev.apoc.facility.safehouse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class SafehousesTest {
    @Test
    void theOnesThatAreOnAreSaved() {
        Safehouses data = new Safehouses();
        assertEquals(LongSet.of(), Safehouses.load(data.save(new CompoundTag(), null), null).on);
        data.on.add(new BlockPos(100, 64, -40).asLong());
        data.on.add(new BlockPos(-29_000_000, -60, 29_000_000).asLong());
        assertEquals(data.on, Safehouses.load(data.save(new CompoundTag(), null), null).on);
    }
}
