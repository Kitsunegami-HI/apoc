package dev.apoc.mobs.horde;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

class LeaverTest {
    private static final ResourceLocation KIND = ResourceLocation.fromNamespaceAndPath("apoc_mobs", "shambler");

    private static final Leaver.Ground PLAIN = (x, z) -> 64;

    private static Leaver from(int id, double angle, double far) {
        double x = Math.cos(angle) * far, z = Math.sin(angle) * far;
        return new Leaver(id, KIND, null, x, 64, z, (float) (Mth.atan2(-z, -x) * Mth.RAD_TO_DEG) - 90, 0, 0, 0);
    }

    /** It neither jumps nor spins: it turns and walks off, and only far away does it go under, bit by bit. */
    @Test
    void itTurnsAndWalksOff() {
        for (int id = 0; id < 200; id++) {
            double start = 8 + id % 60 * 4;
            Leaver one = from(id, id, start);
            float sunk = 0;
            int ticks = 0;
            while (!one.gone()) {
                one.go(null, PLAIN, 0.05F);
                assertTrue(Math.hypot(one.x - one.xOld, one.z - one.zOld) < 0.2, id + " jumps");
                assertTrue(Math.abs(Mth.wrapDegrees(one.yaw - one.yawOld)) < 10, id + " spins");
                assertTrue(one.sunk() - sunk < 0.02, id + " drops out of sight");
                sunk = one.sunk();
                if (sunk > 0) assertTrue(Math.hypot(one.x, one.z) > Math.max(125, start + 5), id + " goes under " + Math.hypot(one.x, one.z) + " off");
                assertTrue(++ticks < 2400, id + " never gets there");
            }
        }
    }

    /** In steps of a tick or of four, it comes to about the same place. */
    @Test
    void theSameOnBothSides() {
        for (int id = -30; id < 30; id++) {
            Leaver client = from(id, id, 30), server = from(id, id, 30);
            for (int t = 0; t < 600; t++) {
                client.go(null, PLAIN, 0.05F);
                if (t % 4 == 3) server.go(null, PLAIN, 0.2F);
            }
            assertEquals(client.x, server.x, 1, "x of " + id);
            assertEquals(client.z, server.z, 1, "z of " + id);
        }
    }

    /** Out of a yard with one gate it finds the gate. */
    @Test
    void itGoesRoundWalls() {
        Footing open = new Footing(0, 0, (x, z) -> Math.max(Math.abs(x), Math.abs(z)) == 20 && !(x == 20 && Math.abs(z) < 2) ? 74 : 64);
        for (int id = 0; id < 40; id++) {
            Leaver one = from(id, id * 0.16, 12);
            for (int t = 0; t < 1600; t++) {
                one.go(open, PLAIN, 0.05F);
                int x = Mth.floor(one.x), z = Mth.floor(one.z);
                assertTrue(Math.max(Math.abs(x), Math.abs(z)) != 20 || x == 20 && Math.abs(z) < 3, id + " goes through the wall at " + x + " " + z);
            }
            assertTrue(Math.hypot(one.x, one.z) > 60, id + " is still at " + one.x + " " + one.z);
        }
    }

    /** Far off, where nobody looked for the way, it goes round houses all the same, and off a roof it drops. */
    @Test
    void farOffItGoesRoundHouses() {
        Leaver.Ground town = (x, z) -> Math.floorMod(Mth.floor(x), 16) < 8 && Math.floorMod(Mth.floor(z), 16) < 8 ? 70 : 64;
        int through = 0;
        for (int id = 0; id < 400; id++) {
            Leaver one = from(id, id * 0.7, 60);
            one.y = one.yOld = town.at(one.x, one.z);
            boolean in = false;
            for (int t = 0; t < 2400 && !one.gone(); t++) {
                one.go(null, town, 0.05F);
                assertTrue(one.y - one.yOld < 0.4 && one.yOld - one.y < 0.6, id + " jumps");
                in |= town.at(one.x, one.z) > one.y + 3;
            }
            assertTrue(one.gone(), id + " never gets there");
            if (in) through++;
        }
        assertTrue(through < 20, through + " of 400 went through a house");
    }
}
