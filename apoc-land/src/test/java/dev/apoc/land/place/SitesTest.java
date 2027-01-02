package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

/** Each kind of ground on land made for it, and just past its limits. */
class SitesTest {
    private static Optional<Sites.Found> look(Place place, Ground ground) {
        return Sites.look(place, new Frame(0, 0, place.wide(), place.deep(), Rotation.NONE), ground);
    }

    @Test
    void levelGroundIsUnevenByNoMoreThanItSays() {
        Place place = Made.level(6).part(0, 0, 25, 25, Place.Seat.ONE).place();
        assertEquals(70, look(place, Made.ground((x, z) -> 70)).orElseThrow().y());
        // From 70 to 76, midway 73, three off at either edge.
        Sites.Found found = look(place, Made.ground((x, z) -> 70 + x / 4)).orElseThrow();
        assertEquals(73, found.y());
        assertEquals(3, found.off());
        assertEquals(6, found.bank());
        assertTrue(look(place, Made.ground((x, z) -> 70 + x * 7 / 24)).isEmpty(), "it stands on ground uneven by 7");
        // A hole between the corners is seen as well.
        assertTrue(look(place, Made.ground((x, z) -> Math.abs(x - 12) < 3 && Math.abs(z - 12) < 3 ? 60 : 70)).isEmpty(), "nobody saw the hole");
    }

    @Test
    void whatLiesInAHollowLiesAsLowAsTheLand() {
        // From 70 to 76: dug in, never banked up.
        Ground ground = Made.ground((x, z) -> 70 + x / 4);
        assertEquals(70, look(Made.level(6).part(0, 0, 25, 25, Place.Seat.LOW).place(), ground).orElseThrow().y());
        assertTrue(look(Made.level(5).part(0, 0, 25, 25, Place.Seat.LOW).place(), ground).isEmpty(), "it lies on ground uneven by 6");
    }

    @Test
    void itStandsDryUnlessItWantsWater() {
        Ground shore = Made.ground((x, z) -> x < 8 ? 60 : 63), deep = Made.ground((x, z) -> x < 8 ? 57 : 63), dry = Made.ground((x, z) -> 64), lake = Made.ground((x, z) -> 60);
        Made at = Made.level(6).part(0, 0, 24, 24, Place.Seat.ONE);
        assertTrue(look(at.place(), shore).isEmpty(), "it stands in water");
        Place marsh = Made.level(5).part(0, 0, 24, 24, Place.Seat.WATER).water(0.2f, 0.6f, 3).place();
        assertEquals(Made.SEA, look(marsh, shore).orElseThrow().y(), "its y 0 is not the water's");
        assertTrue(look(marsh, dry).isEmpty(), "there is no water");
        assertTrue(look(marsh, lake).isEmpty(), "there is nothing but water");
        assertTrue(look(marsh, deep).isEmpty(), "the water is too deep");
        // The same on dry ground, midway, where a little water does not matter.
        assertEquals(62, look(at.water(0, 0.6f, 3).place(), shore).orElseThrow().y());
    }

    @Test
    void aSlopeClimbsToTheNorth() {
        Place place = Made.slope(8, 18, 5, 4).part(0, 0, Made.climbing(), Place.Seat.ONE, false).place();
        // Up by 9 in 48 blocks, and level across; and the same whichever way it climbs, once the place is turned that way.
        for (Rotation turn : Rotation.values()) {
            Direction up = turn.rotate(Direction.NORTH);
            Ground ground = Made.ground((x, z) -> 80 + Math.floorDiv((x * up.getStepX() + z * up.getStepZ()) * 9, 44));
            for (Rotation other : Rotation.values()) assertEquals(other == turn, Sites.look(place, new Frame(0, 0, 28, 48, other), ground).isPresent(), "climbing " + up + ", turned " + other);
            Sites.Found found = Sites.look(place, new Frame(0, 0, 28, 48, turn), ground).orElseThrow();
            assertTrue(found.off() <= 4, "it is off by " + found.off());
        }
    }

