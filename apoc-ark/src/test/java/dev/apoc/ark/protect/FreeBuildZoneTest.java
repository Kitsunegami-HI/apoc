package dev.apoc.ark.protect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class FreeBuildZoneTest {
    private static final FreeBuildZone ZONE = new FreeBuildZone(Level.OVERWORLD, 10, -20, 5);

    @Test
    void readsTheConfigForm() {
        assertEquals(Optional.of(ZONE), FreeBuildZone.parse("minecraft:overworld 10 -20 5"));
        assertEquals(Optional.of(ZONE), FreeBuildZone.parse("  minecraft:overworld   10 -20  5 "));
        assertEquals("minecraft:overworld 10 -20 5", ZONE.toString());
        assertEquals(Optional.of(ZONE), FreeBuildZone.parse(ZONE.toString()));
    }

    @Test
    void refusesWhatIsNotAZone() {
        assertTrue(FreeBuildZone.parse("").isEmpty());
        assertTrue(FreeBuildZone.parse("minecraft:overworld 10 -20").isEmpty());
        assertTrue(FreeBuildZone.parse("minecraft:overworld 10 -20 5 7").isEmpty());
        assertTrue(FreeBuildZone.parse("minecraft:overworld 10.5 -20 5").isEmpty());
        assertTrue(FreeBuildZone.parse("minecraft:overworld 10 -20 -1").isEmpty());
        assertTrue(FreeBuildZone.parse("Not A Dimension 10 -20 5").isEmpty());
    }

    @Test
    void edgeIsInclusiveAndHeightIsUnlimited() {
        // Straight out, the edge is the radius itself.
        assertTrue(ZONE.contains(Level.OVERWORLD, new BlockPos(15, 64, -20)));
        assertFalse(ZONE.contains(Level.OVERWORLD, new BlockPos(16, 64, -20)));
        assertTrue(ZONE.contains(Level.OVERWORLD, new BlockPos(10, 64, -25)));
        assertFalse(ZONE.contains(Level.OVERWORLD, new BlockPos(10, 64, -26)));
        // Diagonally: 3² + 4² = 5² is in, 4² + 4² > 5² is out.
        assertTrue(ZONE.contains(Level.OVERWORLD, new BlockPos(13, 64, -16)));
        assertFalse(ZONE.contains(Level.OVERWORLD, new BlockPos(14, 64, -16)));
        // A column, bottom of the world to the top.
        assertTrue(ZONE.contains(Level.OVERWORLD, new BlockPos(10, -64, -20)));
        assertTrue(ZONE.contains(Level.OVERWORLD, new BlockPos(10, 319, -20)));
    }

    @Test
    void onlyItsOwnDimension() {
        assertFalse(ZONE.contains(Level.NETHER, new BlockPos(10, 64, -20)));
    }

    @Test
    void farCoordinatesDoNotOverflow() {
        FreeBuildZone wide = new FreeBuildZone(Level.OVERWORLD, 0, 0, 30_000_000);
        assertTrue(wide.contains(Level.OVERWORLD, new BlockPos(29_999_999, 0, 0)));
        assertFalse(wide.contains(Level.OVERWORLD, new BlockPos(-30_000_000, 0, 30_000_000)));
    }
}
