package dev.apoc.fx.client.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class FlickerTest {
    @Test
    void itIsTheSameForAllWhoSeeIt() {
        long seed = Flicker.seed(new BlockPos(40, -57, 7));
        for (int i = 0; i < 100; i++) assertEquals(Flicker.FAULTY.at(seed, i * 0.37), Flicker.FAULTY.at(seed, i * 0.37));
    }

    /** A broken lamp is on most of the time, and goes out now and then: never more than three times in any second. */
    @Test
    void aBrokenOneGoesOutNowAndThen() {
        for (int lamp = 0; lamp < 40; lamp++) {
            long seed = Flicker.seed(new BlockPos(lamp, 60, -3 * lamp));
            double all = 0, least = 1;
            boolean out = false;
            ArrayDeque<Double> went = new ArrayDeque<>();
            for (int i = 0; i < 30000; i++) {
                double seconds = i * 0.01, now = Flicker.FAULTY.at(seed, seconds);
                assertTrue(now >= 0 && now <= 1);
                all += now;
                least = Math.min(least, now);
                if (now < 0.4 && !out) went.add(seconds);
                out = now < 0.4;
                while (!went.isEmpty() && went.peek() < seconds - 1) went.poll();
                assertTrue(went.size() <= 3, "it goes out " + went.size() + " times in a second");
            }
            assertTrue(all / 30000 > 0.6 && least < 0.15, "it is " + all / 30000 + " on, and " + least + " at least");
        }
    }

    @Test
    void anAlarmIsNeverOut() {
        for (int i = 0; i < 1000; i++) assertTrue(Flicker.PULSE.at(0, i * 0.01) >= 0.39);
    }
}
