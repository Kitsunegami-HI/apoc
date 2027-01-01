package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

class TideTest {
    private static final int ALL = 6000;
    private final Tide tide = new Tide(712, 0, Mth.TWO_PI, 4.5F);
    private final Tide.One one = new Tide.One();

    private double far(int i, float age, float time, float gone, float away) {
        tide.place(i, age, time, gone, away, one);
        return Math.hypot(one.x, one.z);
    }

    /** However many are gone and whatever the hour, none comes nearer than it says: nearer they are real. */
    @Test
    void noneComesTooNear() {
        for (float time = 0; time < 1200; time += 7.3F) for (int i = 0; i < ALL; i += 13) {
            double far = far(i, 300, time, i / 2F, 0);
            assertTrue(far >= Tide.CLOSEST, i + " at " + time + " is " + far + " off");
        }
    }

    /** They come in from the horizon, from all round; as some go the others move up. */
    @Test
    void theyComeInAndMoveUp() {
        int[] quarters = new int[4];
        for (int i = 0; i < ALL; i++) {
            double first = far(i, 0, 0, 0, 0), there = far(i, 200, 0, 0, 0);
            assertTrue(first > there + 60, i + " set out " + first + " off and stands " + there + " off");
            quarters[(one.x > 0 ? 1 : 0) + (one.z > 0 ? 2 : 0)]++;
            assertTrue(far(i, 200, 0, 1000, 0) <= there + 1e-3, i + " fell back");
        }
        for (int q : quarters) assertTrue(q > ALL / 5, "a side with only " + q);
    }

    /** From behind the real ones to far back there is no gap and no edge: each row is about as full as the one before it, or a little thinner. */
    @Test
    void thereIsNoGap() {
        int[] rows = new int[30];
        for (int i = 0; i < ALL; i++) rows[Math.min(29, (int) (far(i, 200, 0, 0, 0) / 10))]++;
        assertTrue(rows[0] > 50, "right behind the real ones there are " + rows[0]);
        for (int k = 2; k < 14; k++) {
            assertTrue(rows[k] < rows[k - 1] * 1.35 && rows[k] > rows[k - 1] * 0.5, "from " + k * 10 + " blocks off there are " + rows[k] + ": " + java.util.Arrays.toString(rows));
        }
    }

    /** None stands in anybody's way. */
    @Test
    void theyMakeWay() {
        for (int i = 0; i < 600; i++) {
            tide.place(i, 300, 0, 0, 0, one);
            one.makeWay(18, 3);
            assertTrue(Math.hypot(one.x - 18, one.z - 3) >= Tide.CLOSEST - 1e-3, i + " stands on somebody");
        }
    }

    /** The same on both sides, whoever asks; called back, they go. */
    @Test
    void theSameForEveryone() {
        Tide other = new Tide(712, 0, Mth.TWO_PI, 4.5F);
        Tide.One two = new Tide.One();
        for (int i = 0; i < ALL; i += 101) {
            tide.place(i, 33, 90, 12, 0, one);
            other.place(i, 33, 90, 12, 0, two);
            assertEquals(one.x, two.x);
            assertEquals(one.z, two.z);
            assertEquals(one.step, two.step);
            assertTrue(far(i, 210, 0, 0, 10) > far(i, 200, 0, 0, 0) + 25);
        }
    }
}
