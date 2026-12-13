package dev.apoc.lib.body;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BodyPartTest {
    /** A player-sized box standing at the origin. */
    private static final AABB BOX = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    private static void near(Vec3 expected, Vec3 actual) {
        assertEquals(0, expected.distanceTo(actual), 1e-9, () -> expected + " vs " + actual);
    }

    private static BodyPart at(float yaw, double x, double y, double z) {
        return BodyPart.at(BOX, 0, 0, yaw, new Vec3(x, y, z));
    }

    /** Facing south (+z, yaw 0) the right hand is to the west (-x). */
    @Test
    void heightAndSide() {
        assertEquals(BodyPart.HEAD, at(0, 0, 1.5, 0));
        assertEquals(BodyPart.CHEST, at(0, 0, 1.1, 0));
        assertEquals(BodyPart.ABDOMEN, at(0, 0, 0.8, 0));
        assertEquals(BodyPart.RIGHT_ARM, at(0, -0.25, 1.1, 0));
        assertEquals(BodyPart.LEFT_ARM, at(0, 0.25, 1.1, 0));
        assertEquals(BodyPart.RIGHT_LEG, at(0, -0.1, 0.3, 0));
        assertEquals(BodyPart.LEFT_LEG, at(0, 0.1, 0.3, 0));
    }

    /** The bands start where they say: 0.75, 0.5625 and 0.375 of the height. */
    @Test
    void bandEdges() {
        assertEquals(BodyPart.HEAD, at(0, 0, 1.8 * 0.75, 0));
        assertEquals(BodyPart.CHEST, at(0, 0, 1.8 * 0.75 - 0.01, 0));
        assertEquals(BodyPart.CHEST, at(0, 0, 1.8 * 0.5625, 0));
        assertEquals(BodyPart.ABDOMEN, at(0, 0, 1.8 * 0.5625 - 0.01, 0));
        assertEquals(BodyPart.ABDOMEN, at(0, 0, 1.8 * 0.375, 0));
        assertEquals(BodyPart.RIGHT_LEG, at(0, 0, 1.8 * 0.375 - 0.01, 0));
    }

    /** Turned to face west (yaw 90), the right hand is to the north (-z). */
    @Test
    void turned() {
        assertEquals(BodyPart.RIGHT_ARM, at(90, 0, 1.1, -0.25));
        assertEquals(BodyPart.LEFT_ARM, at(90, 0, 1.1, 0.25));
        assertEquals(BodyPart.CHEST, at(90, -0.25, 1.1, 0));
    }

    /** A shot strikes where it crosses the box; else in the space around it; else where it passes nearest. */
    @Test
    void strikePoint() {
        Vec3 through = BodyPart.strikePoint(BOX, new Vec3(0, 1.1, -5), new Vec3(0, 0, 10));
        near(new Vec3(0, 1.1, -0.3), through);
        assertEquals(BodyPart.CHEST, BodyPart.at(BOX, 0, 0, 0, through));
        Vec3 grazing = BodyPart.strikePoint(BOX, new Vec3(0.5, 1.1, -5), new Vec3(0, 0, 10));
        assertEquals(-0.6, grazing.z, 1e-9);
        assertEquals(BodyPart.LEFT_ARM, BodyPart.at(BOX, 0, 0, 0, grazing));
        Vec3 wide = BodyPart.strikePoint(BOX, new Vec3(2, 1.1, -5), new Vec3(0, 0, 10));
        near(new Vec3(0.3, 1.1, 0), wide);
        Vec3 short_ = BodyPart.strikePoint(BOX, new Vec3(0, 1.1, -5), new Vec3(0, 0, 2));
        near(new Vec3(0, 1.1, -0.3), short_);
    }
}
