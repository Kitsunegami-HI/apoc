package dev.apoc.raid.supply;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FlightTest {
    private static final Vec3 SITE = new Vec3(300, 64, -100);

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** Over the people first, then over the site when it says it is, at its speed all the way. */
    @Test
    void itPassesOverThePeopleThenTheSite() {
        List<Vec3> people = List.of(new Vec3(-10, 70, 50), new Vec3(10, 60, 50));
        Flight flight = Flight.over(people, SITE, 70, RandomSource.create(1));
        assertEquals(0, flat(flight.at(flight.site()), SITE), 4, "off the site when it is to be over it");
        assertEquals(SITE.y + Flight.ALTITUDE, flight.at(flight.site()).y, 1e-6);
        double nearest = Double.MAX_VALUE;
        int when = 0;
        for (int t = 0; t <= flight.ticks(); t++) {
            double apart = flat(flight.at(t), new Vec3(0, 0, 50));
            if (apart < nearest) {
                nearest = apart;
                when = t;
            }
        }
        assertTrue(nearest < 4, "it passes the people " + nearest + " blocks away");
        assertTrue(when < flight.site(), "it is over the site before it is over the people");
        assertEquals(70 / 20.0, flight.at(100).distanceTo(flight.at(99)), 0.05);
        assertTrue(flat(flight.from(), new Vec3(0, 0, 50)) >= 600, "it starts in earshot");
        assertTrue(flat(flight.to(), SITE) >= 600, "it ends in earshot");
    }

    /** With nobody to say which way, or them right there, it comes from anywhere. */
    @Test
    void withoutAWayItComesFromAnywhere() {
        RandomSource random = RandomSource.create(2);
        for (List<Vec3> people : List.of(List.<Vec3>of(), List.of(SITE.add(3, 0, 3)))) {
            Set<Integer> quarters = new HashSet<>();
            for (int i = 0; i < 100; i++) {
                Flight flight = Flight.over(people, SITE, 70, random);
                assertEquals(0, flat(flight.at(flight.site()), SITE), 4);
                quarters.add((flight.from().x > SITE.x ? 1 : 0) + (flight.from().z > SITE.z ? 2 : 0));
            }
            assertEquals(4, quarters.size());
        }
    }
}
