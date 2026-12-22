package dev.apoc.fx.client.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SpaceWarpsTest {
    private static SpaceWarp at(double x, float radius) {
        return new SpaceWarp(new Vec3(x, 0, 0), radius, 0.5f, 0, 0, 0);
    }

    @Test
    void theOnesThatLookLargestAreDrawn() {
        List<SpaceWarp> all = new ArrayList<>();
        for (int i = 1; i <= 12; i++) all.add(at(i * 8, 2));
        SpaceWarp big = at(100, 40), beyond = at(SpaceWarps.FARTHEST + 10, 2);
        all.add(big);
        all.add(beyond);
        List<SpaceWarp> shown = SpaceWarps.foremost(all, Vec3.ZERO);
        assertEquals(SpaceWarps.MOST, shown.size());
        assertTrue(shown.contains(big), "large and far off");
        assertSame(big, shown.getFirst());
        assertFalse(shown.contains(beyond));
        assertFalse(shown.contains(all.get(11)), "small and far off");
    }

    @Test
    void whatChangesNothingIsLeftOut() {
        assertTrue(at(1, 2).sound());
        assertFalse(at(1, 0).sound());
        assertFalse(at(Double.NaN, 2).sound());
        assertFalse(at(1, 2).scaled(0).sound());
        assertFalse(new SpaceWarp(Vec3.ZERO, 2, 0, 0, 1, 0).sound(), "rings in what is not bent");
    }

    @Test
    void theWorstOfAllIsFelt() {
        Pressure.Source weak = () -> new Pressure.Felt(0.2f, Vec3.ZERO), strong = () -> new Pressure.Felt(3, new Vec3(1, 2, 3));
        assertEquals(Pressure.Felt.NONE, Pressure.worst());
        Pressure.register(weak);
        Pressure.register(strong);
        try {
            assertEquals(new Pressure.Felt(1, new Vec3(1, 2, 3)), Pressure.worst());
            Pressure.unregister(strong);
            assertEquals(0.2f, Pressure.worst().amount());
        } finally {
            Pressure.unregister(weak);
            Pressure.unregister(strong);
        }
    }
}
