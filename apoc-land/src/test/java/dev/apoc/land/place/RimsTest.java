package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

/** The land made to meet a place, as heights alone. */
class RimsTest {
    /** Every step over 1 round a place that stands on such land: from column to column outside, and up to its edge. */
    private static List<String> steps(Place place, Frame frame, IntBinaryOperator land) {
        Sites.Found found = Sites.look(place, frame, Made.ground(land)).orElseThrow();
        Rims rims = new Rims(place, frame, found.seats(), new int[found.seats().length]);
        IntBinaryOperator made = (x, z) -> rims.shaped(x, z, found.bank(), land.applyAsInt(x, z));
        List<String> wrong = new ArrayList<>();
        var box = frame.box();
        for (int x = box.minX() - 16; x <= box.maxX() + 16; x++) for (int z = box.minZ() - 16; z <= box.maxZ() + 16; z++) {
            if (rims.holds(x, z)) continue;
            for (int[] by : new int[][] {{1, 0}, {0, 1}}) if (!rims.holds(x + by[0], z + by[1])) {
                int step = made.applyAsInt(x + by[0], z + by[1]) - made.applyAsInt(x, z);
                if (Math.abs(step) > 1) wrong.add("a step of " + step + " at " + x + ", " + z);
            }
        }
        for (Rims.Column c : rims.columns()) {
            int step = made.applyAsInt(c.x() + c.side().getStepX(), c.z() + c.side().getStepZ()) - c.y();
            if (Math.abs(step) > 1) wrong.add("the land is " + step + " over the edge at " + c.x() + ", " + c.z());
        }
        return wrong;
    }

    @Test
    void noStepIsLeftRoundAPlace() {
        // On ground that climbs by the hill it stands half in and half over it.
        Place level = Made.level(8).part(0, 0, 20, 24, Place.Seat.ONE).place();
        assertEquals(List.of(), steps(level, new Frame(3, -7, 20, 24, Rotation.NONE), (x, z) -> 80 + Math.floorDiv(x + z, 6)));
        Place slope = Made.slope(8, 18, 5, 4).part(0, 0, Made.climbing(), Place.Seat.ONE, false).place();
        for (Rotation turn : Rotation.values()) {
            Direction up = turn.rotate(Direction.NORTH);
            assertEquals(List.of(), steps(slope, new Frame(3, -7, 28, 48, turn), (x, z) -> 80 + Math.floorDiv((x * up.getStepX() + z * up.getStepZ()) * 9, 40)), "climbing " + up);
        }
        // Two on ground of their own, as much apart in height as they may be.
        Place two = Made.level(5).part(0, 0, 12, 12, Place.Seat.OWN).part(18, 4, 12, 12, Place.Seat.OWN).place();
        assertEquals(List.of(), steps(two, new Frame(0, 0, 30, 16, Rotation.NONE), (x, z) -> 80 + Math.clamp(x - 12, 0, 6)));
    }

    /** Where the land falls away beside a place, or rises, as a cliff or as a slope too steep for a bank, the bank runs out in it: nowhere does it end in a wall of its own, nor heap up earth from the foot of the cliff. */
    @Test
    void aCliffStaysWhereItWas() {
        Place place = Made.level(8).part(0, 0, 20, 24, Place.Seat.ONE).place();
        Rims rims = new Rims(place, new Frame(0, 0, 20, 24, Rotation.NONE), new int[] {80}, new int[1]);
        int bank = 7;
        for (int by : new int[] {-20, 20}) for (int far : new int[] {1, 3, 6}) for (boolean steep : new boolean[] {false, true}) {
            IntBinaryOperator land = (x, z) -> 80 + (x < 19 + far ? 0 : steep ? Integer.signum(by) * 2 * (x - 18 - far) : by);
            String what = (steep ? "a steep slope" : "a cliff of " + by) + ", " + far + " off";
            for (int x = -20; x < 44; x++) for (int z = -20; z < 48; z++) {
                if (rims.holds(x, z)) continue;
                int was = land.applyAsInt(x, z), is = rims.shaped(x, z, bank, was), away = Math.max(0, x - 19);
                assertTrue(Math.abs(is - was) <= Math.max(0, bank + 1 - away), what + ": " + away + " off the land is changed by " + (is - was));
                if (away < far) assertEquals(80, is, what + ", before it at " + x + ", " + z);
                for (int[] on : new int[][] {{1, 0}, {0, 1}}) if (!rims.holds(x + on[0], z + on[1])) {
                    int next = land.applyAsInt(x + on[0], z + on[1]);
                    assertTrue(Math.abs(rims.shaped(x + on[0], z + on[1], bank, next) - is) <= Math.abs(next - was) + 1, what + " has a new wall at " + x + ", " + z);
                }
            }
        }
    }

    /** The land is met by what it was before: what is cut already would be cut once more. So who looks over the border of a chunk, where that may be done or not, goes by the heights the game keeps ({@code look/Relief}). */
    @Test
    void theLandIsMetOnce() {
        int once = Rims.met(100, 90, 90, 8, 12);
        assertEquals(95, once);
        assertEquals(90, Rims.met(once, 90, 90, 8, 12));
    }

    @Test
    void behindAWallTheLandStaysAsItIs() {
        Place place = Made.level(8).part(0, 0, 10, 10, Place.Seat.ONE, Direction.NORTH).place();
        Rims rims = new Rims(place, new Frame(0, 0, 10, 10, Rotation.CLOCKWISE_90), new int[] {70}, new int[1]);
        // Its north looks east now.
        assertNull(rims.range(10, 5, 12));
        assertNull(rims.range(14, 8, 12));
        assertArrayEquals(new int[] {67, 73}, rims.range(5, 12, 12));
        assertArrayEquals(new int[] {69, 71}, rims.range(-1, 5, 12));
        assertNull(rims.range(-13, 5, 12));
        assertNull(rims.range(-7, 5, 6));
    }

    @Test
    void whereATemplateLeavesTheLandNothingIsAsked() {
        Place.Rim rim = Place.Rim.level(10, 10);
        java.util.Arrays.fill(rim.south(), Place.Rim.NONE);
        rim.west()[9] = rim.east()[9] = Place.Rim.NONE;
        Rims rims = new Rims(Made.level(8).part(0, 0, rim, Place.Seat.ONE, false).place(), new Frame(0, 0, 10, 10, Rotation.NONE), new int[] {70}, new int[1]);
        assertNull(rims.range(5, 15, 5));
        assertArrayEquals(new int[] {69, 71}, rims.range(5, -1, 5));
        // From a slab or a road's edge that is higher it goes from there.
        rim.north()[5] = 1;
        rims = new Rims(Made.level(8).part(0, 0, rim, Place.Seat.ONE, false).place(), new Frame(0, 0, 10, 10, Rotation.NONE), new int[] {70}, new int[1]);
        assertArrayEquals(new int[] {70, 71}, rims.range(5, -1, 5));
    }

    /** Wall to wall there is no land to shape, and what excludes each other is met halfway. */
    @Test
    void twoPartsSideBySide() {
        Place place = Made.level(8).part(0, 0, 10, 10, Place.Seat.OWN).part(10, 0, 10, 10, Place.Seat.OWN).place();
        Rims rims = new Rims(place, new Frame(0, 0, 20, 10, Rotation.NONE), new int[] {70, 76}, new int[2]);
        assertTrue(rims.columns().stream().noneMatch(c -> c.x() == 9 && c.side() == Direction.EAST), "an edge looks into the next part");
        assertArrayEquals(new int[] {73, 73}, rims.range(9, -1, 12));
    }
}
