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

    /** They come in from the horizon, all about, and stand thickest in front; as some go the others move up. */
    @Test
    void theyComeInAndMoveUp() {
        int near = 0, back = 0;
        int[] quarters = new int[4];
        for (int i = 0; i < ALL; i++) {
            double first = far(i, 0, 0, 0, 0), there = far(i, 200, 0, 0, 0);
            assertTrue(first > there + 60, i + " set out " + first + " off and stands " + there + " off");
            quarters[(one.x > 0 ? 1 : 0) + (one.z > 0 ? 2 : 0)]++;
            if (there < 80) near++;
            else if (there > 110) back++;
            assertTrue(far(i, 200, 0, 1000, 0) <= there + 1e-3, i + " fell back");
        }
        assertTrue(near > ALL / 2 && back > ALL / 20, near + " in front, " + back + " far behind");
        for (int q : quarters) assertTrue(q > ALL / 5, "a side with only " + q);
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
