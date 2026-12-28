package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.DeckPlan.Leg;
import dev.apoc.ark.boat.DeckPlan.Room;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class DeckPlanTest {
    private static final double[] WIDTHS = {0.6, 0.9};
    private static final List<AABB> SHUT = BoatShape.solid(false, false, true);

    private static DeckPlan plan(double width, boolean aft, boolean fore) {
        return DeckPlan.of(width, 1.95, door -> door == Fixture.DOOR_AFT ? aft : fore);
    }

    private static AABB body(Vec3 at, double width) {
        return AABB.ofSize(at.add(0, 0.975, 0), width, 1.95, width);
    }

    /** Whether a body has room at {@code at} on her deck, by her boxes alone. */
    private static boolean room(Vec3 at, double width, List<AABB> solid) {
        return at.z - width / 2 >= -6 - 1e-6 && BoatShape.beyond(at.x, at.z, width / 2) < 1e-6 && !Boxes.in(solid, body(at, width).deflate(1e-6));
    }

    /** Wherever a body as wide as that has room on deck and in the cabin, a tenth of a block apart. */
    private static List<Vec3> places(double width, List<AABB> solid) {
        List<Vec3> all = new ArrayList<>();
        for (int x = -25; x <= 25; x++) for (int z = -60; z <= 60; z++) if (room(new Vec3(x / 10.0, BoatShape.DECK, z / 10.0), width, solid)) all.add(new Vec3(x / 10.0, BoatShape.DECK, z / 10.0));
        // Between the windlass and the bow, and beside the chair, a broad one has room but no way: those places are not for them.
        if (width > 0.7) assertTrue(all.removeIf(DeckPlanTest::pocket), "a broad one has room at the bow");
        return all;
    }

    private static boolean pocket(Vec3 at) {
        return at.z > 4.8 || at.x < -1.6 && at.z > 0.8 && at.z < 1.6;
    }

    /** Walks from {@code from} as far as a shut door, or there; each step has to be free all along. */
    private static Leg walk(DeckPlan plan, double width, List<AABB> solid, Vec3 from, Vec3 to) {
        Vec3 at = from;
        double way = 0;
        for (int i = 0; i < 20; i++) {
            Leg leg = plan.leg(at, to);
            if (leg.shut() != null) return leg;
            double long_ = leg.next().distanceTo(at);
            for (double by = 0; by <= long_; by += 0.04) {
                Vec3 on = at.lerp(leg.next(), long_ == 0 ? 0 : by / long_);
                assertTrue(room(on, width, solid), "from " + from + " to " + to + " something is in the way at " + on + ", between " + at + " and " + leg.next());
            }
            way += long_;
            at = leg.next();
            if (long_ < 1e-6) break;
        }
        assertTrue(at.distanceTo(to) < 0.08, "from " + from + " to " + to + " they got to " + at);
        // From behind the chair at the helm to the bow it is round the chair, the board and the windlass.
        assertTrue(way < from.distanceTo(to) * 1.6 + 6, "from " + from + " to " + to + " it is " + way);
        return new Leg(at, null);
    }

    private static double far(DeckPlan plan, Vec3 from, Vec3 to) {
        double way = 0;
        for (int i = 0; i < 20; i++) {
            Vec3 next = plan.leg(from, to).next();
            way += next.distanceTo(from);
            from = next;
        }
        return way;
    }

    @Test
    void everyPlaceIsReachedFromEveryOther() {
        Random random = new Random(5);
        for (double width : WIDTHS) {
            List<AABB> solid = BoatShape.solid(true, true, true);
            List<Vec3> places = places(width, solid);
            assertTrue(places.size() > (width < 0.7 ? 1500 : 900), "there is room at only " + places.size() + " places");
            Vec3 middle = new Vec3(0.8, BoatShape.DECK, 0.2);
            for (Vec3 place : places) {
                walk(plan(width, true, true), width, solid, place, middle);
                walk(plan(width, true, true), width, solid, middle, place);
                walk(plan(width, true, true), width, solid, place, places.get(random.nextInt(places.size())));
            }
        }
    }

    /** A hair short of a corner one goes on past it: from there the game's zombies take no more steps to it. */
    @Test
    void atACornerOneGoesOn() {
        Random random = new Random(8);
        List<AABB> solid = BoatShape.solid(true, true, true);
        List<Vec3> places = places(0.6, solid);
        DeckPlan plan = plan(0.6, true, true);
        int corners = 0;
        for (int i = 0; i < 2000; i++) {
            Vec3 to = places.get(random.nextInt(places.size())), first = plan.leg(places.get(random.nextInt(places.size())), to).next();
            if (first.distanceTo(to) < 0.1) continue;
            corners++;
            for (double[] off : new double[][] {{0.0003, 0.0003}, {-0.0003, 0.0003}, {0.0003, -0.0003}, {-0.0003, -0.0003}}) {
                Vec3 at = first.add(off[0], 0, off[1]), next = plan.leg(at, to).next();
                assertTrue(next.distanceTo(first) > 0.01, "at the corner " + first + " on the way to " + to + " they are sent to " + next);
                walk(plan, 0.6, solid, at, to);
                assertEquals(far(plan, first, to), far(plan, at, to), 0.01, "from beside the corner " + first + " to " + to + " they go another way");
            }
        }
        assertTrue(corners > 500, "only " + corners + " went round a corner");
    }

    @Test
    void aShutDoorIsWhereTheWayEndsUntilItIsOpened() {
        Random random = new Random(6);
        for (double width : WIDTHS) {
            for (int doors = 0; doors < 4; doors++) {
                boolean aft = (doors & 1) != 0, fore = (doors & 2) != 0;
                List<AABB> solid = BoatShape.solid(aft, fore, true);
                List<Vec3> places = places(width, solid);
                Set<Fixture> met = new HashSet<>();
                for (int i = 0; i < 3000; i++) {
                    Vec3 from = places.get(random.nextInt(places.size())), to = places.get(random.nextInt(places.size()));
                    int a = DeckPlan.room(from).ordinal(), b = DeckPlan.room(to).ordinal();
                    boolean first = !aft && Math.min(a, b) == 0 && Math.max(a, b) > 0, second = !fore && Math.max(a, b) == 2 && Math.min(a, b) < 2;
                    Fixture expected = first && (a == 0 || !second) ? Fixture.DOOR_AFT : second ? Fixture.DOOR_FORE : null;
                    Leg end = walk(plan(width, aft, fore), width, solid, from, to);
                    assertEquals(expected, end.shut(), "from " + from + " to " + to + ", aft " + aft + ", fore " + fore);
                    if (expected == null) continue;
                    met.add(expected);
                    // Behind it, and there one is in the next room.
                    assertTrue(room(end.next(), width, solid), "no room behind the door at " + end.next());
                    int behind = (expected == Fixture.DOOR_AFT ? 0 : 1) + (b > a ? 1 : 0);
                    assertEquals(Room.values()[behind], DeckPlan.room(end.next()), "from " + from + " to " + to + " the door leads to " + end.next());
                }
                assertEquals((aft ? 0 : 1) + (fore ? 0 : 1), met.size(), "the doors met were " + met);
            }
        }
    }

    /** A zombie's walk, tick by tick as the game has it: wherever it is sent it gets, past the windlass and round the chair too, and is caught nowhere. */
    @Test
    void whoWalksThatWayGetsThere() {
        Random random = new Random(7);
        for (double width : WIDTHS) {
            List<AABB> solid = BoatShape.solid(true, true, true);
            List<Vec3> places = places(width, solid);
            DeckPlan plan = plan(width, true, true);
            for (int i = 0; i < 2000; i++) {
                double fast = i % 2 == 0 ? 0.045 : 0.13;
                Vec3 from = places.get(random.nextInt(places.size())), to = places.get(random.nextInt(places.size())), at = from, v = Vec3.ZERO;
                int ticks = 0, most = (int) ((from.distanceTo(to) * 1.6 + 4) / (fast * 1.6)) + 40;
                while (at.distanceTo(to) > 0.2 && ticks++ < most) {
                    Vec3 way = plan.leg(at, to).next().subtract(at);
                    if (way.length() > 5.0E-4) v = v.add(way.normalize().scale(fast));
                    Vec3 along = BoatShape.along(body(at, width), v), got = BoatShape.slide(solid, body(at, width), along.add(0, -0.08, 0), 0.6, true);
                    at = at.add(got);
                    v = new Vec3(Math.abs(got.x - along.x) > 1e-9 ? 0 : along.x, 0, Math.abs(got.z - along.z) > 1e-9 ? 0 : along.z).scale(0.546);
                }
                assertTrue(at.distanceTo(to) <= 0.2, "from " + from + " to " + to + " by " + fast + " a tick they were at " + at + " after " + ticks + " ticks");
            }
        }
    }

    @Test
    void whoeverSitsOrStandsOnSomethingIsReachedFromBesideIt() {
        for (double width : WIDTHS) {
            for (BoatShape.Place place : BoatShape.Place.values()) {
                Leg end = null;
                Vec3 at = new Vec3(0, BoatShape.DECK, -5);
                for (int i = 0; i < 20; i++) at = (end = plan(width, true, true).leg(at, place.seat)).next();
                assertTrue(at.distanceTo(place.seat) < 1.2 && BoatShape.CABIN.contains(at), "to who sits at " + place + " they get to " + at);
            }
            // On the air pump, on the rail outside the cabin, on the ladder.
            for (Vec3 to : List.of(new Vec3(1.8, 2.3, -4.1), new Vec3(2.65, 1.306, -1.5), new Vec3(0, 0, -6.4))) {
                Vec3 at = plan(width, true, true).nearest(to, DeckPlan.room(to));
                assertTrue(room(at, width, BoatShape.solid(true, true, true)) && DeckPlan.room(at) == Room.AFT && at.subtract(to).horizontalDistance() < 1.5, "to who is at " + to + " they get to " + at);
            }
        }
    }

    /** Sent to where they do not get they go as near as they do, and are never set down there. */
    @Test
    void aBroadOneIsNotSentPastTheWindlass() {
        DeckPlan plan = plan(0.9, true, true);
        Vec3 bow = new Vec3(0, BoatShape.DECK, 5.1), at = new Vec3(1.2, BoatShape.DECK, 3.3);
        assertTrue(plan(0.6, true, true).stands(bow) && !plan.stands(bow) && !pocket(plan.nearest(bow, Room.FORE)), "a broad one is set down at the bow");
        for (int i = 0; i < 20; i++) at = plan.leg(at, bow).next();
        assertTrue(at.distanceTo(bow) < 2 && room(at, 0.9, BoatShape.solid(true, true, true)), "they got to " + at);
    }

    @Test
    void thereIsNoWayToTheRoofNorForWhoIsTooBig() {
        Vec3 deck = new Vec3(0, BoatShape.DECK, -4), roof = new Vec3(0, BoatShape.ROOF, 1);
        assertNull(plan(0.6, true, true).leg(deck, roof));
        assertNull(plan(0.6, true, true).leg(roof, deck));
        assertNull(DeckPlan.of(1.4, 1.95, door -> true));
        assertNull(DeckPlan.of(0.6, 2.4, door -> true));
    }

    /** Hanging on her side, anywhere round her: out of her hull and her ladder, by the gunwale, and at the same place when asked again from there. */
    @Test
    void whoHoldsHerHangsAtHerSide() {
        for (double a = 0; a < Math.TAU; a += 0.04) {
            for (double far : new double[] {3, 9}) {
                Vec3 from = new Vec3(Math.cos(a) * far, -2, Math.sin(a) * far), at = BoatShape.side(from);
                assertTrue(!Boxes.in(BoatShape.solid(false, false, false), body(at, 0.6)), "in the hull at " + at);
                assertTrue(!BoatShape.LADDER.contains(at) && at.y < -0.4 && at.y > -1, "hanging at " + at);
                assertTrue(Math.sqrt(BoatShape.off(new Vec3(at.x, 0, at.z))) < 0.75, "they do not reach her from " + at);
                assertEquals(0, BoatShape.side(at).distanceTo(at), 1e-9, "asked again at " + at);
                // From there they get up on deck, not into the cabin.
                Vec3 up = null;
                for (Room room : new Room[] {Room.AFT, Room.FORE}) {
                    Vec3 on = plan(0.6, false, false).nearest(at, room);
                    assertTrue(room(on, 0.6, SHUT) && DeckPlan.room(on) == room, "no room on deck at " + on);
                    double least = places(0.6, SHUT).stream().filter(place -> DeckPlan.room(place) == room).mapToDouble(place -> place.subtract(at).horizontalDistance()).min().orElseThrow();
                    assertTrue(on.subtract(at).horizontalDistance() < least + 0.1, "from " + at + " it is " + least + " to the next place on deck, not to " + on);
                    if (up == null || on.distanceTo(at) < up.distanceTo(at)) up = on;
                }
                boolean cabin = at.z > -2.4 && at.z < 2.9;
                assertTrue(up.subtract(at).horizontalDistance() < (cabin ? 3.4 : 2.1), "from " + at + " it is far up to " + up);
            }
        }
    }
}