    @Test
    void aSlopeKeepsToItsLimits() {
        Place place = Made.slope(8, 18, 5, 4).part(0, 0, Made.climbing(), Place.Seat.ONE, false).place();
        assertTrue(look(place, Made.ground((x, z) -> 90 - z * 7 / 47)).isEmpty(), "it climbs only 7");
        assertTrue(look(place, Made.ground((x, z) -> 90 - z * 24 / 47)).isEmpty(), "it climbs 24");
        Place tilted = Made.slope(8, 18, 5, 8).part(0, 0, Made.climbing(), Place.Seat.ONE, false).place();
        assertTrue(look(tilted, Made.ground((x, z) -> 90 - z * 9 / 44 + x * 5 / 27)).isPresent(), "a row uneven by 5 will not do");
        assertTrue(look(tilted, Made.ground((x, z) -> 90 - z * 9 / 44 + x * 7 / 27)).isEmpty(), "a row uneven by 7 will do");
        // One step of 9 in the middle: the rises are right, the edges far off the land.
        assertTrue(look(place, Made.ground((x, z) -> z < 40 ? 90 : 78)).isEmpty(), "its edges are off the land by more than 4");
        // Behind a wall it does not matter.
        Place walled = Made.slope(8, 18, 5, 4).part(0, 0, Made.climbing(), Place.Seat.ONE, false, Direction.EAST, Direction.WEST).place();
        assertTrue(look(walled, Made.ground((x, z) -> z < 40 ? 90 : 81)).isPresent(), "edges behind walls are asked");
    }

    @Test
    void partsOnTheirOwnGroundAreNoSteeperThanTheGapBetweenThem() {
        // Two of 12 with 5 between them, the ground a step between.
        for (int gap = 0; gap <= 6; gap += 3) for (int step = gap; step <= gap + 2; step++) {
            int by = step, between = gap;
            Place place = Made.level(2).part(0, 0, 12, 12, Place.Seat.OWN).part(12 + gap, 0, 12, 12, Place.Seat.OWN).place();
            assertEquals(step <= gap + 1, look(place, Made.ground((x, z) -> x < 12 + between / 2 ? 70 : 70 + by)).isPresent(), step + " higher, " + gap + " apart");
        }
        Place far = Made.level(2).part(0, 0, 12, 12, Place.Seat.OWN).part(60, 0, 12, 12, Place.Seat.OWN).spread(10).place();
        Sites.Found found = look(far, Made.ground((x, z) -> x < 30 ? 70 : 80)).orElseThrow();
        assertArrayEquals(new int[] {70, 80}, found.seats());
        assertTrue(look(far, Made.ground((x, z) -> x < 30 ? 70 : 81)).isEmpty(), "they are 11 apart in height");
    }

    @Test
    void whatIsOptionalIsLeftOutWhereItsGroundWillNotDo() {
        Place place = Made.level(2).part(0, 0, 12, 12, Place.Seat.ONE).part(20, 0, Place.Rim.level(8, 8), Place.Seat.OWN, true).place();
        assertArrayEquals(new int[] {70, 72}, look(place, Made.ground((x, z) -> x < 16 ? 70 : 72)).orElseThrow().seats());
        assertArrayEquals(new int[] {70, Sites.OUT}, look(place, Made.ground((x, z) -> x < 16 ? 70 : 55)).orElseThrow().seats());
        assertArrayEquals(new int[] {70, Sites.OUT}, look(place, Made.ground((x, z) -> x < 20 ? 70 : 70 + 2 * (x - 20))).orElseThrow().seats());
    }

