package dev.apoc.raid.supply;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.junit.jupiter.api.Test;

class DropScheduleTest {
    private static final SupplyRules R = SupplyRules.DEFAULT;
    private static final long MINUTE = SupplyRules.TICKS_PER_MINUTE;

    private static DropSchedule begun(long now, long epoch, RandomSource random) {
        DropSchedule schedule = new DropSchedule();
        assertTrue(schedule.look(now, epoch, true, R, random), "no round began");
        return schedule;
    }

    @Test
    void theRollsComeInTheirWindows() {
        RandomSource random = RandomSource.create(5);
        long[] least = {Long.MAX_VALUE, Long.MAX_VALUE}, most = {0, 0};
        for (int i = 0; i < 3000; i++) {
            DropSchedule schedule = begun(1000, 3, random);
            for (int roll = 0; roll < DropSchedule.ROLLS; roll++) {
                least[roll] = Math.min(least[roll], schedule.dueAt(roll) - 1000);
                most[roll] = Math.max(most[roll], schedule.dueAt(roll) - 1000);
            }
        }
        assertTrue(least[0] >= 10 * MINUTE && most[0] <= 25 * MINUTE, "the first from " + least[0] + " to " + most[0]);
        assertTrue(least[0] < 10.2 * MINUTE && most[0] > 24.8 * MINUTE, "the first only from " + least[0] + " to " + most[0]);
        assertTrue(least[1] >= 50 * MINUTE && most[1] <= 70 * MINUTE, "the second from " + least[1] + " to " + most[1]);
        assertTrue(least[1] < 50.2 * MINUTE && most[1] > 69.8 * MINUTE, "the second only from " + least[1] + " to " + most[1]);
    }

    /** What is not made waits, however long; what is made is not made again this round. */
    @Test
    void aRollWaitsUntilItIsMadeAndIsMadeOnce() {
        RandomSource random = RandomSource.create(6);
        DropSchedule schedule = begun(0, 0, random);
        assertEquals(OptionalInt.empty(), schedule.due(schedule.dueAt(0) - 1), "due too soon");
        assertEquals(OptionalInt.of(0), schedule.due(schedule.dueAt(0)), "not due in time");
        assertEquals(OptionalInt.of(0), schedule.due(120 * MINUTE), "a roll nobody was there for is lost");
        schedule.roll(0, R, random);
        assertEquals(OptionalInt.of(1), schedule.due(120 * MINUTE), "both due, the second does not follow the first");
        schedule.roll(1, R, random);
        assertEquals(OptionalInt.empty(), schedule.due(Long.MAX_VALUE), "a roll came twice");
        assertFalse(schedule.look(500 * MINUTE, 0, true, R, random), "a new round without a new map");
    }

    /** Four in ten, by turns up to one in ten more or less. */
    @Test
    void theChanceIsWhatTheRulesSay() {
        RandomSource random = RandomSource.create(7);
        int came = 0, rolls = 60_000;
        DropSchedule schedule = begun(0, 0, random);
        for (int i = 0; i < rolls; i++) if (schedule.roll(0, R, random)) came++;
        assertEquals(0.4, came / (double) rolls, 0.01, "the share of rolls that bring a crate");

        assertTrue(schedule.roll(0, R, draws(0.999999, 0.49)), "at most the chance is not half");
        assertFalse(schedule.roll(0, R, draws(0.999999, 0.51)), "at most the chance is more than half");
        assertTrue(schedule.roll(0, R, draws(0, 0.29)), "at least the chance is not three in ten");
        assertFalse(schedule.roll(0, R, draws(0, 0.31)), "at least the chance is more than three in ten");
    }

    /** A source whose next doubles are these. */
    private static RandomSource draws(double... values) {
        return new LegacyRandomSource(0) {
            private int next;

            @Override
            public double nextDouble() {
                return values[next++];
            }
        };
    }

    @Test
    void aRoundEndsWithASurgeOrWithoutThemAfterItsMinutes() {
        RandomSource random = RandomSource.create(8);
        DropSchedule schedule = begun(0, 4, random);
        assertEquals(1, schedule.round());
        schedule.roll(0, R, random);
        assertFalse(schedule.look(1000 * MINUTE, 4, true, R, random), "a round ended by time with the surge on");
        assertTrue(schedule.look(1000 * MINUTE, 5, true, R, random), "a surge ended no round");
        assertEquals(2, schedule.round());
        assertFalse(schedule.done(0), "a new round began with a roll made");
        assertTrue(schedule.dueAt(0) >= 1010 * MINUTE, "the new round's rolls are not counted from its beginning");

        assertFalse(schedule.look(1000 * MINUTE + 130 * MINUTE - 1, 9, false, R, random), "with the surge off, a round ended early");
        assertTrue(schedule.look(1000 * MINUTE + 130 * MINUTE, 9, false, R, random), "with the surge off, a round did not end");
    }

    /** Read back, it neither rolls again nor forgets a roll, and its times are what they were. */
    @Test
    void loadingRollsNothingAgainAndLosesNothing() {
        RandomSource random = RandomSource.create(9);
        DropSchedule schedule = begun(777, 2, random);
        schedule.roll(0, R, random);
        DropSchedule back = new DropSchedule();
        back.load(schedule.save());
        assertEquals(1, back.round());
        assertTrue(back.done(0), "the roll made is forgotten");
        assertFalse(back.done(1), "the roll not made is taken for made");
        assertEquals(schedule.dueAt(0), back.dueAt(0));
        assertEquals(schedule.dueAt(1), back.dueAt(1));
        assertFalse(back.look(schedule.dueAt(1), 2, true, R, random), "loading began a new round");
        assertEquals(OptionalInt.of(1), back.due(schedule.dueAt(1)), "the roll left is not due when it was to be");
        assertFalse(back.look(777 + 130 * MINUTE - 1, 2, false, R, random), "the round's beginning is forgotten");
        assertTrue(back.look(777 + 130 * MINUTE, 2, false, R, random), "the round's beginning is forgotten");
    }
}
