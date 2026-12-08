package dev.apoc.fx.client.dissolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class DissolveTest {
    @Test
    void everyNameParses() {
        for (String name : DissolveShape.NAMES) assertNotNull(DissolveShape.parse(name), name);
        assertNull(DissolveShape.parse("nonsense"));
        assertTrue(DissolveShape.parse("implode").inward());
        assertEquals(DissolveShape.Kind.SPHERE, DissolveShape.parse("implode").kind());
        assertEquals(1, DissolveShape.noise().rough(), "noise has no front to fray");
        assertEquals(1, DissolveShape.sweep(0, 1, 0).rough(7).rough(), "rough is clamped to 0–1");
    }

    @Test
    void survivesTheWire() {
        DissolveShape shape = DissolveShape.point(1.5, 2, -3).reversed().rough(0.6f);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.DissolveEntity sent = new FxPayloads.DissolveEntity(42, shape, 60, 0xFF5A28, 17, true);
        FxPayloads.DissolveEntity.STREAM_CODEC.encode(buf, sent);
        assertEquals(sent, FxPayloads.DissolveEntity.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void blocksSurviveTheWire() {
        FxPayloads.DissolveBlocks sent = new FxPayloads.DissolveBlocks(new BlockPos(-3, 60, 7), new BlockPos(40, 70, 9),
                List.of(new BlockPos(-3, 60, 7), new BlockPos(40, 70, 9)), List.of(1, 4242), DissolveShape.sweep(0, -1, 0), 40, 0xFF5A28, true);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.DissolveBlocks.STREAM_CODEC.encode(buf, sent);
        assertEquals(sent, FxPayloads.DissolveBlocks.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    /** Detail follows how many blocks dissolve at once on the client, coarser as there are more. */
    @Test
    void moreBlocksAreCutCoarser() {
        assertEquals(DissolveMesh.Detail.FINE, DissolveMesh.Detail.forBlocks(1));
        assertEquals(DissolveMesh.Detail.FINE, DissolveMesh.Detail.forBlocks(16));
        assertEquals(DissolveMesh.Detail.TEXEL, DissolveMesh.Detail.forBlocks(17));
        assertEquals(DissolveMesh.Detail.COARSE, DissolveMesh.Detail.forBlocks(100));
        assertEquals(DissolveMesh.Detail.CHUNKY, DissolveMesh.Detail.forBlocks(1000));
        assertEquals(DissolveMesh.Detail.CHUNKY, DissolveMesh.Detail.CHUNKY.coarser());
        // A whole block at the finest is 6144 cells: the budget holds 16 of them, and about 1000 at the coarsest.
        assertEquals(16, GhostBlocks.CELL_BUDGET / (6 * 32 * 32));
        assertTrue(GhostBlocks.CELL_BUDGET / (6 * 4 * 4) >= 1000);
    }

    /** At the start nothing is gone and nothing glows yet; at the end everything is gone. */
    @Test
    void thresholdRunsFromNothingToEverything() {
        Dissolve d = new Dissolve(DissolveShape.noise(), 100, 20, 0);
        assertEquals(-Dissolve.WIDTH, d.threshold(100), 1e-6);
        assertEquals(0, Dissolve.heat(0, d.threshold(100)), "a cell of the lowest value glows before the start");
        assertEquals(1, d.threshold(120), 1e-6);
        assertEquals(1, d.threshold(200), 1e-6);
        assertFalse(d.gone(119.9f));
        assertTrue(d.gone(120));
    }

    @Test
    void heatPeaksAtTheEdge() {
        assertEquals(1, Dissolve.heat(0.5f + 1e-6f, 0.5f), 1e-3);
        assertEquals(0, Dissolve.heat(0.5f, 0.5f), "a cell at the threshold is already gone");
        assertEquals(0, Dissolve.heat(0.5f + Dissolve.WIDTH, 0.5f));
        assertTrue(Dissolve.heat(0.52f, 0.5f) > Dissolve.heat(0.54f, 0.5f));
    }

    /** A clean sweep downwards takes the top first and the bottom last. */
    @Test
    void sweepGoesTheWayItPoints() {
        Dissolve d = new Dissolve(DissolveShape.sweep(0, -1, 0).rough(0), 0, 20, 0);
        d.include(-0.5f, 0, -0.5f);
        d.include(0.5f, 2, 0.5f);
        assertEquals(0, d.value(0, 2, 0, 0.5f), 1e-5);
        assertEquals(0.5f, d.value(0.3f, 1, -0.2f, 0.5f), 1e-5);
        assertEquals(1, d.value(0, 0, 0, 0.5f), 1e-5);
    }

    /** A sphere from the middle takes the middle first; turned round, it takes the outside first. */
    @Test
    void sphereGrowsFromItsPoint() {
        Dissolve out = new Dissolve(DissolveShape.sphere(0.5f, 0.5f, 0.5f).rough(0), 0, 20, 0);
        Dissolve in = new Dissolve(DissolveShape.sphere(0.5f, 0.5f, 0.5f).reversed().rough(0), 0, 20, 0);
        for (Dissolve d : new Dissolve[] {out, in}) {
            d.include(0, 0, 0);
            d.include(2, 2, 2);
        }
        assertEquals(0, out.value(1, 1, 1, 0), 1e-5);
        assertEquals(1, out.value(2, 2, 2, 0), 1e-5);
        assertEquals(1, in.value(1, 1, 1, 0), 1e-5);
        assertEquals(0, in.value(0, 0, 0, 0), 1e-5);
    }

    /** Roughness mixes the noise into the front: 0 is the plain front, 1 the noise alone. */
    @Test
    void roughnessFraysTheFront() {
        Dissolve clean = new Dissolve(DissolveShape.sweep(1, 0, 0).rough(0), 0, 20, 0);
        Dissolve noisy = new Dissolve(DissolveShape.sweep(1, 0, 0).rough(1), 0, 20, 0);
        for (Dissolve d : new Dissolve[] {clean, noisy}) {
            d.include(0, 0, 0);
            d.include(1, 1, 1);
        }
        assertEquals(0.25f, clean.value(0.25f, 0.5f, 0.5f, 0.9f), 1e-5);
        assertEquals(0.9f, noisy.value(0.25f, 0.5f, 0.5f, 0.9f), 1e-5);
    }

    /** The texture noise is spread evenly, so about the same area goes every tick. */
    @Test
    void noiseIsEven() {
        int[] tenths = new int[10];
        int n = 0;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                float v = DissolveNoise.uv((x + 0.5f) / 64, (y + 0.5f) / 64, 64, 64);
                assertTrue(v >= 0 && v <= 1, "out of range: " + v);
                tenths[Math.min(9, (int) (v * 10))]++;
                n++;
            }
        }
        for (int i = 0; i < 10; i++) assertEquals(0.1, tenths[i] / (double) n, 0.03, "tenth " + i);
        for (int i = 0; i < 100; i++) {
            float v = DissolveNoise.at(i * 0.37f, i * 0.11f, -i * 0.23f);
            assertTrue(v >= 0 && v <= 1, "out of range: " + v);
        }
    }

    @Test
    void glowGetsHotterAndBrighterTowardsTheEdge() {
        int cool = DissolveGlow.argb(0xFF5A28, 0.1f), hot = DissolveGlow.argb(0xFF5A28, 1);
        assertTrue((hot >>> 24) > (cool >>> 24), "the edge should be more opaque");
        assertTrue((hot >> 8 & 0xFF) > (cool >> 8 & 0xFF), "the edge should lean to white");
    }
}
