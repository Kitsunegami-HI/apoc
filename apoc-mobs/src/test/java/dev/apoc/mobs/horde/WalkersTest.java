package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class WalkersTest {
    private static Walkers street(int width, int seed) {
        List<Walkers.Point> points = new ArrayList<>();
        for (int i = 0; i <= 600; i += 2) points.add(new Walkers.Point(100.5 - i, -60, -2.5, width));
        return new Walkers(points, seed);
    }

    @Test
    void bothSidesPlaceTheSamePeopleWithoutOverlap() {
        for (int width = 0; width <= 7; width++) {
            Walkers server = street(width, 374);
            Walkers client = Walkers.decode(server.encode());
            Walkers.Walker[] all = new Walkers.Walker[300];
            Walkers.Walker b = new Walkers.Walker();
            for (int i = 0; i < all.length; i++) {
                Walkers.Walker a = all[i] = new Walkers.Walker();
                assertTrue(server.place(i, 550, 500, true, a));
                assertTrue(client.place(i, 550, 500, true, b));
                assertEquals(a.x, b.x);
                assertEquals(a.y, b.y);
                assertEquals(a.z, b.z);
                assertEquals(a.phase, b.phase);
                assertEquals(a.rate, b.rate);
                assertEquals(a.yaw, b.yaw);
                assertEquals(a.look, b.look);
                assertTrue(Math.abs(a.offset) <= width);
                for (int j = 0; j < i; j++) assertTrue(Math.hypot(all[j].x - a.x, all[j].z - a.z) >= 0.75);
            }
        }
    }

    @Test
    void theFrontIsRaggedAndTheTailThinsOut() {
        Walkers street = street(7, 712);
        Walkers.Walker one = new Walkers.Walker();
        double[] lag = new double[300];
        double left = 0, right = 0;
        int centre = 0, edges = 0;
        var rates = new HashSet<Float>();
        for (int i = 0; i < lag.length; i++) {
            assertTrue(street.place(i, 550, 550, false, one));
            lag[i] = 550 - one.along;
            if (i > 0) assertTrue(lag[i] > lag[i - 1]);
            rates.add(one.rate);
            left = Math.min(left, one.offset);
            right = Math.max(right, one.offset);
            if (Math.abs(one.offset) < 1.5) centre++;
            if (Math.abs(one.offset) > 5.5) edges++;
        }
        assertTrue(left < -5.5 && right > 5.5 && edges < centre);
        assertTrue(lag[3] > 3 && lag[3] < 6);
        double front = lag[63] - lag[3];
        assertTrue(front > 6 && front < 10, "room for sixty across twelve blocks");
        assertTrue(lag[296] - lag[236] > front * 1.4);
        assertTrue(lag[299] - lag[296] > 6 && lag[299] - lag[296] < 13);
        assertTrue(rates.size() >= 3);
        assertTrue(street.place(0, 100, 100, false, one));
        double x = one.offset;
        float yaw = one.yaw;
        assertTrue(street.place(0, 104, 104, false, one));
        assertTrue(Math.abs(x - one.offset) > 0.1 && Math.abs(one.offset) <= 0.4 && yaw != one.yaw);
    }

    @Test
    void theGroundUnderEachFootSurvivesTheTrip() {
        long ground = Walkers.Point.step(Walkers.Point.flat(7), -4, -0.5);
        ground = Walkers.Point.step(ground, 5, 1);
        List<Walkers.Point> points = new ArrayList<>();
        for (int z = 0; z <= 100; z += 2) points.add(new Walkers.Point(0.5, 10, z + 0.5, ground));
        int[] sent = new Walkers(points, 374).encode();
        assertTrue(sent.length * 4 < 300, "repeated kerb sent more than once");
        Walkers street = Walkers.decode(sent);
        Walkers.Walker one = new Walkers.Walker();
        int up = 0, down = 0;
        for (int i = 0; i < 300; i++) {
            assertTrue(street.place(i, 90, 90, false, one));
            int column = (int) Math.floor(one.x);
            double y = column <= -5 ? 11 : column >= 4 ? 9.5 : 10;
            assertEquals(y, one.y, 0.3);
            if (column <= -5) up++;
            if (column >= 4) down++;
        }
        assertTrue(up > 0 && down > 0);
    }

    @Test
    void theyCloseUpWithoutGoingBackAndSetOutAgain() {
        Walkers way = street(3, 37);
        Walkers.Walker one = new Walkers.Walker();
        assertFalse(way.place(100, 0, 0, false, one));
        for (int i = 0; i < 100; i++) {
            double last = 0;
            for (int tick = 0; tick < 600; tick++) {
                double free = 100 + tick * Walkers.PACE;
                double packed = 100 + (Math.min(100, tick) + Math.max(0, tick - 500)) * Walkers.PACE;
                assertTrue(way.place(i, free, packed, tick >= 100 && tick < 500, one));
                assertTrue(one.along >= last);
                if (tick > 0) assertTrue(one.along <= last + Walkers.PACE + 1e-8);
                if (tick == 499) assertFalse(one.walking);
                last = one.along;
            }
        }
    }

    @Test
    void theNewHeadStopsWhereItWasAlreadyQueuing() {
        Walkers street = street(1, 712);
        Walkers.Walker one = new Walkers.Walker();
        assertTrue(street.place(16, 60, 60, false, one));
        double at = one.along;
        double stopped = street.stop(16, at, 60);
        assertTrue(street.place(16, 100, stopped, true, one));
        assertEquals(at, one.along, 1e-6);
        assertFalse(one.walking);
        assertTrue(street.place(16, 102, stopped + 2, false, one));
        assertEquals(at + 2, one.along, 1e-6);
        assertTrue(one.walking);
    }

    @Test
    void aWideCrowdFilesOntoABridgeWithoutJumping() {
        Walkers road = street(7, 6);
        Walkers.Walker[] before = new Walkers.Walker[20];
        for (int i = 0; i < before.length; i++) {
            before[i] = new Walkers.Walker();
            assertTrue(road.place(i, 40, 40, false, before[i]));
        }
        List<Walkers.Point> bridge = new ArrayList<>();
        for (int x = 60; x >= 0; x -= 2) bridge.add(new Walkers.Point(x + 0.5, -60, -2.5, 0));
        Walkers joined = Walkers.decode(road.join(0, before[0].along, bridge).encode());
        for (int tick = 0; tick <= 400; tick++) {
            double clock = 40 + tick * Walkers.PACE;
            for (int i = 0; i < before.length; i++) {
                Walkers.Walker old = before[i], now = new Walkers.Walker();
                assertTrue(joined.place(i, clock, clock, false, now));
                assertTrue(Math.hypot(old.x - now.x, old.z - now.z) <= 1, "jump at " + tick + " for " + i);
                assertTrue(now.along >= old.along - 0.00001, "went backwards");
                for (int j = 0; j < i; j++) {
                    assertTrue(Math.hypot(before[j].x - now.x, before[j].z - now.z) >= 0.75, "overlap at " + tick + " for " + i);
                }
                before[i] = now;
            }
        }
        for (Walkers.Walker one : before) {
            assertTrue(one.along > 42);
            assertEquals(0, one.offset, 1e-6);
        }
    }

    @Test
    void theySpreadAgainBeyondTheBottleneck() {
        List<Walkers.Point> points = new ArrayList<>();
        for (int x = 0; x <= 180; x += 2) points.add(new Walkers.Point(x, 0, 0, x >= 60 && x <= 64 ? 0 : 7));
        Walkers road = new Walkers(points, 712);
        Walkers.Walker[] all = new Walkers.Walker[60];
        boolean crossed = false;
        for (int t = 0; t <= 1400; t++) {
            double clock = 40 + t * Walkers.PACE;
            for (int i = 0; i < all.length; i++) {
                Walkers.Walker one = new Walkers.Walker();
                if (!road.place(i, clock, clock, false, one)) continue;
                if (one.along >= 60 && one.along <= 64) {
                    crossed = true;
                    assertEquals(0, one.offset, 1e-6);
                }
                if (all[i] != null) {
                    assertTrue(one.along >= all[i].along - 1e-6);
                    assertTrue(Math.hypot(one.x - all[i].x, one.z - all[i].z) <= 1);
                }
                for (int j = 0; j < i; j++) assertTrue(Math.hypot(one.x - all[j].x, one.z - all[j].z) >= 0.75);
                all[i] = one;
            }
        }
        assertTrue(crossed && all[59].along > 64);
        assertTrue(Arrays.stream(all).anyMatch(one -> Math.abs(one.offset) > 5.5));
    }

    @Test
    void thoseAlreadyGoneDoNotQueueOnTheNewBridge() {
        Walkers road = street(7, 6);
        Walkers.Walker one = new Walkers.Walker();
        assertTrue(road.place(30, 55, 55, false, one));
        var bridge = List.of(new Walkers.Point(one.centerX, one.y, one.centerZ, 0),
                new Walkers.Point(one.centerX - 2, one.y, one.centerZ, 0));
        Walkers joined = Walkers.decode(road.join(0, one.along, bridge, 30).encode());
        Walkers.Walker now = new Walkers.Walker();
        for (int i = 30; i < 60; i++) {
            assertTrue(road.place(i, 55, 55, false, one));
            assertTrue(joined.place(i, 55, 55, false, now));
            assertTrue(Math.hypot(now.x - one.x, now.z - one.z) < 1);
        }
    }

    @Test
    void changingCourseKeepsThePartStillInUse() {
        Walkers old = street(2, 12);
        Walkers joined = old.join(18, 30, List.of(old.point(15), new Walkers.Point(70.5, -59, -4.5, 1)));
        Walkers sent = Walkers.decode(joined.encode());
        assertEquals(18, sent.start());
        assertEquals(joined.end(), sent.end());
        Walkers.Walker a = new Walkers.Walker(), b = new Walkers.Walker();
        for (int i = 0; i < 15; i++) {
            assertTrue(old.place(i, 30, 30, false, a));
            assertTrue(sent.place(i, 30, 30, false, b));
            assertEquals(a.x, b.x);
            assertEquals(a.z, b.z);
        }
    }

    @Test
    void theWayOnward() {
        List<Walkers.Point> path = new java.util.ArrayList<>();
        for (int x = 80; x >= 0; x -= 2) path.add(new Walkers.Point(x, 0, 0, 3));
        Walkers way = new Walkers(path, 6);
        assertEquals(48, way.onward(new net.minecraft.world.phys.Vec3(60.4, 1, 5), 12).x, 0.01);
        assertEquals(0, way.onward(new net.minecraft.world.phys.Vec3(3, 0, -2), 12).x, 0.01);
    }
}
