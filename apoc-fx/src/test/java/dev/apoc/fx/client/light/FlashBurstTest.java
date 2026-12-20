package dev.apoc.fx.client.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

class FlashBurstTest {
    @Test
    void payloadRoundTrip() {
        FxPayloads.FlashBurst payload = new FxPayloads.FlashBurst(12.5, 65.25, -8.75, 11.0f, 1.15f, 5);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.FlashBurst.STREAM_CODEC.encode(buf, payload);
        FxPayloads.FlashBurst decoded = FxPayloads.FlashBurst.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(payload, decoded);
    }

    @Test
    void singleBurstPeaksFastAndRecoversOverQuarterSecond() {
        FlashBurstClient.Timeline tl = new FlashBurstClient.Timeline();
        int slot = tl.add(5.5, 64.2, 7.5, 11.0f, 1.15f, 5, 100.0, false);
        assertEquals(0, slot);

        float peak = tl.slot(slot).power(100.4);
        float mid = tl.slot(slot).power(102.5);
        float late = tl.slot(slot).power(104.5);
        float done = tl.slot(slot).power(105.0);

        assertTrue(peak > 0.9f, "peak right after detonation should be bright, got " + peak);
        assertTrue(mid < peak && mid > late && late > 0f, "burst must decay monotonically over 0.25s");
        assertEquals(0f, done, 1e-6f, "5-tick (0.25s) burst must return to 0 at t+5");
        assertFalse(tl.prune(105.0));
    }

    @Test
    void hideLightningFlashSuppressesBurst() {
        FlashBurstClient.Timeline tl = new FlashBurstClient.Timeline();
        assertEquals(-1, tl.add(0, 64, 0, 11.0f, 1.15f, 5, 10.0, true));
        assertFalse(tl.prune(10.5));
    }

    @Test
    void rapidNineBangCoalescesBelowThreeHertz() {
        FlashBurstClient.Timeline tl = new FlashBurstClient.Timeline();
        int sharpPeaksInSecond = 0;
        double lastPeak = -100.0;
        // Simulate 9-Bang popping every 6 ticks for 48 ticks at nearly the same location.
        for (int pop = 0; pop < 9; pop++) {
            double t = pop * 6.0;
            int slot = tl.add(4.5 + pop * 0.05, 64.2, 4.5, 9.0f, 0.9f, 4, t, false);
            assertEquals(0, slot, "co-located 9-Bang pops should reuse one slot");
            if (tl.slot(slot).lastPeakTick > lastPeak + 1e-6) {
                if (t < 20.0) sharpPeaksInSecond++;
                if (lastPeak >= 0.0) {
                    assertTrue(tl.slot(slot).lastPeakTick - lastPeak >= FlashBurstClient.MIN_REIGNITE_TICKS - 1e-6,
                            "re-ignition peaks must stay at least MIN_REIGNITE_TICKS apart");
                }
                lastPeak = tl.slot(slot).lastPeakTick;
            }
        }
        assertTrue(sharpPeaksInSecond <= 2,
                "any 1-second window must have < 3 sharp brightness peaks (photosensitivity), saw " + sharpPeaksInSecond);
    }

    @Test
    void nineBangGlowStaysLitBetweenPops() {
        FlashBurstClient.Timeline tl = new FlashBurstClient.Timeline();
        int lightUps = 0;
        boolean dark = true;
        // 9-Bang: a pop every 6 ticks for 48 ticks, sampled four times a tick.
        for (int step = 0; step <= 70 * 4; step++) {
            double t = step / 4.0;
            if (step % 24 == 0 && t <= 48.0) tl.add(4.5 + step / 24 * 0.05, 64.2, 4.5, 9.0f, 0.9f, 4, t, false);
            float p = tl.slot(0).power(t);
            if (t >= 7.0 && t <= 48.0) {
                assertTrue(p > 0.3f, "the coalesced glow must not drop toward dark between pops, got " + p + " at " + t);
            }
            if (dark && p > 0.2f) {
                lightUps++;
                dark = false;
            }
            if (!dark && p < 0.02f) dark = true;
        }
        assertTrue(lightUps <= 2, "dark-to-lit changes over the whole 9-Bang must stay under 3, saw " + lightUps);
        assertEquals(0f, tl.slot(0).power(70.0), 1e-6f);
        assertFalse(tl.prune(70.0));
    }
}
