package dev.apoc.mobs.ai.water;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class OpenWaterTest {
    private static final double TOP = 63;

    /** Straight down as much as there is over it; at a slant more; from under the water the whole way; to what is over it none. */
    @Test
    void howMuchWaterIsBetween() {
        assertEquals(5, OpenWater.through(new Vec3(0, 73, 0), new Vec3(0, 58, 0), TOP), 1e-9);
        assertEquals(25, OpenWater.through(new Vec3(0, 66, 0), new Vec3(40, 36, 0), 51), 1e-9);
        assertEquals(30, OpenWater.through(new Vec3(0, 60, 0), new Vec3(30, 60, 0), TOP), 1e-9);
        assertEquals(0, OpenWater.through(new Vec3(0, 65, 0), new Vec3(30, 64, 0), TOP), 1e-9);
    }

    /** From a boat what is just under the water two dozen blocks off is behind a good deal of it; from a cliff it is not. */
    @Test
    void theLowerOneIsTheLessOneSees() {
        Vec3 there = new Vec3(24, 62, 0);
        assertTrue(OpenWater.through(new Vec3(0, TOP + 1, 0), there, TOP) > 10);
        assertTrue(OpenWater.through(new Vec3(0, TOP + 40, 0), there, TOP) < 2);
    }
}
