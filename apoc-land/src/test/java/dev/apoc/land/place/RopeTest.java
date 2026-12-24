package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class RopeTest {
    /** From end to end, as deep as it is to be between two alike, bent one way only, and no steeper than a block of it shows. */
    @Test
    void itHangsAsARopeDoes() {
        for (int[] c : new int[][] {{47, 4}, {95, 8}, {16, 2}}) for (int rise = -c[0] / 2; rise <= c[0] / 2; rise++) {
            int[] rope = Rope.curve(c[0], rise, c[1]);
            assertNotNull(rope, c[0] + " long and " + rise + " higher");
            assertEquals(c[0] + 1, rope.length);
            assertEquals(0, rope[0]);
            assertEquals(8 * rise, rope[c[0]], "where it ends, " + rise + " higher");
            assertEquals(-8.0 * c[1] + 4 * rise, (rope[c[0] / 2] + rope[c[0] / 2 + 1]) / 2.0, 8, "how deep it hangs in its middle, " + rise + " higher");
            for (int i = 1; i < rope.length; i++) assertTrue(Math.abs(rope[i] - rope[i - 1]) <= 8, "too steep at " + i);
            // By eighths it is off by one at most: over four blocks it bends down no more than that.
            for (int i = 8; i < rope.length; i++) assertTrue(rope[i] - 2 * rope[i - 4] + rope[i - 8] >= -2, "it bends up and down again at " + i + ", " + rise + " higher");
        }
        assertEquals(-32, java.util.Arrays.stream(Rope.curve(47, 0, 4)).min().orElseThrow(), 1, "how deep a level one hangs");
        assertNull(Rope.curve(47, 40, 4), "it climbs more than one in one");
        assertArrayEquals(new int[] {0, 8, 16, 24}, Rope.curve(3, 3, 0), "one without slack is straight");
    }

    /** Each block of it begins where the last one ended, over the borders of its pieces too, and is a state the block has. */
    @Test
    void itNeverBreaksOff() {
        for (Direction way : Direction.Plane.HORIZONTAL) for (int rise : new int[] {-20, -3, 0, 7, 20}) {
            int[] rope = Rope.curve(47, rise, 4);
            List<Rope.Length> all = Rope.lengths(new BlockPos(5, 80, -9), way, rope, 0);
            assertEquals(47, all.size());
            int last = 8 * 80;
            for (int i = 0; i < all.size(); i++) {
                Rope.Length l = all.get(i);
                assertEquals(new BlockPos(5, 0, -9).relative(way, i), l.at().atY(0));
                assertTrue(l.height() >= 0 && l.height() < 8 && l.rise() >= 0 && l.rise() <= 8, l + " is none");
                int behind = 8 * l.at().getY() + l.height(), before = behind + l.rise();
                assertTrue(l.facing() == way || l.facing() == way.getOpposite());
                assertEquals(last, l.facing() == way ? behind : before, "it breaks off at " + i);
                last = l.facing() == way ? before : behind;
            }
            assertEquals(8 * (80 + rise), last);
        }
    }

    /** Torn it goes down from the clamp to the floor of a cell and hangs from there, as long as it is to be, all in one. */
    @Test
    void aTornOneHangsFromItsClamp() {
        for (int out = 0; out <= 3; out++) for (int down : new int[] {32, 45, 71}) {
            Direction way = Direction.SOUTH;
            List<Rope.Length> all = Rope.torn(new BlockPos(0, 90, 0), way, out, down).lengths();
            int bottom = List.of(90, 89, 89, 88).get(out), hangs = (down + 7) / 8, last = 8 * 90;
            assertEquals(out + hangs, all.size());
            for (Rope.Length l : all.subList(0, out)) {
                assertTrue(l.facing() == way.getOpposite() && l.rise() > 0 && l.rise() <= 8, "it does not fall: " + l);
                assertEquals(last, 8 * l.at().getY() + l.height() + l.rise(), "it breaks off");
                last = 8 * l.at().getY() + l.height();
            }
            assertEquals(8 * bottom, last, "it hangs from the floor of a cell");
            for (int i = 0; i < hangs; i++) {
                Rope.Length l = all.get(out + i);
                assertEquals(new BlockPos(0, bottom - 1 - i, out), l.at());
                assertEquals(way.getOpposite(), l.facing(), "it hangs on the side of the clamp");
                assertEquals(9, l.rise());
                assertEquals(i == hangs - 1 ? 8 * hangs - down : 0, l.height());
            }
        }
    }
}
