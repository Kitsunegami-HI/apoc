package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class PlacedBlocksTest {
    @Test
    void bitsAreSetClearedAndKept() {
        PlacedBlocks.Sections s = new PlacedBlocks.Sections();
        BlockPos a = new BlockPos(3, -60, 15);
        BlockPos b = new BlockPos(-1, 200, 0);
        BlockPos sameSectionAsA = new BlockPos(4, -60, 15);
        assertTrue(s.isEmpty());
        assertTrue(s.set(a, true));
        assertFalse(s.set(a, true), "setting a set bit changed something");
        assertTrue(s.set(b, true));
        assertTrue(s.get(a) && s.get(b));
        assertFalse(s.get(sameSectionAsA));
        assertFalse(s.get(a.above(16)), "a bit showed up in another section");

        PlacedBlocks.Sections back = PlacedBlocks.Sections.CODEC.parse(JsonOps.INSTANCE,
                PlacedBlocks.Sections.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow()).getOrThrow();
        assertTrue(back.get(a) && back.get(b) && !back.get(sameSectionAsA));

        assertTrue(s.set(a, false));
        assertFalse(s.set(a, false), "clearing a clear bit changed something");
        assertTrue(s.set(b, false));
        assertTrue(s.isEmpty(), "a section with no bits left was kept");
    }
}
