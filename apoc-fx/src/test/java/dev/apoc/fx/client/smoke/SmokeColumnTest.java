package dev.apoc.fx.client.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

class SmokeColumnTest {
    private static final SmokeColumn COLUMN = new SmokeColumn(new Vec3(0, 64, 0), 70, 6.5f, 0xC42B22, 3);
    private static final double BURNING = Double.NEGATIVE_INFINITY;

    @Test
    void itShootsUpToItsHeightAndStaysThere() {
        assertFalse(COLUMN.state(-1, BURNING).any(), "before it is lit");
        float last = 0;
        for (int age = 1; age <= SmokeColumn.GROW_TICKS; age++) {
            SmokeColumn.State state = COLUMN.state(age, BURNING);
            assertTrue(state.top() > last, "it stopped rising at " + age);
            last = state.top();
        }
        assertEquals(70, last, 1e-3);
        assertTrue(COLUMN.state(SmokeColumn.GROW_TICKS / 2.0, BURNING).top() > 35, "it rises fastest at first");
        SmokeColumn.State later = COLUMN.state(200_000, BURNING);
        assertEquals(new SmokeColumn.State(0, 70, 1), later);
    }

    @Test
    void putOutItComesOffTheGroundThinsAndIsGone() {
        SmokeColumn.State before = COLUMN.state(5000, -1), at = COLUMN.state(5000, 0), mid = COLUMN.state(5100, 100);
        assertEquals(1, before.thick(), 1e-6);
        assertEquals(1, at.thick(), 1e-6);
        assertEquals(0, at.bottom(), 1e-6);
        assertEquals(5 * SmokeColumn.RISE, mid.bottom(), 1e-3);
        assertEquals(0.5, mid.thick(), 1e-6);
        assertTrue(COLUMN.state(5190, SmokeColumn.END_TICKS - 10).any());
        assertFalse(COLUMN.state(5200, SmokeColumn.END_TICKS).any());
    }

    @Test
    void itIsSeenFromHundredsOfBlocksAndFadesBeforeItIsCut() {
        assertEquals(1, SmokeColumn.seen(500), 1e-6);
        assertEquals(0.5, SmokeColumn.seen((SmokeColumn.NEAR + SmokeColumn.FAR) / 2), 1e-6);
        assertEquals(0, SmokeColumn.seen(SmokeColumn.FAR), 1e-6);
        assertEquals(0, SmokeColumn.seen(Double.NaN), 1e-6);
        // Height is left out: from high above it is as near as from its foot.
        assertEquals(300, COLUMN.across(new Vec3(180, 900, 240)), 1e-6);
    }

    @Test
    void onlyNumbersThatCanBeDrawnAreSound() {
        assertTrue(COLUMN.sound());
        assertFalse(new SmokeColumn(new Vec3(0, Double.NaN, 0), 70, 6, 0, 0).sound());
        assertFalse(new SmokeColumn(Vec3.ZERO, SmokeColumn.MAX_HEIGHT + 1, 6, 0, 0).sound());
        assertFalse(new SmokeColumn(Vec3.ZERO, 3, 6, 0, 0).sound());
        assertFalse(new SmokeColumn(Vec3.ZERO, 70, 0, 0, 0).sound());
        assertFalse(new SmokeColumn(Vec3.ZERO, Float.NaN, 6, 0, 0).sound());
    }

    @Test
    void onlyThePartOfTheScreenItIsInIsDrawn() {
        Matrix4f viewProj = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9f, 0.05f, 192)
                .lookAt(0, 0, 0, 0, 0, 1, 0, 1, 0);
        SmokeColumn.State whole = COLUMN.state(5000, BURNING);
        Vector2f still = new Vector2f();
        // Past the far plane (192), 300 blocks ahead: a narrow strip in the middle, its foot below the horizon by its height.
        ColumnRenderer.Box far = ColumnRenderer.box(COLUMN, whole, still, new Vec3(0, 66, -300), viewProj);
        assertNotNull(far, "a column past the far plane is drawn");
        assertTrue(far.x1() - far.x0() > 0.01 && far.x1() - far.x0() < 0.06, "a narrow strip: " + far);
        assertTrue(far.x0() < 0.5 && far.x1() > 0.5 && far.y0() < 0.5 && far.y1() > 0.6 && far.y1() < 0.8, "in the middle: " + far);
        assertNull(ColumnRenderer.box(COLUMN, whole, still, new Vec3(0, 66, 300), viewProj), "behind the camera");
        assertNull(ColumnRenderer.box(COLUMN, whole, still, new Vec3(400, 66, -100), viewProj), "off to the side");
        assertEquals(ColumnRenderer.Box.ALL, ColumnRenderer.box(COLUMN, whole, still, new Vec3(0, 70, 0), viewProj), "around the camera");
        // The wind leans it over: its top is further over than its foot.
        ColumnRenderer.Box leaning = ColumnRenderer.box(COLUMN, whole, new Vector2f(SmokeColumn.LEAN, 0), new Vec3(0, 66, -300), viewProj);
        assertTrue(leaning.x0() < far.x0() - 0.005 && leaning.x1() < far.x1() + 0.03, "leaning (screen x runs against world x here): " + leaning);
    }

    /** The shader works out the hull and the rise by itself: with the same numbers. */
    @Test
    void theShaderHasTheSameNumbers() throws Exception {
        String shader = Files.readString(Path.of(System.getProperty("apoc.resources", "src/main/resources"),
                "assets/apoc_fx/shaders/core/smoke_column.fsh"));
        assertTrue(shader.contains("const float RISE = " + SmokeColumn.RISE + ";"));
        assertTrue(shader.contains("const float SWAY = " + ColumnRenderer.SWAY + ";"));
    }

    @Test
    void theWindGoesRoundWithoutAJump() {
        for (long time : new long[] {0, 71_999, 72_000, 144_000, 9_000_000_000L}) {
            double a = SmokeColumn.wind(time), b = SmokeColumn.wind(time + 1);
            double turn = Math.abs(Math.atan2(Math.sin(b - a), Math.cos(b - a)));
            assertTrue(turn < 2e-4, "it jumped by " + turn + " at " + time);
        }
        assertTrue(Math.abs(SmokeColumn.wind(18_000) - Math.PI / 2) < 1e-6);
    }

    @Test
    void smokeStandsStillWhileTheClockIsSetBackForLagButNotForANewWorld() {
        SteadyTime time = new SteadyTime();
        time.read(1000, 0.5f);
        time.read(990, 0.2f);
        assertEquals(500.5, time.since(500), 1e-9);
        time.read(1000, 0.4f);
        assertEquals(500.5, time.since(500), 1e-9);
        time.read(1001, 0);
        assertEquals(501, time.since(500), 1e-9);
        time.read(100, 0);
        assertEquals(50, time.since(50), 1e-9);
    }

    @Test
    void payloadsComeThroughWhole() {
        FxPayloads.AddColumn add = new FxPayloads.AddColumn(300, 1.5, 64, -2.25, 70, 6.5f, 0xC42B22, 41.5f, -5000, Long.MAX_VALUE);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.AddColumn.STREAM_CODEC.encode(buf, add);
        assertEquals(add, FxPayloads.AddColumn.STREAM_CODEC.decode(buf));
        FxPayloads.EndColumn end = new FxPayloads.EndColumn(300, 123_456_789_012L);
        FxPayloads.EndColumn.STREAM_CODEC.encode(buf, end);
        assertEquals(end, FxPayloads.EndColumn.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }
}
