package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ark.boat.BoatDrift.Slab;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class BoatDriftTest {
    /** A quay of single blocks, its edge along z at x 10. */
    private static List<Slab> quay() {
        List<Slab> blocks = new ArrayList<>();
        for (int x = 10; x < 13; x++) for (int z = -40; z < 40; z++) blocks.add(Slab.of(new AABB(x, -1, z, x + 1, 1, z + 1)));
        return blocks;
    }

    private static BoatDrift.Got ahead(List<Slab> about, BoatPose from, double by, double turn) {
        double a = Math.toRadians(from.yaw() + turn);
        return new BoatDrift(from, about).go(from, -Math.sin(a) * by, 0, Math.cos(a) * by, turn);
    }

    @Test
    void runsAlongAQuayAtAnyHeading() {
        for (int heading = -85; heading <= -5; heading += 5) {
            BoatPose at = new BoatPose(2, 0, -20, heading);
            List<Slab> quay = quay();
            int held = 0;
            for (int i = 0; i < 60; i++) {
                BoatDrift.Got got = ahead(quay, at, 0.4, 0);
                assertTrue(new BoatDrift(new BoatPose(-50, 0, 0, 0), quay).free(got.pose()), "in the quay at " + got.pose());
                if (got.aside() == 180) held++;
                at = got.pose();
            }
            double along = 60 * 0.4 * Math.cos(Math.toRadians(-heading));
            // Every bit of its way that is along the quay it goes: from where it touches, a little less.
            assertTrue(at.z() + 20 > along * 0.9, "at " + heading + " it stuck: " + at + " of " + along);
            if (heading > -80) assertEquals(0, held, "held at " + heading);
        }
    }

    @Test
    void stopsBeforeAWall() {
        BoatPose at = new BoatPose(0, 0, 0, -90);
        for (int i = 0; i < 30; i++) at = ahead(quay(), at, 0.4, 0).pose();
        assertEquals(10 - BoatShape.BOW, at.x(), 0.05);
    }

    @Test
    void turnsOffAQuayItLiesAt() {
        BoatPose at = new BoatPose(9.99 - BoatShape.BEAM, 0, 0, 0);
        for (int i = 0; i < 45; i++) {
            BoatDrift.Got got = new BoatDrift(at, quay()).go(at, 0, 0, 0, 1);
            assertTrue(got.turned(), "it could not turn at " + at);
            at = got.pose();
        }
        assertEquals(45, at.yaw(), 1e-6);
        assertTrue(at.x() < 5, "it is at " + at);
    }

    @Test
    void isNotHeldByWhatItIsIn() {
        List<Slab> about = List.of(Slab.of(new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5)));
        assertEquals(0.4, ahead(about, new BoatPose(0, 0, 0, 0), 0.4, 0).pose().z(), 1e-9);
    }

    @Test
    void goesUnderWhatIsHighEnough() {
        BoatPose from = new BoatPose(0, 0, 0, 0);
        assertEquals(0, ahead(List.of(Slab.of(new AABB(-3, 3, 5, 3, 4, 8))), from, 0.4, 0).aside());
        // The cabin is behind the bow: that passes under what would stop the cabin.
        assertEquals(0, ahead(List.of(Slab.of(new AABB(-3, 2, 5, 3, 4, 8))), from, 0.4, 0).aside());
        assertEquals(180, Math.abs(ahead(List.of(Slab.of(new AABB(-9, 2, 3.1, 9, 4, 8))), from, 0.4, 0).aside()));
    }

    @Test
    void doesNotRiseThroughACeilingNorSinkIntoTheGround() {
        BoatPose from = new BoatPose(0, 0, 0, 30);
        assertFalse(new BoatDrift(from, List.of(Slab.of(new AABB(-9, BoatShape.ROOF + 0.01, -9, 9, 4, 9)))).go(from, 0, 0.1, 0, 0).rose());
        BoatDrift.Got aground = new BoatDrift(from, List.of(Slab.of(new AABB(-9, -2, -9, 9, -0.76, 9)))).go(from, 0, -0.1, 0, 0);
        assertFalse(aground.rose());
        assertEquals(-0.06, aground.pose().y(), 0.005);
    }

    @Test
    void otherBoatsAreInTheWayAtAnyHeading() {
        for (int heading = 0; heading < 180; heading += 15) {
            List<Slab> other = BoatDrift.slabs(new BoatPose(0, 0, 20, heading));
            BoatPose at = new BoatPose(0, 0, 0, 0);
            for (int i = 0; i < 100; i++) {
                at = ahead(other, at, 0.4, 0).pose();
                assertTrue(new BoatDrift(new BoatPose(-50, 0, 0, 0), other).free(at), "in the other at " + heading);
            }
        }
    }
}
