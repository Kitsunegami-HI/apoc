package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BoxesTest {
    /** Round the foredeck, by the fore door into the cabin, along the bench, out aft, round the afterdeck and back. */
    private static final double[][] WAY = {{0.8, 4.7}, {-0.8, 4.7}, {-1.3, 3.4}, {1.4, 3.4}, {1.4, 1.4}, {0.9, 0.6}, {1.2, -0.6}, {1, -1.2}, {0, -1.4}, {0, -3}, {0.8, -5.2}, {-1.8, -5.2}, {0, -3}, {0, -1.4}, {0.9, 0.6}, {1.4, 1.4}, {1.4, 3.4}};

    private static AABB box(Vec3 at) {
        return AABB.ofSize(at.add(0, 0.9, 0), 0.6, 1.8, 0.6);
    }

    private static final List<AABB> SHUT = BoatShape.solid(false, false, false);

    /** A step on the boat, as {@link Carrying#collide} has it, but for the world. */
    private static Vec3 step(boolean open, Vec3 local, Vec3 v, boolean ground) {
        return BoatShape.within(box(local), v) ? BoatShape.slide(BoatShape.solid(open, open, true), box(local), along(local, v), 0.6, ground) : Boxes.slide(BoatShape.solid(open, open, false), box(local), v, 0.6, ground);
    }

    private static Vec3 along(Vec3 local, Vec3 v) {
        return BoatShape.within(box(local), v) ? BoatShape.along(box(local), v) : v;
    }

    /** Walks it as a player does, each step on the boat where that then is; the keys are found on the way, or given. */
    private static List<Vec3> walk(boolean sails, List<double[]> keys, List<double[]> found) {
        BoatPose now = new BoatPose(1000, 0, 1000, sails ? 77 : 0);
        Vec3 at = now.out(new Vec3(1.2, BoatShape.DECK, 4)), v = Vec3.ZERO;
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
                if (d < 0.25 || next == 6 && local.x > 1.4) next = (next + 1) % WAY.length;
                found.add(key);
            }
            v = v.add(now.turnOut(new Vec3(key[0] * 0.098, 0, key[1] * 0.098)));
            Vec3 lv = now.turnIn(v), got = step(true, local, lv, ground);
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
            fore |= rest.get(i).z > 4.4;
            cabin |= rest.get(i).z < 0 && rest.get(i).z > -1;
            aft |= rest.get(i).z < -5;
        }
        assertTrue(fore && cabin && aft, "it did not get through both doors, last at " + rest.getLast());
        assertEquals(0, off, 1e-6);
    }

    /** How far out over the side one gets who is thrown at it from {@code x}, up by {@code up}; a jump goes on ahead by its own. */
    private static double thrown(double x, double up, double ahead) {
        Vec3 at = new Vec3(x, BoatShape.DECK, 3.6), v = new Vec3(0.4, up, 0);
        for (int i = 0; i < 20; i++) {
            Vec3 got = step(true, at, v, false);
            at = at.add(got);
            v = new Vec3((got.x == v.x ? v.x : 0) * 0.91 + ahead, (got.y == v.y ? v.y - 0.08 : 0) * 0.98, 0);
        }
        return at.x;
    }

    @Test
    void aHitDoesNotThrowOneOverTheGunwaleAJumpDoes() {
        double jumps = 0;
        for (double x = -1; x <= 1.65; x += 0.05) {
            assertTrue(thrown(x, 0.4, 0) < 2.5, "thrown over it from " + x);
            jumps = Math.max(jumps, thrown(x, 0.42, 0.02));
        }
        assertTrue(jumps > 2.8, "no jump clears it: " + jumps);
    }

    @Test
    void theLadderLeadsOnDeck() {
        // Out of its opening there is nothing in the way at deck height.
        Vec3 at = new Vec3(0, BoatShape.DECK + 0.01, -6.5);
        assertEquals(1.5, step(true, at, new Vec3(0, 0, 1.5), false).z, 1e-9);
        assertTrue(BoatShape.LADDER.contains(new Vec3(0, -1.2, -6.31)) && BoatShape.LADDER.contains(new Vec3(0, BoatShape.DECK + 0.1, -6.31)));
    }

    /** Whoever walks along the bulwark, whichever way they look, slides along it as along any wall, to the bow and back. */
    @Test
    void nothingAlongTheTaperingBowCatches() {
        for (int side : new int[] {-1, 1}) {
            for (int out = 0; out <= 60; out += 10) {
                Vec3 at = new Vec3(side * 1.8, BoatShape.DECK, 2.9), v = Vec3.ZERO;
                double a = Math.toRadians(out), slowest = 9;
                for (int i = 0; i < 200 && at.z < 4.75; i++) {
                    v = v.add(side * Math.sin(a) * 0.098, 0, Math.cos(a) * 0.098);
                    Vec3 along = along(at, v), got = step(true, at, v, true);
                    assertEquals(along, got, "a step of the bow stops one at " + at + ", who looks " + out + " degrees out");
                    if (i > 5) slowest = Math.min(slowest, got.horizontalDistance());
                    at = at.add(got);
                    v = along.scale(0.546);
                }
                // Up to where the side bends away from where they look by more than they can slide.
                double bends = 90 - out - Math.toDegrees(Math.atan2(0.674, 0.689));
                if (bends > 10) assertTrue(at.z >= 4.75 && slowest > 0.02, "looking " + out + " degrees out they got to " + at + ", at the slowest by " + slowest);
            }
        }
    }

    /** Thrown about at random, faster than any run, nobody gets off the deck but over the rail; nor out of a cabin that is shut. */
    @Test
    void nobodySlipsThrough() {
        Random random = new Random(3);
        for (int i = 0; i < 4000; i++) {
            boolean cabin = i % 2 == 0;
            Vec3 at = cabin ? new Vec3(0.6, BoatShape.DECK, 0.5) : new Vec3(random.nextDouble() - 0.5, BoatShape.DECK, i % 4 == 1 ? 4.9 : -3);
            double a = random.nextDouble() * Math.TAU;
            for (int t = 0; t < 40; t++) {
                if (t % 10 == 0) a = random.nextDouble() * Math.TAU;
                double by = random.nextDouble() * 0.9;
                Vec3 v = new Vec3(Math.cos(a) * by, random.nextInt(4) == 0 ? 0.5 : -0.3, Math.sin(a) * by), was = at;
                at = at.add(step(false, at, v, true));
                assertTrue(Boxes.out(SHUT, box(at)).lengthSqr() < 1e-6, "in a wall at " + at + " from " + was);
                assertTrue(at.y >= BoatShape.DECK - 1e-6, "through the deck at " + at);
                if (cabin) assertTrue(BoatShape.CABIN.contains(at), "out of the shut cabin at " + at + " from " + was);
                else if (at.y > 1.7 - 0.5 || at.z < -5.6) break;
            }
        }
    }

    /** Wherever one gets to on her, on foot or by a jump, one gets away from again: to the after deck, or into the sea. */
    @Test
    void thereIsNoPlaceOneCannotLeave() {
        Map<List<Integer>, Vec3> places = new HashMap<>();
        Map<List<Integer>, Set<List<Integer>>> from = new HashMap<>();
        ArrayDeque<Vec3> open = new ArrayDeque<>();
        List<Integer> deck = null, sea = List.of(99);
        for (Vec3 start : List.of(new Vec3(0, BoatShape.DECK, -3), new Vec3(0, BoatShape.DECK, 0.3), new Vec3(1.2, BoatShape.DECK, 3.4))) {
            places.put(cell(start), start);
            open.add(start);
            if (deck == null) deck = cell(start);
        }
        while (!open.isEmpty()) {
            Vec3 at = open.poll();
            for (int way = 0; way < 16; way++) {
                for (int jumps = 0; jumps < 2; jumps++) {
                    Vec3 to = goes(at, way * Math.PI / 8, jumps == 1);
                    List<Integer> there = to == null ? sea : cell(to);
                    from.computeIfAbsent(there, k -> new HashSet<>()).add(cell(at));
                    if (to != null && places.putIfAbsent(there, to) == null) open.add(to);
                }
            }
        }
        Set<List<Integer>> leaves = new HashSet<>(List.of(deck, sea));
        ArrayDeque<List<Integer>> back = new ArrayDeque<>(leaves);
        while (!back.isEmpty()) for (List<Integer> before : from.getOrDefault(back.poll(), Set.of())) if (leaves.add(before)) back.add(before);
        assertTrue(places.size() > 300, "it found only " + places.size() + " places");
        assertTrue(places.values().stream().anyMatch(p -> p.y > 2.9), "it did not get on the roof");
        for (var place : places.entrySet()) assertTrue(leaves.contains(place.getKey()), "nobody gets away from " + place.getValue());
    }

    private static List<Integer> cell(Vec3 at) {
        return List.of((int) Math.round(at.x * 5), (int) Math.round(at.y * 10), (int) Math.round(at.z * 5));
    }

    /** Where one comes to stand who goes that way for a while; null if that is in the sea. */
    private static Vec3 goes(Vec3 at, double way, boolean jumps) {
        Vec3 v = new Vec3(0, jumps ? 0.42 : -0.08, 0);
        boolean ground = true;
        for (int i = 0; i < 24; i++) {
            v = v.add(Math.cos(way) * (ground ? 0.098 : 0.02), 0, Math.sin(way) * (ground ? 0.098 : 0.02));
            Vec3 along = along(at, v), got = step(true, at, v, ground);
            at = at.add(got);
            if (at.y < BoatShape.DECK - 0.6) return null;
            boolean lands = v.y < 0 && got.y != v.y;
            double drag = ground ? 0.546 : 0.91;
            v = new Vec3(got.x == along.x ? along.x * drag : 0, (got.y == v.y ? v.y - 0.08 : v.y < 0 ? -0.08 : 0) * (got.y == v.y ? 0.98 : 1), got.z == along.z ? along.z * drag : 0);
            ground = lands;
            if (lands && i > 5) return at;
        }
        for (int i = 0; i < 60; i++) {
            Vec3 got = step(true, at, new Vec3(0, -0.3, 0), false);
            at = at.add(got);
            if (got.y != -0.3) return at;
            if (at.y < BoatShape.DECK - 0.6) return null;
        }
        return null;
    }

    @Test
    void aDoorIsPassedOpenAndStopsOneShut() {
        for (var door : new double[][] {{0, -3, 1}, {1.4, 3.4, -1}}) {
            for (double aside : new double[] {-0.19, 0, 0.19}) {
                for (boolean open : new boolean[] {true, false}) {
                    Vec3 at = new Vec3(door[0] + aside, BoatShape.DECK, door[1]);
                    for (int i = 0; i < 12; i++) at = at.add(step(open, at, new Vec3(0, -0.08, door[2] * 0.13), true));
                    assertEquals(open, BoatShape.CABIN.contains(at), "the door is " + (open ? "open" : "shut") + ", and they are at " + at);
                }
            }
        }
    }

    /** The crosshair finds the doors, the levers and the switches from where one stands or sits, and none through a wall. */
    @Test
    void whatOneUsesIsWithinReach() {
        Vec3 sits = BoatShape.Place.HELM.seat.add(0, 1.02, 0);
        for (var fixture : new BoatShape.Fixture[] {BoatShape.Fixture.ENGINE, BoatShape.Fixture.LAMP, BoatShape.Fixture.LIGHTS}) assertEquals(fixture, aims(sits, fixture.box.getCenter(), false), "from the helm");
        Vec3 stands = new Vec3(0, BoatShape.DECK + 1.62, 0);
        assertEquals(BoatShape.Fixture.LOCKER_TOOLS, aims(stands, BoatShape.Fixture.LOCKER_TOOLS.box.getCenter(), false));
        assertEquals(BoatShape.Fixture.LOCKER_LIFESAVING, aims(stands, BoatShape.Fixture.LOCKER_LIFESAVING.box.getCenter(), false));
        for (boolean open : new boolean[] {false, true}) {
            Vec3 jamb = open ? new Vec3(-0.55, 0, 0) : Vec3.ZERO;
            assertEquals(BoatShape.Fixture.DOOR_AFT, aims(stands, new Vec3(0, 1.6, -2.2).add(jamb), open));
            assertEquals(BoatShape.Fixture.DOOR_AFT, aims(new Vec3(0, BoatShape.DECK + 1.62, -4), new Vec3(0, 1.6, -2.2).add(jamb), open));
            assertEquals(BoatShape.Fixture.DOOR_FORE, aims(new Vec3(1.4, BoatShape.DECK + 1.62, 4), new Vec3(1.4, 1.6, 2.5).add(jamb.x == 0 ? 0 : 0.55, 0, 0), open));
        }
        // Through an open door one sees what is beyond.
        assertNull(aims(stands, new Vec3(0, 1.2, -4), true));
        // Not from the afterdeck through the wall.
        assertNull(aims(new Vec3(-1.4, BoatShape.DECK + 1.62, -4), BoatShape.Fixture.LOCKER_LIFESAVING.box.getCenter(), false));
    }

    private static BoatShape.Fixture aims(Vec3 eye, Vec3 at, boolean open) {
        BoatShape.Aim aim = BoatShape.aim(eye, eye.add(at.subtract(eye).normalize().scale(4.5)), fixture -> open && fixture.isDoor());
        return aim == null ? null : aim.fixture();
    }
}
