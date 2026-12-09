package dev.apoc.raid.sortie;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.raid.sortie.SortieSummary.Bearing;
import org.junit.jupiter.api.Test;

/** The way to a corpse as the death summary words it (#129): north is -z, east +x. */
class BearingTest {
    private static int compass(int dx, int dz) {
        return new Bearing(true, dx, dz).compass();
    }

    @Test
    void theEightPoints() {
        assertEquals(0, compass(0, -100), "north");
        assertEquals(1, compass(70, -70), "north-east");
        assertEquals(2, compass(100, 0), "east");
        assertEquals(3, compass(70, 70), "south-east");
        assertEquals(4, compass(0, 100), "south");
        assertEquals(5, compass(-70, 70), "south-west");
        assertEquals(6, compass(-100, 0), "west");
        assertEquals(7, compass(-70, -70), "north-west");
    }

    @Test
    void sectorsSplitHalfWay() {
        assertEquals(0, compass(41, -100), "22 degrees east of north is still north");
        assertEquals(1, compass(42, -100), "23 degrees east of north is north-east");
        assertEquals(0, compass(-41, -100), "22 degrees west of north is still north");
        assertEquals(7, compass(-42, -100), "23 degrees west of north is north-west");
    }

    @Test
    void distanceAcrossTheGround() {
        assertEquals(50, new Bearing(false, 30, -40).distance());
        assertEquals(0, new Bearing(false, 0, 0).distance());
        assertEquals(0, compass(0, 0), "on the spot it reads north rather than failing");
    }
}