    @Test
    void theHighestIsTakenIfItAsksForIt() {
        // Two level tops, the one higher and less even.
        Ground ground = Made.ground((x, z) -> x < 64 ? 70 : 90 + (z & 1));
        Made of = Made.level(6).part(0, 0, 12, 12, Place.Seat.ONE);
        assertEquals(70, Sites.sweep(of.place(), 0, 0, ground, 5).getFirst().y());
        assertTrue(Sites.sweep(of.high().place(), 0, 0, ground, 5).getFirst().y() >= 90, "it is not on the higher top");
    }

    @Test
    void theLandLiesLowBeforeIt() {
        // A shelf at 80, and south of z 40 the land 10 lower.
        Ground ground = Made.ground((x, z) -> z < 40 ? 80 : 70);
        Made of = Made.level(3).part(0, 0, 16, 16, Place.Seat.ONE);
        assertTrue(look(of.open(Direction.SOUTH, 16, 96, 8).place(), ground).isPresent(), "it does not see the fall in the south");
        assertTrue(look(of.open(null, 16, 96, 8).place(), ground).isPresent(), "nor on any side");
        assertTrue(look(of.open(Direction.NORTH, 16, 96, 8).place(), ground).isEmpty(), "it sees one in the north");
        assertTrue(look(of.open(Direction.SOUTH, 16, 96, 11).place(), ground).isEmpty(), "it sees a deeper one");
        // Turned, its south is in the west.
        assertTrue(Sites.look(of.open(Direction.SOUTH, 16, 96, 8).place(), new Frame(0, 0, 16, 16, Rotation.CLOCKWISE_90), ground).isEmpty(), "it does not turn with the place");
    }

    @Test
    void theSeaLiesBeforeAllOfIt() {
        // A shore along z 20, the sea in the north of it.
        Ground shore = Made.ground((x, z) -> z < 20 ? 55 : 63);
        Made of = Made.level(6).part(0, 24, 48, 16, Place.Seat.ONE);
        assertTrue(look(of.sea(Direction.NORTH, 1, 40).place(), shore).isPresent(), "it does not see the sea in the north");
        assertTrue(look(of.sea(null, 1, 40).place(), shore).isPresent(), "nor on any side");
        assertTrue(look(of.sea(Direction.SOUTH, 1, 40).place(), shore).isEmpty(), "it sees one in the south");
        // Low land is no sea, nor is a bay before its middle with land before one end.
        assertTrue(look(of.sea(Direction.NORTH, 1, 40).place(), Made.ground((x, z) -> 63)).isEmpty(), "it takes land for the sea");
        assertTrue(look(of.sea(Direction.NORTH, 1, 40).place(), Made.ground((x, z) -> z < 20 && x < 36 ? 55 : 63)).isEmpty(), "there is land before its east end");
    }

    /** The spots of a cell are inside it, apart from each other, the best first, and the same each time. */
    @Test
    void aCellIsSweptAsAWhole() {
        Ground ground = Made.ground((x, z) -> 80 + (int) (12 * Math.sin(x / 23.0) * Math.cos(z / 31.0)));
        Place place = Made.level(4).part(0, 0, 20, 12, Place.Seat.ONE).place();
        List<Sites.Found> all = Sites.sweep(place, -128, 256, ground, 9);
        assertFalse(all.isEmpty());
        for (int i = 0; i < all.size(); i++) {
            var box = all.get(i).frame().box();
            assertTrue(box.minX() >= -120 && box.maxX() < -8 && box.minZ() >= 264 && box.maxZ() < 376, box + " leaves the cell");
            if (i > 0) assertTrue(all.get(i - 1).worst() <= all.get(i).worst(), "a worse one goes first");
            for (int k = 0; k < i; k++) assertTrue(Math.max(Math.abs(all.get(k).frame().west() - all.get(i).frame().west()), Math.abs(all.get(k).frame().north() - all.get(i).frame().north())) >= 16, "two spots nearly the same");
        }
        assertEquals(all.stream().map(Sites.Found::frame).toList(), Sites.sweep(place, -128, 256, ground, 9).stream().map(Sites.Found::frame).toList());
    }
}
