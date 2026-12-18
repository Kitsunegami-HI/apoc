package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.companion.client.hub.Bearing;
import org.junit.jupiter.api.Test;

class BearingTest {
    @Test
    void theCompassGoesNorthAlongMinusZAndEastAlongPlusX() {
        assertEquals(0, Bearing.compass(0, -10));
        assertEquals(1, Bearing.compass(10, -10));
        assertEquals(2, Bearing.compass(10, 0));
        assertEquals(3, Bearing.compass(10, 10));
        assertEquals(4, Bearing.compass(0, 10));
        assertEquals(5, Bearing.compass(-10, 10));
        assertEquals(6, Bearing.compass(-10, 0));
        assertEquals(7, Bearing.compass(-10, -10));
        // Nearer one point than the next, it is that point.
        assertEquals(0, Bearing.compass(3, -10));
        assertEquals(1, Bearing.compass(6, -10));
    }

    @Test
    void theArrowIsAsHeFaces() {
        // Facing south (yaw 0): south is ahead, west to the right, north behind, east to the left.
        assertEquals(0, Bearing.relative(0, 10, 0));
        assertEquals(2, Bearing.relative(-10, 0, 0));
        assertEquals(4, Bearing.relative(0, -10, 0));
        assertEquals(6, Bearing.relative(10, 0, 0));
        // Facing north (yaw 180): north ahead, east to the right.
        assertEquals(0, Bearing.relative(0, -10, 180));
        assertEquals(2, Bearing.relative(10, 0, 180));
        assertEquals(1, Bearing.relative(10, -10, 180));
        // Facing east (yaw -90, or 270): east ahead, south to the right, whichever way the yaw is written.
        assertEquals(0, Bearing.relative(10, 0, -90));
        assertEquals(2, Bearing.relative(0, 10, 270));
        assertEquals("↑", Bearing.arrow(0, -10, 180 + 360));
    }
}
