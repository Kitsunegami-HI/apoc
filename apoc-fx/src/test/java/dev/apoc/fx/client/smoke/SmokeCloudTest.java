package dev.apoc.fx.client.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SmokeCloudTest {
    @Test
    void validatesFiniteDimensionsAndDistanceFade() {
        SmokeCloud dense = SmokeCloud.dense(new Vec3(0, 64, 10), 4f, 3f, 0xE6EAEF, 1.8f, 2f, 1f);
        assertTrue(dense.sound());
        assertEquals(1f, dense.seen(10), 1e-6);
        assertEquals(0.5f, dense.seen((SmokeCloud.NEAR + SmokeCloud.FAR) * 0.5), 1e-6);
        assertEquals(0f, dense.seen(SmokeCloud.FAR + 1), 1e-6);

        SmokeCloud badPos = SmokeCloud.haze(new Vec3(Double.NaN, 64, 0), 3f, 2f, 0xC8BE64, 1f, 0f);
        assertFalse(badPos.sound());
        assertFalse(SmokeCloud.dense(Vec3.ZERO, 0f, 3f, 0xFFFFFF, 1f, 0f, 0f).sound());
        assertFalse(SmokeCloud.dense(Vec3.ZERO, 4f, 3f, 0xFFFFFF, 0f, 0f, 0f).sound());
    }
}
