package dev.apoc.mobs.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** What a hauler's chain lets a boat do, and somebody on its hook. */
class HeldTest {
    private static final double LONG = 12, E = 1.0E-9;

    /** Within its length a boat goes as she likes. */
    @Test
    void slackChainIsNone() {
        Vec3 by = new Vec3(0.3, -0.02, -0.4);
        assertEquals(by, Held.leash(new Vec3(5, 8, 0), by, LONG));
    }

    /** At its end she gets no further, but round it, and stays as high as she is. */
    @Test
    void atItsEndSheGoesRound() {
        Vec3 at = new Vec3(Math.sqrt(144 - 64), 8, 0), from = at;
        for (int i = 0; i < 200; i++) {
            at = at.add(Held.leash(at, new Vec3(0.2, 0, 0.3), LONG));
            assertTrue(at.length() <= LONG + 1e-6, "she is " + at.length() + " off");
            assertEquals(8, at.y, E);
        }
        assertTrue(at.z > 6 && at.x < from.x, "she did not get round: " + at);
    }

    /** Further off already than it is long, she is not drawn in; nor does she get any further. */
    @Test
    void itDoesNotDrawHerIn() {
        Vec3 at = new Vec3(13, 5, 0);
        assertEquals(Vec3.ZERO, Held.leash(at, Vec3.ZERO, LONG));
        assertEquals(at.length(), at.add(Held.leash(at, new Vec3(0.4, 0, 0), LONG)).length(), E);
        assertEquals(new Vec3(-0.4, 0, 0), Held.leash(at, new Vec3(-0.4, 0, 0), LONG));
    }

    /** Somebody goes in at its pace whatever they do along the chain, keeps half of what they do aside, and stops before him. */
    @Test
    void somebodyIsHauledIn() {
        Vec3 way = new Vec3(0, -9, 0);
        near(new Vec3(0, -0.15, 0), Held.haul(way, new Vec3(0, 0.4, 0), 1.3, 0.15, 0.5));
        near(new Vec3(0.1, -0.15, 0), Held.haul(way, new Vec3(0.2, 0, 0), 1.3, 0.15, 0.5));
        near(new Vec3(0, -0.05, 0), Held.haul(new Vec3(0, -1.35, 0), Vec3.ZERO, 1.3, 0.15, 0.5));
        near(Vec3.ZERO, Held.haul(new Vec3(0, -1, 0), new Vec3(0, 0.4, 0), 1.3, 0.15, 0.5));
    }

    private static void near(Vec3 expected, Vec3 actual) {
        assertTrue(expected.distanceTo(actual) < E, actual + ", not " + expected);
    }
}
