package dev.apoc.fx.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class PoseTest {
    /** Minecraft's yaw: 0 looks south (+z), 90 west (-x), 180 north, -90 east; pitch is positive looking down. */
    @Test
    void looksTheWayMinecraftCountsAngles() {
        assertAngle(0, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(0, 0, 5)).yaw());
        assertAngle(90, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(-5, 0, 0)).yaw());
        assertAngle(180, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(0, 0, -5)).yaw());
        assertAngle(-90, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(5, 0, 0)).yaw());
        assertEquals(45, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(0, -5, 5)).pitch(), 1e-4);
        assertEquals(-45, CameraDirector.Pose.looking(Vec3.ZERO, new Vec3(0, 5, 5)).pitch(), 1e-4);
    }

    /** Turning across north (from 170 to -170) goes the short way, through 180, not back through 0. */
    @Test
    void blendsTheShortWayRound() {
        CameraDirector.Pose a = new CameraDirector.Pose(Vec3.ZERO, 170, 0);
        CameraDirector.Pose b = new CameraDirector.Pose(new Vec3(2, 0, 0), -170, 10);
        CameraDirector.Pose mid = CameraDirector.Pose.lerp(a, b, 0.5f);
        assertAngle(180, mid.yaw());
        assertEquals(5, mid.pitch(), 1e-4);
        assertEquals(new Vec3(1, 0, 0), mid.pos());
    }

    private static void assertAngle(float expected, float actual) {
        assertEquals(0, Mth.wrapDegrees(expected - actual), 1e-3, "expected " + expected + "°, got " + actual + "°");
    }
}
