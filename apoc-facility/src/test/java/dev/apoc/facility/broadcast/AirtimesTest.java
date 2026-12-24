package dev.apoc.facility.broadcast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** When a town hears something. */
class AirtimesTest {
    private static final List<Integer> FIVE = List.of(11000);

    /** All that come unasked in the first {@code days} days, by looks at the clock as far apart as the game's. */
    private static List<Long> unasked(long seed, String town, double every, int days) {
        List<Long> found = new ArrayList<>();
        for (long t = 0; t < (long) days * Airtimes.DAY; t += 10) {
            OptionalLong at = Airtimes.unasked(seed, town, every, FIVE, t, t + 10);
            if (at.isPresent()) found.add(at.getAsLong());
        }
        return found;
    }

    @Test
    void thereIsOneInTwoDaysAndNeverTwoInHalfADay() {
        boolean[] hours = new boolean[24];
        for (long seed = 1; seed <= 20; seed++) {
            List<Long> found = unasked(seed, "12_-40", 2, 100);
            assertTrue(Math.abs(found.size() - 50) <= 1, found.size() + " in a hundred days");
            for (int i = 1; i < found.size(); i++) assertTrue(found.get(i) - found.get(i - 1) >= Airtimes.APART, "two within " + (found.get(i) - found.get(i - 1)) + " ticks");
            for (long at : found) {
                long hour = Math.floorMod(at, Airtimes.DAY);
                assertTrue(Math.abs(hour - 11000) >= Airtimes.CLEAR, "one at " + hour + ", on top of the tune");
                hours[(int) (hour / 1000)] = true;
            }
        }
        // At any hour, by night too: but for the one the tune is in.
        for (int i = 0; i < 24; i++) assertTrue(hours[i] || i == 10 || i == 11, "never in hour " + i);
    }

    @Test
    void asOftenAsTheConfigSays() {
        assertTrue(Math.abs(unasked(3, "0_0", 5, 200).size() - 40) <= 1);
        List<Long> daily = unasked(3, "0_0", 1, 100);
        assertTrue(Math.abs(daily.size() - 100) <= 1);
        for (int i = 1; i < daily.size(); i++) assertTrue(daily.get(i) - daily.get(i - 1) >= Airtimes.APART);
    }

    @Test
    void oneTownDoesNotSpeakWithTheNext() {
        assertTrue(!unasked(3, "0_0", 2, 50).equals(unasked(3, "0_1", 2, 50)));
        assertEquals(unasked(3, "0_0", 2, 50), unasked(3, "0_0", 2, 50));
    }

    @Test
    void whatHasItsHourComesOnceADay() {
        int found = 0;
        for (long t = 5000; t < 5000 + 10L * Airtimes.DAY; t += 10) if (Airtimes.daily(11000, t, t + 10).isPresent()) found++;
        assertEquals(10, found);
        assertEquals(OptionalLong.of(11000), Airtimes.daily(11000, 10999, 11000));
        assertEquals(OptionalLong.empty(), Airtimes.daily(11000, 11000, 11010));
    }
}
