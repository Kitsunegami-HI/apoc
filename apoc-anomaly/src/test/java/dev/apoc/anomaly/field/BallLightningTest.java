package dev.apoc.anomaly.field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** The way ball lightning goes round its route. */
class BallLightningTest {
    private static final List<Vec3> ROUND = List.of(new Vec3(0, 1, 0), new Vec3(8, 1, 0), new Vec3(8, 3, 6), new Vec3(0, 1, 6));
    private static final double STEP = 0.09;

    private static double length(List<Vec3> route) {
        double all = 0;
        for (int i = 0; i < route.size(); i++) all += route.get(i).distanceTo(route.get((i + 1) % route.size()));
        return all;
    }

    /** From each tick to the next it goes no further than its speed, and never turns sharply: also where the last point leads back to the first. */
    @Test
    void itGoesSmoothly() {
        for (List<Vec3> route : List.of(ROUND, List.of(new Vec3(0, 0, 0), new Vec3(5, 0, 0)))) {
            double all = length(route);
            Vec3 before = BallLightning.along(route, -STEP), at = BallLightning.along(route, 0);
            for (double d = STEP; d < 2 * all; d += STEP) {
                Vec3 next = BallLightning.along(route, d);
                assertTrue(next.distanceTo(at) <= STEP + 1.0e-9, "a jump of " + next.distanceTo(at) + " at " + d);
                Vec3 turned = next.subtract(at).subtract(at.subtract(before));
                assertTrue(turned.length() < STEP * 0.3, "a sharp turn of " + turned.length() + " at " + d);
                before = at;
                at = next;
            }
        }
    }

    /** It comes by every point, in their order, and round to the first again; on a straight stretch it is on the line. */
    @Test
    void itComesByEveryPoint() {
        double all = length(ROUND), so = 0;
        for (int i = 0; i < ROUND.size(); i++) {
            Vec3 point = ROUND.get(i), next = ROUND.get((i + 1) % ROUND.size());
            assertTrue(BallLightning.along(ROUND, so).distanceTo(point) < 0.6, "it cuts the corner at " + point);
            double leg = point.distanceTo(next);
            assertTrue(BallLightning.along(ROUND, so + leg / 2).distanceTo(point.lerp(next, 0.5)) < 1.0e-6, "it is off the line after " + point);
            so += leg;
        }
        assertTrue(BallLightning.along(ROUND, 3).distanceTo(BallLightning.along(ROUND, 3 + 5 * all)) < 1.0e-6, "it does not come round");
        assertTrue(BallLightning.along(ROUND, 3).distanceTo(BallLightning.along(ROUND, 3 - all)) < 1.0e-6, "nor back");
    }

    /** Points that are all one are one place, not a division by nothing. */
    @Test
    void aRouteOfOnePlaceStaysThere() {
        Vec3 there = new Vec3(3, 4, 5);
        assertEquals(there, BallLightning.along(List.of(there, there, there), 17));
    }
}
