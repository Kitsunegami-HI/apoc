package dev.apoc.lib.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class NearMissEventTest {
    /** Someone standing at x 3, z 20: a player's box, 0.6 wide and 1.8 high, feet at y 0. */
    private static final AABB BODY = new AABB(2.7, 0, 19.7, 3.3, 1.8, 20.3);
    private static final Vec3 MUZZLE = new Vec3(0, 0.9, 0);

    @Test
    void aRoundGoesPastSomeoneBesideItsWay() {
        NearMissEvent.Pass pass = NearMissEvent.pass(MUZZLE, new Vec3(0, 0.9, 100), BODY);
        assertNotNull(pass, "it goes past them");
        assertEquals(20, pass.along(), 1e-4, "after 20 blocks, as it passes their middle");
        assertEquals(0, pass.at().distanceTo(new Vec3(0, 0.9, 20)), 1e-4, "nearest them on its way");
        assertEquals(2.7, pass.miss(), 1e-9, "2.7 blocks from their side");
    }

    @Test
    void aRoundThroughSomeoneMissesThemByNothing() {
        NearMissEvent.Pass pass = NearMissEvent.pass(new Vec3(3, 0.9, 0), new Vec3(3, 0.9, 100), BODY);
        assertNotNull(pass);
        assertEquals(0, pass.miss(), 1e-9);
    }

    @Test
    void aRoundThatStopsShortOrStartsBesideThemDoesNotGoPast() {
        assertNull(NearMissEvent.pass(MUZZLE, new Vec3(0, 0.9, 15), BODY), "it stops before it gets there");
        assertNull(NearMissEvent.pass(new Vec3(0, 0.9, 25), new Vec3(0, 0.9, 100), BODY), "it starts past them");
        assertNull(NearMissEvent.pass(new Vec3(0, 0.9, 100), new Vec3(0, 0.9, 25), BODY), "it flies away from them");
        assertNull(NearMissEvent.pass(MUZZLE, MUZZLE, BODY), "it goes nowhere");
    }

    /** Someone with their feet at the origin, a player's size. */
    private static final AABB AT_ORIGIN = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    @Test
    void aRoundAtASlantComesNearestTheBodyNotItsMiddle() {
        // Worked out apart, by stepping along the way two million times.
        NearMissEvent.Pass past = NearMissEvent.pass(new Vec3(-10, -5.1, 0), new Vec3(10, 14.9, 0), AT_ORIGIN);
        assertNotNull(past);
        assertEquals(1.97990, past.miss(), 1e-4, "it goes by the body's corner, not its middle");
        assertEquals(Math.sqrt(AT_ORIGIN.distanceToSqr(past.at())), past.miss(), 1e-9);
        assertEquals(0.415 * Math.sqrt(800), past.along(), 1e-3);
        NearMissEvent.Pass wide = NearMissEvent.pass(new Vec3(-10, 0.57, 0), new Vec3(10, 20.57, 0), AT_ORIGIN);
        assertNotNull(wide);
        assertEquals(5.98919, wide.miss(), 1e-4, "just within six blocks");
        NearMissEvent.Pass through = NearMissEvent.pass(new Vec3(-10, -8, 0), new Vec3(10, 12, 0), AT_ORIGIN);
        assertNotNull(through);
        assertEquals(0, through.miss(), 1e-5, "it goes through a corner of the body");
    }

    @Test
    void aRoundNearestTheBodyWhereItStopsDoesNotGoPast() {
        assertNull(NearMissEvent.pass(new Vec3(-10, -5.1, 0), new Vec3(-1.8, 3.1, 0), AT_ORIGIN),
                "nearest them where it hits something, short of them");
    }
}
