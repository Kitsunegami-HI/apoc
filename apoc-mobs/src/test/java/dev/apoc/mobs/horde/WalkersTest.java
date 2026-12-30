package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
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
        for (int width = 0; width <= 3; width++) {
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
                assertEquals(a.look, b.look);
                assertTrue(Math.abs(a.offset) <= width);
                for (int j = 0; j < i; j++) assertTrue(Math.hypot(all[j].x - a.x, all[j].z - a.z) >= 0.6);
            }
        }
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
    void fourAbreastFileOntoABridgeWithoutJumping() {
        Walkers road = street(3, 6);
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
                    assertTrue(Math.hypot(before[j].x - now.x, before[j].z - now.z) >= 0.6, "overlap at " + tick + " for " + i);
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
}
