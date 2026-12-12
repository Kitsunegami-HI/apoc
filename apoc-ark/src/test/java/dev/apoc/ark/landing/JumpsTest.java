package dev.apoc.ark.landing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.ark.ArkConfig;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class JumpsTest {
    /** 16 below the bottom of the hull, but never so low that the void hurts first (64 below the bottom of the world). */
    @Test
    void theLineIsBelowTheHullAndAboveTheVoid() {
        assertEquals(16, ArkConfig.defaultJumpDepth());
        assertEquals(184, Jumps.line(200, 16, -64));
        assertEquals(-60, Jumps.line(-44, 16, -64), "a hull near the bottom of the world");
        assertEquals(-80, Jumps.line(-64, 16, -64), "a hull at the bottom of the world");
        assertEquals(-96, Jumps.line(-64, 40, -64), "the line went past 32 below the bottom of the world");
        assertEquals(-96, Jumps.line(0, 128, -64));
        assertEquals(-32, Jumps.line(10, 128, 0), "the nether's bottom");
    }

    /** Inside the border nothing moves; past it, or poking out of it, the player is put just inside, along that axis only. */
    @Test
    void pastTheBorderComesDownJustInside() {
        WorldBorder border = new WorldBorder();
        border.setCenter(100, -50);
        border.setSize(200);
        Vec3 in = new Vec3(150.25, 300, 20.5);
        assertEquals(in, Jumps.inside(border, in, 0.3));
        near(new Vec3(199.7, 300, 20.5), Jumps.inside(border, new Vec3(260, 300, 20.5), 0.3));
        near(new Vec3(0.3, 12, -149.7), Jumps.inside(border, new Vec3(-5, 12, -400), 0.3));
        near(new Vec3(199.7, 300, 20.5), Jumps.inside(border, new Vec3(199.9, 300, 20.5), 0.3));
    }

    private static void near(Vec3 expected, Vec3 actual) {
        assertEquals(0, expected.distanceTo(actual), 1e-9, "at " + actual + ", not " + expected);
    }
}
