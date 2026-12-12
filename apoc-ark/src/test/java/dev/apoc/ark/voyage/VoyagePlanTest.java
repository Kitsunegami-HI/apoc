package dev.apoc.ark.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class VoyagePlanTest {
    /** 3000 blocks east and 1000 north, ordered at tick 1000, setting off 10 s later (at tick 1200), at 3.4 blocks a second. */
    private static final VoyagePlan PLAN = VoyagePlan.of(Level.OVERWORLD, 100, 200, 3100, -800, 1000, 200, 3.4, 90 * 20, 128);

    @Test
    void mooredUntilItSetsOffThenSailsAtItsSpeed() {
        assertEquals(VoyagePlan.Phase.DEPARTING, PLAN.phase(1199));
        VoyagePlan.Point moored = PLAN.at(1100);
        assertEquals(100, moored.x(), 1e-9);
        assertEquals(200, moored.z(), 1e-9);
        assertEquals(0, moored.speed(), 1e-9);
        assertEquals(VoyagePlan.Phase.FLYING, PLAN.phase(1300));
        // Gathering speed for 20 s, then at 3.4 blocks a second.
        assertEquals(3.4 / 20 / 2, PLAN.at(1200 + VoyagePlan.ACCEL_TICKS / 2.0).speed(), 1e-9);
        assertEquals(3.4 / 20, PLAN.at(1200 + VoyagePlan.ACCEL_TICKS + 100).speed(), 1e-9);
        assertEquals(3.4 / 20, PLAN.throttle(1200 + VoyagePlan.ACCEL_TICKS + 100) * PLAN.speed(), 1e-9);
    }

    @Test
    void takesAsLongAsItsLengthAtItsSpeed() {
        double length = Math.hypot(3000, 1000), r = 128;
        double leg = Math.sqrt(length * length - r * r);
        assertEquals(1200 + leg / (3.4 / 20) + VoyagePlan.ACCEL_TICKS / 2.0, PLAN.holdFrom(), 1e-6);
    }

    @Test
    void noJumpAndNoSharpTurnAnywhere() {
        VoyagePlan spiral = PLAN.spiralFrom((long) PLAN.holdFrom() + 3000);
        double last = Double.NaN;
        VoyagePlan.Point before = null;
        for (double t = 1100; t < spiral.arrives() + 100; t += 0.25) {
            VoyagePlan.Point p = spiral.at(t);
            if (before != null) {
                double step = Math.hypot(p.x() - before.x(), p.z() - before.z());
                assertTrue(step <= 0.25 * spiral.speed() * 1.5 + 1e-6, "jumped " + step + " at " + t);
                // The way it goes turns gently: velocity changes little from one quarter tick to the next.
                double dv = Math.hypot(p.vx() - before.vx(), p.vz() - before.vz());
                assertTrue(dv <= 0.01 * spiral.speed() + 1e-9, "turned sharply at " + t + ": " + dv);
            }
            before = p;
            last = t;
        }
        assertTrue(last > spiral.arrives());
    }

    @Test
    void holdsRoundItsDestinationUntilToldToMoor() {
        double holds = PLAN.holdFrom();
        assertEquals(VoyagePlan.Phase.HOLDING, PLAN.phase(holds + 1));
        for (double t = holds; t < holds + 20_000; t += 97) {
            VoyagePlan.Point p = PLAN.at(t);
            assertEquals(128, Math.hypot(p.x() - 3100, p.z() + 800), 1e-6, "off the circle at " + t);
            assertEquals(PLAN.speed(), p.speed(), 1e-9);
        }
        assertEquals(-1, PLAN.arrives());
    }

    @Test
    void spiralsInAndMoorsOnTheSpot() {
        long told = (long) PLAN.holdFrom() + 5000;
        VoyagePlan arriving = PLAN.spiralFrom(told);
        assertEquals(told, arriving.spiralStart());
        assertEquals(VoyagePlan.Phase.ARRIVING, arriving.phase(told + 1));
        assertTrue(arriving.spiralTicks() >= VoyagePlan.MIN_SPIRAL_TICKS && arriving.spiralTicks() <= VoyagePlan.MAX_SPIRAL_TICKS);
        assertEquals(VoyagePlan.Phase.ARRIVED, arriving.phase(arriving.arrives()));
        VoyagePlan.Point end = arriving.at(arriving.arrives() - 0.01);
        assertEquals(3100, end.x(), 0.01);
        assertEquals(-800, end.z(), 0.01);
        assertTrue(end.speed() < 1e-3, "still going " + end.speed());
        VoyagePlan.Point moored = arriving.at(arriving.arrives() + 50);
        assertEquals(3100, moored.x(), 1e-9);
        assertEquals(-800, moored.z(), 1e-9);
        // Slowing all the way in: never faster than on the circle.
        double last = arriving.speed() + 1e-9;
        for (double t = told; t <= arriving.arrives(); t += 5) {
            double speed = arriving.at(t).speed();
            assertTrue(speed <= last + 1e-9, "sped up spiralling in, at " + (t - told) + " ticks: " + speed + " after " + last);
            last = speed;
        }
    }

    @Test
    void readyBeforeItGetsThereMeansNoHolding() {
        VoyagePlan early = PLAN.spiralFrom(1500);
        assertEquals((long) Math.ceil(PLAN.holdFrom()), early.spiralStart());
        assertEquals(VoyagePlan.Phase.FLYING, early.phase(PLAN.holdFrom() - 1));
        assertEquals(VoyagePlan.Phase.ARRIVING, early.phase(early.spiralStart() + 1));
    }

    @Test
    void aShortHopSailsSlowerButTakesTheShortestTimeAtLeast() {
        VoyagePlan hop = VoyagePlan.of(Level.OVERWORLD, 0, 0, 60, 0, 0, 0, 3.4, 90 * 20, 128);
        assertTrue(hop.speed() < 3.4 / 20, "a short hop at " + hop.speed());
        VoyagePlan moored = hop.spiralFrom(0);
        assertTrue(moored.arrives() >= 90 * 20, "a short hop moors after " + moored.arrives() + " ticks");
        assertEquals(30, hop.radius(), 1e-9);
        // A longer one is not slowed.
        assertEquals(3.4 / 20, VoyagePlan.of(Level.OVERWORLD, 0, 0, 400, 0, 0, 0, 3.4, 90 * 20, 128).speed(), 1e-12);
        // No shortest time: the speed it was given.
        VoyagePlan quick = VoyagePlan.of(Level.OVERWORLD, 0, 0, 2000, 0, 0, 0, 3.4, 0, 128);
        assertEquals(3.4 / 20, quick.speed(), 1e-12);
    }

    @Test
    void savedAndSentTheSame() {
        VoyagePlan arriving = PLAN.spiralFrom((long) PLAN.holdFrom() + 77);
        assertEquals(arriving, VoyagePlan.load(arriving.save()));
        var buf = Unpooled.buffer();
        VoyagePlan.STREAM_CODEC.encode(buf, arriving);
        assertEquals(arriving, VoyagePlan.STREAM_CODEC.decode(buf));
    }

    @Test
    void theWindBlowsFromTheBow() {
        // Sailing east (+x): the wind blows west, a yaw of 90.
        VoyagePlan east = VoyagePlan.of(Level.OVERWORLD, 0, 0, 5000, 0, 0, 0, 3.4, 0, 128);
        assertEquals(90, Voyages.windYaw(east, 1000), 2);
        // Sailing south (+z): the wind blows north, a yaw of 180.
        VoyagePlan south = VoyagePlan.of(Level.OVERWORLD, 0, 0, 0, 5000, 0, 0, 3.4, 0, 128);
        assertEquals(180, Math.abs(Voyages.windYaw(south, 1000)), 2);
    }
}
