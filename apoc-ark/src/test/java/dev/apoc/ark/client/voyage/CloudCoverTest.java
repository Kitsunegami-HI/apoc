package dev.apoc.ark.client.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CloudCoverTest {
    /** The cover over a stretch of the clouds' ground, sampled every 37 blocks over 20 km. */
    private static double[] covers(double rain, double thunder) {
        double[] out = new double[540];
        for (int i = 0; i < out.length; i++) out[i] = CloudCover.cover(rain, thunder, CloudCover.field(i * 37.0, i * 13.0 - 4000));
        return out;
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double v : values) sum += v;
        return sum / values.length;
    }

    private static double share(double[] values, double over) {
        int n = 0;
        for (double v : values) if (v > over) n++;
        return n / (double) values.length;
    }

    @Test
    void clearIsLessCloudyThanRainThanThunder() {
        double clear = mean(covers(0, 0)), rain = mean(covers(1, 0)), storm = mean(covers(1, 1));
        assertTrue(clear < rain && rain < storm, clear + " < " + rain + " < " + storm);
        // Clear: mostly open ground, a bank here and there.
        double[] clearSky = covers(0, 0);
        double puffy = 0;
        for (double c : clearSky) puffy += CloudCover.puffs(c);
        assertTrue(puffy / clearSky.length < 0.35, "clear weather is " + puffy / clearSky.length + " puffs");
        assertTrue(share(clearSky, 0.4) > 0.02, "no thick bank anywhere in clear weather");
        // A storm: nearly overcast, a gap or two.
        double[] storm2 = covers(1, 1);
        double sheet = 0;
        for (double c : storm2) sheet += CloudCover.sheet(c);
        assertTrue(sheet / storm2.length > 0.7, "a storm is only " + sheet / storm2.length + " overcast");
        assertTrue(share(storm2, 0.75) < 0.98, "no gap anywhere in a storm");
        // Each level of weather is cloudier at every place, never less.
        for (int i = 0; i < 200; i++) {
            double field = CloudCover.field(i * 91.0, -i * 53.0);
            assertTrue(CloudCover.cover(0, 0, field) <= CloudCover.cover(0.5, 0, field));
            assertTrue(CloudCover.cover(0.5, 0, field) <= CloudCover.cover(1, 0, field));
            assertTrue(CloudCover.cover(1, 0, field) <= CloudCover.cover(1, 1, field));
        }
    }

    @Test
    void greyerInRainDarkerInAStorm() {
        assertEquals(1, CloudCover.shade(0, 0), 1e-6);
        assertTrue(CloudCover.shade(1, 0) < CloudCover.shade(0, 0));
        assertTrue(CloudCover.shade(1, 1) < CloudCover.shade(1, 0));
    }

    @Test
    void variesByPlaceSlowlyAndTheSameForEveryone() {
        double[] clear = covers(0.5, 0);
        double min = 1, max = 0;
        for (double c : clear) {
            min = Math.min(min, c);
            max = Math.max(max, c);
        }
        assertTrue(max - min > 0.5, "the cover hardly varies by place: " + min + " to " + max);
        // Slow: a few blocks on, nearly the same.
        for (int i = 0; i < 200; i++) {
            double x = i * 211.0, z = i * 97.0;
            assertEquals(CloudCover.field(x, z), CloudCover.field(x + 4, z + 4), 0.03);
            assertTrue(CloudCover.field(x, z) >= 0 && CloudCover.field(x, z) <= 1);
        }
        assertEquals(CloudCover.field(12345.5, -678.25), CloudCover.field(12345.5, -678.25));
    }

    @Test
    void theWeatherEasesWithoutJumps() {
        double rain = 0;
        double last = 0;
        for (int frame = 0; frame < 600; frame++) {
            rain = CloudCover.ease(rain, 1, 1 / 60.0);
            assertTrue(rain >= last && rain <= 1, "rain went " + last + " to " + rain);
            assertTrue(rain - last < 0.03, "a jump of " + (rain - last) + " in a frame");
            last = rain;
        }
        assertEquals(1, rain, 0.01, "not there after ten seconds");
        assertEquals(0.5, CloudCover.ease(0.5, 0.5, 1), 1e-12);
        assertEquals(0.2, CloudCover.ease(0.2, 0.9, 0), 1e-12);
    }
}
