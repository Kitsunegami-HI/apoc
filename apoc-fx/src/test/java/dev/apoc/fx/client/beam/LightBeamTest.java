package dev.apoc.fx.client.beam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class LightBeamTest {
    private static LightBeam beam(Vec3 to, float radius, float strength) {
        return new LightBeam(Vec3.ZERO, to, 0.3f, radius, 0xFFFFFF, strength);
    }

    @Test
    void itFadesWithDistanceAndDaylight() {
        LightBeam b = beam(new Vec3(0, 0, 20), 2, 1);
        assertEquals(1, b.seen(10, 0), 1e-6);
        assertEquals(1, b.seen(LightBeam.NEAR, 0), 1e-6);
        assertEquals(0.5f, b.seen((LightBeam.NEAR + LightBeam.FAR) / 2, 0), 1e-6);
        assertEquals(0, b.seen(LightBeam.FAR, 0), 1e-6);
        assertEquals(0, b.seen(1000, 0), 1e-6);
        assertEquals(0.25f, b.seen(10, 1), 1e-6, "a quarter of it at noon");
        assertEquals(1, beam(new Vec3(0, 0, 20), 2, 7).seen(10, 0), 1e-6, "no brighter than full");
    }

    @Test
    void whatCannotBeDrawnIsNot() {
        assertTrue(beam(new Vec3(0, 0, 20), 2, 1).sound());
        assertFalse(beam(Vec3.ZERO, 2, 1).sound(), "nowhere to go");
        assertFalse(beam(new Vec3(0, Double.NaN, 20), 2, 1).sound());
        assertFalse(beam(new Vec3(0, 0, Double.POSITIVE_INFINITY), 2, 1).sound());
        assertFalse(beam(new Vec3(0, 0, 20), Float.NaN, 1).sound());
        assertFalse(beam(new Vec3(0, 0, 20), 0, 1).sound(), "no width");
        assertFalse(beam(new Vec3(0, 0, 20), 2, 0).sound(), "no light");
        assertFalse(beam(new Vec3(0, 0, 20), 2, Float.NaN).sound());
    }
}
