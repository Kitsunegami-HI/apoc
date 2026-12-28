package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BoxesTest {
    /** Round the foredeck, by the fore door into the cabin, along the bench, out aft, round the afterdeck and back. */
    private static final double[][] WAY = {{1.4, 5.2}, {-1.4, 5.2}, {-1.4, 3.4}, {1.4, 3.4}, {1.4, 1.4}, {0.9, 0.6}, {1.6, -0.6}, {1.2, -1.2}, {0, -1.4}, {0, -3}, {1.8, -5.2}, {-1.8, -5.2}, {0, -3}, {0, -1.4}, {0.9, 0.6}, {1.4, 1.4}, {1.4, 3.4}};

    private static AABB box(Vec3 at) {
        return AABB.ofSize(at.add(0, 0.9, 0), 0.6, 1.8, 0.6);
    }

    /** Walks it as a player does, each step on the boat where that then is; the keys are found on the way, or given. */
    private static List<Vec3> walk(boolean sails, List<double[]> keys, List<double[]> found) {
        BoatPose now = new BoatPose(1000, 0, 1000, sails ? 77 : 0);
        Vec3 at = now.out(new Vec3(1.4, BoatShape.DECK, 4.5)), v = Vec3.ZERO;
        boolean ground = true;
        int next = 0;
        List<Vec3> way = new ArrayList<>();
        for (int i = 0; i < 1200; i++) {
            BoatPose prev = now;
            if (sails) now = now.moved(0.3, 0.02 * Math.cos(i * 0.1), 0.2, Math.sin(i * 0.01));
            at = now.out(prev.in(at));
            v = now.turnOut(prev.turnIn(v));
            Vec3 local = now.in(at);
            double[] key;
            if (keys != null) key = keys.get(i);
            else {
                double dx = WAY[next][0] - local.x, dz = WAY[next][1] - local.z, d = Math.hypot(dx, dz);
                key = new double[] {dx / d, dz / d};
                if (d < 0.25 || next == 6 && local.x > 1.44) next = (next + 1) % WAY.length;
                found.add(key);
            }
            v = v.add(now.turnOut(new Vec3(key[0] * 0.098, 0, key[1] * 0.098)));
            Vec3 lv = now.turnIn(v), got = Boxes.slide(BoatShape.SOLID, box(local), lv, 0.6, ground);
            ground = lv.y < 0 && got.y != lv.y;
            at = at.add(now.turnOut(got));
            lv = new Vec3(Math.abs(got.x - lv.x) > 1e-9 ? 0 : lv.x, got.y != lv.y ? 0 : lv.y, Math.abs(got.z - lv.z) > 1e-9 ? 0 : lv.z);
            v = now.turnOut(new Vec3(lv.x * 0.546, (lv.y - 0.08) * 0.98, lv.z * 0.546));
            way.add(now.in(at));
        }
        return way;
    }

    @Test
    void theSameStepsLeadToTheSamePlaceUnderWay() {
        List<double[]> keys = new ArrayList<>();
        List<Vec3> rest = walk(false, null, keys), moving = walk(true, keys, null);
        double off = 0;
        boolean fore = false, cabin = false, aft = false;
        for (int i = 0; i < rest.size(); i++) {
            off = Math.max(off, rest.get(i).distanceTo(moving.get(i)));
            fore |= rest.get(i).z > 5;
            cabin |= rest.get(i).z < 0 && rest.get(i).z > -1;
            aft |= rest.get(i).z < -5;
        }
        assertTrue(fore && cabin && aft, "it did not get through both doors, last at " + rest.getLast());
        assertEquals(0, off, 1e-6);
    }

    /** How far out over the side one gets who is thrown at it from {@code x}, up by {@code up}; a jump goes on ahead by its own. */
    private static double thrown(double x, double up, double ahead) {
        Vec3 at = new Vec3(x, BoatShape.DECK, 4), v = new Vec3(0.4, up, 0);
        for (int i = 0; i < 20; i++) {
            Vec3 got = Boxes.slide(BoatShape.SOLID, box(at), v, 0.6, false);
            at = at.add(got);
            v = new Vec3((got.x == v.x ? v.x : 0) * 0.91 + ahead, (got.y == v.y ? v.y - 0.08 : 0) * 0.98, 0);
        }
        return at.x;
    }

    @Test
    void aHitDoesNotThrowOneOverTheGunwaleAJumpDoes() {
        double jumps = 0;
        for (double x = -1; x <= 2; x += 0.05) {
            assertTrue(thrown(x, 0.4, 0) < 2.5, "thrown over it from " + x);
            jumps = Math.max(jumps, thrown(x, 0.42, 0.02));
        }
        assertTrue(jumps > 2.8, "no jump clears it: " + jumps);
    }

    @Test
    void theLadderLeadsOnDeck() {
        // Out of its opening there is nothing in the way at deck height.
        Vec3 at = new Vec3(0, BoatShape.DECK + 0.01, -6.5);
        assertEquals(1.5, Boxes.slide(BoatShape.SOLID, box(at), new Vec3(0, 0, 1.5), 0, false).z, 1e-9);
        assertTrue(BoatShape.LADDER.contains(new Vec3(0, -1.2, -6.31)) && BoatShape.LADDER.contains(new Vec3(0, BoatShape.DECK + 0.1, -6.31)));
    }
}
