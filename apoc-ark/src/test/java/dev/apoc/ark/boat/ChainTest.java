package dev.apoc.ark.boat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ChainTest {
    /** A boat of no size that wants to go by {@code speed} a tick at {@code course}, for so many ticks. */
    private static final class Sails {
        Vec3 at, went = Vec3.ZERO;
        double speed, jolt, most;

        Sails(Vec3 at) {
            this.at = at;
        }

        void go(List<Chain> chains, double course, double ahead, int ticks) {
            for (int i = 0; i < ticks; i++) {
                speed = Helm.speed(speed, ahead > 0 ? 1 : 0, 1);
                Vec3 step = new Vec3(-Math.sin(course) * speed, 0, Math.cos(course) * speed), let = Chain.let(chains, at, went, step);
                assertTrue(Chain.allow(chains, at, went, let), "it goes further than it is let");
                speed = let.horizontalDistance();
                jolt = Math.max(jolt, let.subtract(went).length());
                at = at.add(let);
                went = let;
                for (Chain chain : chains) most = Math.max(most, at.distanceTo(chain.to()));
            }
        }
    }

    private static final Vec3 BOTTOM = new Vec3(3, 50, -4);

    @Test
    void sheSlowsDownToItsEndAndStaysThere() {
        List<Chain> chain = List.of(new Chain(BOTTOM, 20));
        Sails boat = new Sails(new Vec3(3, 62, -4));
        boat.go(chain, 0, 1, 300);
        assertEquals(20, boat.at.distanceTo(BOTTOM), 0.02);
        assertEquals(16, boat.at.z + 4, 0.02);
        assertTrue(boat.most <= 20 + 1e-6, "it went as far as " + boat.most);
        assertTrue(boat.jolt < 0.045, "its speed changed by " + boat.jolt + " in a tick");
        assertEquals(0, boat.speed, 0.01);
    }

    @Test
    void sheSwingsRoundItAndComesCloser() {
        List<Chain> chain = List.of(new Chain(BOTTOM, 20));
        Sails boat = new Sails(new Vec3(3, 62, -4));
        boat.go(chain, 0, 1, 200);
        // Nearly square to it, a little outwards: round it at her pace, and no further off.
        double way = 0;
        for (int i = 0; i < 100; i++) {
            Vec3 was = boat.at;
            boat.go(chain, Math.atan2(-(boat.at.x - 3), boat.at.z + 4) + 1.3, 1, 1);
            way += boat.at.distanceTo(was);
        }
        assertTrue(way > 12, "it swung by " + way);
        assertTrue(boat.most <= 20 + 1e-4, "it went as far as " + boat.most);
        // Back to it nothing holds her.
        Vec3 from = boat.at;
        boat.go(chain, Math.atan2(boat.at.x - 3, -(boat.at.z + 4)), 1, 30);
        assertTrue(boat.at.distanceTo(from) > 2.5, "it came closer by " + boat.at.distanceTo(from));
    }

    @Test
    void caughtAtItsEndSheIsBroughtUpAndNotDrawnBack() {
        for (double length : new double[] {12.5, 14, 18}) {
            Sails boat = new Sails(new Vec3(3, 62, -4));
            boat.go(List.of(), 0, 1, 70);
            boat.jolt = 0;
            double was = boat.at.z;
            for (int i = 0; i < 200; i++) {
                boat.go(List.of(new Chain(BOTTOM, length)), 0, 1, 1);
                assertTrue(boat.at.z >= was - 1e-9, "it was drawn back");
                was = boat.at.z;
            }
            boat.jolt = 0;
            boat.go(List.of(new Chain(BOTTOM, length)), 0, 1, 1);
            assertTrue(boat.jolt < 1e-3 && boat.speed < 0.01, "it does not come to rest");
        }
        Sails boat = new Sails(new Vec3(3, 62, -4));
        boat.go(List.of(), 0, 1, 70);
        double from = boat.at.z;
        boat.jolt = 0;
        boat.go(List.of(new Chain(BOTTOM, 12)), 0, 1, 100);
        assertTrue(boat.at.z - from < 2.3 && boat.jolt < 0.07, "it was brought up in " + (boat.at.z - from) + " blocks, by " + boat.jolt + " a tick");
    }

    @Test
    void whatDoesNotHoldHerLeavesHerStepAsItIs() {
        Vec3 step = new Vec3(0.3, 0.01, 0.2);
        assertSame(step, Chain.let(List.of(), BOTTOM, Vec3.ZERO, step));
        assertSame(step, Chain.let(List.of(new Chain(BOTTOM, 40)), BOTTOM.add(1, 12, 1), Vec3.ZERO, step));
    }

    @Test
    void betweenTwoSheGoesWhereBothLetHer() {
        List<Chain> two = List.of(new Chain(new Vec3(0, 60, 0), 10), new Chain(new Vec3(12, 60, 0), 10));
        Sails boat = new Sails(new Vec3(6, 60, 0));
        boat.go(two, 0.2, 1, 400);
        assertEquals(8, boat.at.z, 0.05);
        assertEquals(6, boat.at.x, 0.1);
        assertTrue(boat.most <= 10 + 1e-3, "it went as far as " + boat.most);
    }
}
