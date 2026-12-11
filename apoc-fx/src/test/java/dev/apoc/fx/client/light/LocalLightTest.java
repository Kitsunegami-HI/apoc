package dev.apoc.fx.client.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class LocalLightTest {
    @Test
    void pointAndSpotValidationAndDistanceFade() {
        LocalLight p = LocalLight.point(new Vec3(1, 2, 3), 0xFF1810, 12f, 1.2f, 0.9f, 0.6f);
        assertTrue(p.sound());
        assertEquals(1.2f, p.seen(10), 1e-6);
        assertEquals(1.2f, p.seen(LocalLight.NEAR), 1e-6);
        assertEquals(0.6f, p.seen((LocalLight.NEAR + LocalLight.FAR) / 2.0), 1e-6);
        assertEquals(0f, p.seen(LocalLight.FAR), 1e-6);
        assertEquals(2.0f, LocalLight.point(Vec3.ZERO, 0xFFFFFF, 10f, 5.0f, 1f, 0f).seen(0), 1e-6);

        assertFalse(LocalLight.point(new Vec3(Double.NaN, 0, 0), 0xFFFFFF, 10f, 1f, 1f, 0f).sound());
        assertFalse(LocalLight.point(Vec3.ZERO, 0xFFFFFF, 0.05f, 1f, 1f, 0f).sound());
        assertFalse(LocalLight.point(Vec3.ZERO, 0xFFFFFF, LocalLight.MAX_RADIUS + 1f, 1f, 1f, 0f).sound());
        assertFalse(LocalLight.point(Vec3.ZERO, 0xFFFFFF, 10f, 0f, 1f, 0f).sound());

        LocalLight spot = LocalLight.spot(Vec3.ZERO, Vec3.ZERO, 40f, 20f, 0xD4EEFF, 10f, 1f, 0.5f, 0.3f);
        assertTrue(spot.sound());
        assertEquals(new Vec3(0, -1, 0), spot.direction());
        assertTrue(spot.innerCos() >= spot.outerCos());
    }

    @Test
    void flickerCurveIsDeterministicSafeAndVaried() {
        long seed = FlickerCurve.seedOf(40, -57, 7);
        assertEquals(FlickerCurve.sample(seed, 12.34, false), FlickerCurve.sample(seed, 12.34, false), 1e-6);

        float min = 1f, max = 0f;
        for (int i = 0; i < 600; i++) {
            float v = FlickerCurve.sample(seed, i * 0.05, false);
            assertTrue(v >= 0f && v <= 1f);
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        assertTrue(min < 0.10f, "expected dark intervals, min=" + min);
        assertTrue(max > 0.75f, "expected bright flicker peaks, max=" + max);

        float prev = FlickerCurve.sample(seed, 0.0, true);
        for (int i = 1; i <= 200; i++) {
            float cur = FlickerCurve.sample(seed, i * 0.05, true);
            assertTrue(cur >= 0f && cur <= 1f);
            assertTrue(Math.abs(cur - prev) < 0.05f, "hideFlash mode must be smooth, delta=" + Math.abs(cur - prev));
            prev = cur;
        }
    }

    @Test
    void voxelMaskIndexingCoversUniqueSlotsWithinBounds() {
        int total = VoxelMask.texWidth() * VoxelMask.texHeight();
        assertEquals(48 * 32 * 48, total);
        Set<Integer> seen = new HashSet<>(total);
        for (int y = 0; y < VoxelMask.HEIGHT; y++) {
            for (int z = 0; z < VoxelMask.SIDE; z++) {
                for (int x = 0; x < VoxelMask.SIDE; x++) {
                    int idx = VoxelMask.index(x, y, z);
                    assertTrue(idx >= 0 && idx < total);
                    assertTrue(seen.add(idx));
                }
            }
        }
        assertEquals(total, seen.size());
    }
}
