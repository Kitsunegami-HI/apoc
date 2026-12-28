package dev.apoc.companion.client.render;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PalmTest {
    @Test void wristSupportsTheVisibleLowerEdgeOnTheRequestedSide() {
        var right = box(-.28, 1.25, .53);
        var left = box(.28, 1.25, .53);
        var origin = Palm.shoulder(1, false);
        assertNull(Palm.cradle(List.of(right), origin, 1, true, null));
        var target = Palm.cradle(List.of(left, right), origin, 1, true, null);
        assertTrue(target.y < left.box().minY && target.x > .28);
        assertNull(Palm.cradle(List.of(), origin, 1, false, null));
    }

    @Test void cuppingTracksBothSidesWithEitherSleeveWidth() {
        for (boolean slim : new boolean[]{false, true}) {
            for (double height : new double[]{1.15, 1.32, 1.44}) {
                var a = Palm.reach(List.of(), Palm.shoulder(-1, slim), -1, slim, false,
                        new Vec3(-.25, height, .54), 1, null, 1);
                var b = Palm.reach(List.of(), Palm.shoulder(1, slim), 1, slim, false,
                        new Vec3(.25, height, .54), 1, null, 1);
                assertEquals(a.yaw(), -b.yaw(), .001);
                assertEquals(a.pitch(), b.pitch(), .001);
                assertEquals(a.stretch(), b.stretch(), .001);
                assertTrue(a.stretch() > 0 && a.aim().x < 0 && b.aim().x > 0);
            }
        }
    }

    private static Palm.Surface box(double side, double y, double z) {
        return new Palm.Surface(new AABB(side - .05, y - .05, z, side + .05, y + .05, z + .09), true);
    }

    @Test void bothArmsFollowHeightAndMirrorThePickedSide() {
        for (boolean slim : new boolean[]{true, false}) {
            var ears = List.of(box(-.20, 1.5, .58), box(.20, 1.5, .58));
            var right = Palm.solve(ears, -1, slim, true, 0, 1, null, 1);
            var left = Palm.solve(ears, 1, slim, true, 0, 1, null, 1);
            assertTrue(right.aim().x < 0 && left.aim().x > 0);
            assertEquals(left.yaw(), -right.yaw(), .001);
            assertTrue(right.pitch() < -1.57);
            var tail = Palm.solve(List.of(box(-.24, .8, .45)), -1, slim, false, 0, 1, null, 1);
            assertTrue(tail.pitch() > right.pitch());
        }
    }

    @Test void anOccluderStopsThePalmImmediatelyEvenDuringSmoothing() {
        var target = box(-.27, 1.4, .72);
        var open = Palm.solve(List.of(target), -1, false, true, 0, 1, null, 1);
        var blocked = Palm.solve(List.of(target, new Palm.Surface(new AABB(-2, 0, .36, 2, 2.5, .46), false)),
                -1, false, true, 0, 1, open.aim(), .02);
        assertTrue(blocked.stretch() < open.stretch());
        Vec3 tip = Palm.direction(blocked.pitch(), blocked.yaw()).scale(Palm.LENGTH * blocked.stretch());
        assertTrue(tip.z < .36);
    }

    @Test void tailTargetStaysBoundedAndMissingGeometryReleases() {
        assertNull(Palm.solve(List.of(), -1, false, false, 0, 1, null, 1));
        assertEquals(1, Palm.tailHand(List.of(box(.25, .81, .4)), -1));
        assertEquals(-1, Palm.tailHand(List.of(box(-.23, .76, .42)), 1));
        assertEquals(-1, Palm.tailHand(List.of(box(.02, .69, .42)), -1));
        var old = new Vec3(-.31, .81, .52);
        var reach = Palm.solve(List.of(box(.12, 1, .65)), -1, true, false, 1, 1, old, .1);
        assertTrue(reach.aim().distanceTo(old) < .1);
        assertTrue(reach.stretch() <= 1.26f);
    }
}
