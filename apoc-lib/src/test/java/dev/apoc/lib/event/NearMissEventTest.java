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
        assertEquals(20, pass.along(), 1e-9, "after 20 blocks");
        assertEquals(new Vec3(0, 0.9, 20), pass.at(), "nearest them on its way");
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

    @Test
    void aRoundComesNearestWhereverItsWayLeads() {
        // Up and away at a slant: nearest them a little short of 20 blocks along.
        Vec3 to = new Vec3(0, 30.9, 100);
        NearMissEvent.Pass pass = NearMissEvent.pass(MUZZLE, to, BODY);
        assertNotNull(pass);
        Vec3 on = to.subtract(MUZZLE).normalize();
        assertEquals(BODY.getCenter().subtract(MUZZLE).dot(on), pass.along(), 1e-9);
        assertEquals(Math.sqrt(BODY.distanceToSqr(pass.at())), pass.miss(), 1e-9);
    }
}
