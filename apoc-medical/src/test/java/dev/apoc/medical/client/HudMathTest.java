package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.medical.net.BodyState;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The body HUD's arithmetic. */
class HudMathTest {
    @Test
    void bearingFromWhereThePlayerFaces() {
        // Facing south (yaw 0): something to the south is straight ahead, to the west (-x) on the right.
        assertEquals(0, HudMath.bearing(0, 10, 0), 1e-3);
        assertEquals(90, HudMath.bearing(-10, 0, 0), 1e-3);
        assertEquals(-90, HudMath.bearing(10, 0, 0), 1e-3);
        assertEquals(180, Math.abs(HudMath.bearing(0, -10, 0)), 1e-3);
        // Facing west (yaw 90): west is ahead.
        assertEquals(0, HudMath.bearing(-10, 0, 90), 1e-3);
    }

    @Test
    void painInWords() {
        assertEquals(0, HudMath.painLevel(0.5f));
        assertEquals(1, HudMath.painLevel(1));
        assertEquals(2, HudMath.painLevel(3.5f));
        assertEquals(3, HudMath.painLevel(6));
    }

    @Test
    void partColours() {
        BodyState.PartState full = new BodyState.PartState(10, 10, false, List.of());
        BodyState.PartState heavy = new BodyState.PartState(2, 10, true, List.of());
        BodyState.PartState gone = new BodyState.PartState(0, 10, true, List.of());
        assertEquals(0xFF40B040, HudMath.partColor(full, false));
        assertEquals(0xFF303030, HudMath.partColor(gone, false));
        assertEquals(0xFF7A1010, HudMath.partColor(full, true));
        assertNotEquals(HudMath.partColor(full, false), HudMath.partColor(heavy, false));
    }

    @Test
    void vignetteTakesTheStrongest() {
        List<BodyState.PartState> parts = new ArrayList<>();
        for (int i = 0; i < 7; i++) parts.add(new BodyState.PartState(10, 10, false, List.of()));
        BodyState sound = new BodyState(parts, new BodyState.Feel(0, true, false, 0, 0, 0), BodyState.DownState.NONE);
        assertEquals(0, HudMath.vignette(sound), 1e-6);
        BodyState down = new BodyState(parts, new BodyState.Feel(0, false, false, 0, 0, 1), new BodyState.DownState(true, 80, true, 0, false, 0));
        assertEquals(0.7f, HudMath.vignette(down), 1e-6);
        assertTrue(HudMath.vignette(down) <= 1);
    }

    @Test
    void clock() {
        assertEquals("1:05", HudMath.clock(65));
        assertEquals("0:00", HudMath.clock(-3));
        assertEquals("10:00", HudMath.clock(600));
    }
}
