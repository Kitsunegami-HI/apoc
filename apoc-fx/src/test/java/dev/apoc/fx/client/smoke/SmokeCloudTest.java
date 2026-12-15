package dev.apoc.fx.client.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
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

    @Test
    void smokePayloadsRoundTripAndEnvelopeGrowsAndFades() {
        FxPayloads.AddSmoke add = new FxPayloads.AddSmoke(7, 1.5, -60.0, 4.25, 4.5f, 3.0f, 0x4C9A52, 1.6f, 2.5f, 300, 40);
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
}
