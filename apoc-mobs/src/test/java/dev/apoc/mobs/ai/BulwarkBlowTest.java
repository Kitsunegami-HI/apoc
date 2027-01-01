package dev.apoc.mobs.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BulwarkBlowTest {
    @Test
    void bothEdgesBelongToTheArc() {
        for (float yaw : new float[] {0, 90, -90, 179, -175, 360}) {
            for (int side : new int[] {-1, 1}) {
                double edge = Math.toRadians(yaw + side * 60), past = Math.toRadians(yaw + side * 60.1);
                assertTrue(BulwarkBlow.inFront(yaw, -4 * Math.sin(edge), 4 * Math.cos(edge)));
                assertFalse(BulwarkBlow.inFront(yaw, -Math.sin(past), Math.cos(past)));
            }
        }
    }

    @Test
    void positiveYawTurnsWest() {
        assertTrue(BulwarkBlow.inFront(90, -1, 0));
        assertFalse(BulwarkBlow.inFront(90, 1, 0));
        assertFalse(BulwarkBlow.inFront(0, 0, -1));
    }
}
