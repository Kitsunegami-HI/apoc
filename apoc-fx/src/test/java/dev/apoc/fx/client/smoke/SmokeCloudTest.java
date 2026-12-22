package dev.apoc.fx.client.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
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

    @Test
    void smokePayloadsRoundTripAndEnvelopeGrowsAndFades() {
        FxPayloads.AddSmoke add = new FxPayloads.AddSmoke(7, 1.5, -60.0, 4.25, 4.5f, 3.0f, 0x4C9A52, 1.6f, 2.5f, 123456L, 300);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.AddSmoke.STREAM_CODEC.encode(buf, add);
        FxPayloads.AddSmoke decoded = FxPayloads.AddSmoke.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(add, decoded);

        FxPayloads.RemoveSmoke rem = new FxPayloads.RemoveSmoke(7);
        ByteBuf rBuf = Unpooled.buffer();
        FxPayloads.RemoveSmoke.STREAM_CODEC.encode(rBuf, rem);
        assertEquals(rem, FxPayloads.RemoveSmoke.STREAM_CODEC.decode(rBuf));
        assertEquals(0, rBuf.readableBytes());

        var start = SmokeClouds.envelope(0.0, 200);
        var mid = SmokeClouds.envelope(40.0, 200);
        var tail = SmokeClouds.envelope(180.0, 200);
        var done = SmokeClouds.envelope(200.0, 200);
        assertEquals(0f, start.densityScale(), 1e-6);
        assertEquals(1f, mid.densityScale(), 1e-6);
        assertEquals(1f, mid.radiusScale(), 1e-6);
        assertTrue(tail.densityScale() > 0f && tail.densityScale() < 1f);
        assertEquals(0f, done.densityScale(), 1e-6);
    }

    @Test
    void frustumCullingAndSightlinePriorityUnderCap() {
        Matrix4f viewProj = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16f / 9f, 0.05f, 256f)
                .lookAt(0, 0, 0, 0, 0, 1, 0, 1, 0);
        Vec3 cam = Vec3.ZERO;
        Vec3 forward = new Vec3(0, 0, 1);

        List<SmokeCloud> candidates = new ArrayList<>();
        // 5 clouds completely behind the camera (z = -6..-10).
        for (int i = 0; i < 5; i++) {
            candidates.add(SmokeCloud.dense(new Vec3(0, 0, -6.0 - i), 2f, 2f, 0xFFFFFF, 1.5f, 1f, i));
        }
        // 1 cloud enveloping the camera.
        SmokeCloud enveloping = SmokeCloud.dense(new Vec3(0, 0, 0.5), 2f, 2f, 0x111111, 1.5f, 1f, 10);
        candidates.add(enveloping);
        // 18 peripheral clouds inside FOV, closer than the dead-ahead clouds below.
        for (int i = 0; i < 9; i++) {
            double z = 12.0 + i * 0.7;
            candidates.add(SmokeCloud.dense(new Vec3(7.0, 0, z), 2f, 2f, 0x222222, 1.5f, 1f, 20 + i));
            candidates.add(SmokeCloud.dense(new Vec3(-7.0, 0, z), 2f, 2f, 0x222222, 1.5f, 1f, 40 + i));
        }
        // 2 dead-ahead sightline-blocking clouds further out (z = 35 and z = 45).
        SmokeCloud aheadNear = SmokeCloud.dense(new Vec3(0, 0, 35.0), 2f, 2f, 0xAAAAAA, 1.5f, 1f, 91);
        SmokeCloud aheadFar = SmokeCloud.dense(new Vec3(0, 0, 45.0), 2f, 2f, 0xBBBBBB, 1.5f, 1f, 92);
        candidates.add(aheadNear);
        candidates.add(aheadFar);

        List<SmokeClouds.Shown> shown = SmokeClouds.selectShown(candidates, cam, forward, viewProj);
        assertEquals(SmokeClouds.MOST, shown.size());
        assertTrue(shown.stream().noneMatch(s -> s.cloud().center().z < 0), "behind-camera clouds must be frustum-culled");
        assertTrue(shown.stream().anyMatch(s -> s.cloud() == enveloping), "enveloping cloud must be kept");
        assertTrue(shown.stream().anyMatch(s -> s.cloud() == aheadNear), "sightline-blocking cloud at z=35 must be kept");
        assertTrue(shown.stream().anyMatch(s -> s.cloud() == aheadFar), "sightline-blocking cloud at z=45 must be kept");

        for (int i = 1; i < shown.size(); i++) {
            assertTrue(shown.get(i - 1).distance() >= shown.get(i).distance(), "must stay sorted back-to-front");
        }
    }

    @Test
    void aCloudPartlyOnScreenIsKeptAndTheMiddleOfTheScreenIsWhereItLooks() {
        Matrix4f viewProj = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16f / 9f, 0.05f, 256f)
                .lookAt(0, 0, 0, 0, 0, 1, 0, 1, 0);
        // Its centre is above the top of the screen (35 degrees up at 10 ahead is 7.0) but its lower part is on it.
        SmokeCloud high = SmokeCloud.dense(new Vec3(0, 8.8, 10), 2f, 4f, 0xFFFFFF, 1.5f, 1f, 1);
        assertEquals(1, SmokeClouds.selectShown(List.of(high), Vec3.ZERO, new Vec3(0, 0, 1), viewProj).size(),
                "a cloud partly on screen must not be culled");

        Vec3 forward = SmokeClouds.forward(new Matrix4f(viewProj).invert());
        assertEquals(1.0, forward.z, 1e-4, "forward from the matrices: " + forward);
    }

    @Test
    void ageKeepsWholeTicksLateInAWorld() {
        long start = 67_108_864L; // 39 days of world time: floats there are 8 ticks apart
        assertEquals(0.5, SteadyTime.since(start, 0.5f, start), 1e-9);
        assertEquals(3.25, SteadyTime.since(start + 3, 0.25f, start), 1e-9);
    }

    @Test
    void depthIsThickestThroughTheMiddleAndNoneBeside() {
        SmokeCloud cloud = SmokeCloud.dense(new Vec3(0, 64, 0), 4.5f, 5f, 0xFFFFFF, 1.55f, 0f, 1);
        double through = cloud.depth(new Vec3(-10, 64, 0), new Vec3(10, 64, 0));
        double toMiddle = cloud.depth(new Vec3(-10, 64, 0), new Vec3(0, 64, 0));
        double edge = cloud.depth(new Vec3(-10, 64, 3.8), new Vec3(10, 64, 3.8));
        double beside = cloud.depth(new Vec3(-10, 64, 5), new Vec3(10, 64, 5));
        assertTrue(through > 4, "a fully grown dense smoke hides what is behind it: " + through);
        assertEquals(through / 2, toMiddle, through * 0.03, "into the middle, about half of it");
        assertTrue(edge > 0 && edge < 1.2, "its thin edge is seen through: " + edge);
        assertEquals(0, beside, 1e-9);
        assertEquals(0, cloud.depth(new Vec3(1, 64, 1), new Vec3(1, 64, 1)), 1e-9);
    }

    @Test
    void grownCloudsMatchTheEnvelopeAndEndWithIt() {
        assertTrue(SmokeCloud.grown(Vec3.ZERO, 4, 4, 0, 1.5f, 0, -1, 100) == null);
        assertTrue(SmokeCloud.grown(Vec3.ZERO, 4, 4, 0, 1.5f, 0, 100, 100) == null);
        SmokeCloud mid = SmokeCloud.grown(Vec3.ZERO, 4, 4, 0, 1.5f, 0, 50, 100);
        assertEquals(4f, mid.radius(), 1e-5);
        assertEquals(1.5f, mid.density(), 1e-5);
        assertEquals(SmokeClouds.envelope(8, 100).densityScale() * 1.5f, SmokeCloud.grown(Vec3.ZERO, 4, 4, 0, 1.5f, 0, 8, 100).density(), 1e-6);
    }
}
