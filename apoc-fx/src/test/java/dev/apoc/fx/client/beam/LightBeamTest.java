package dev.apoc.fx.client.beam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.fx.client.FxPasses;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

class LightBeamTest {
    private static LightBeam beam(Vec3 to, float radius, float strength) {
        return new LightBeam(Vec3.ZERO, to, 0.3f, radius, 0xFFFFFF, strength);
    }

    @Test
    void itFadesWithDistanceAndDaylight() {
        LightBeam b = beam(new Vec3(0, 0, 20), 2, 1);
        assertEquals(1, b.seen(10, 0), 1e-6);
        assertEquals(1, b.seen(LightBeam.NEAR, 0), 1e-6);
        assertEquals(0.5f, b.seen((LightBeam.NEAR + LightBeam.FAR) / 2, 0), 1e-6);
        assertEquals(0, b.seen(LightBeam.FAR, 0), 1e-6);
        assertEquals(0, b.seen(1000, 0), 1e-6);
        assertEquals(0.25f, b.seen(10, 1), 1e-6, "a quarter of it at noon");
        assertEquals(1, beam(new Vec3(0, 0, 20), 2, 7).seen(10, 0), 1e-6, "no brighter than full");
    }

    @Test
    void whatCannotBeDrawnIsNot() {
        assertTrue(beam(new Vec3(0, 0, 20), 2, 1).sound());
        assertFalse(beam(Vec3.ZERO, 2, 1).sound(), "nowhere to go");
        assertFalse(beam(new Vec3(0, Double.NaN, 20), 2, 1).sound());
        assertFalse(beam(new Vec3(0, 0, Double.POSITIVE_INFINITY), 2, 1).sound());
        assertFalse(beam(new Vec3(0, 0, 20), Float.NaN, 1).sound());
        assertFalse(beam(new Vec3(0, 0, 20), 0, 1).sound(), "no width");
        assertFalse(beam(new Vec3(0, 0, 20), 2, 0).sound(), "no light");
        assertFalse(beam(new Vec3(0, 0, 20), 2, Float.NaN).sound());
    }

    /** The camera's turn: the view of a frame, without the bob. */
    private static final Matrix4f VIEW = new Matrix4f().rotationX((float) Math.toRadians(12)).rotateY((float) Math.toRadians(130));

    /**
     * As vanilla has a frame while the player walks ({@code GameRenderer.bobView}): {@code bob} up to 0.1, {@code walked}
     * how far into a step; the bob is in the projection, the camera's turn in the view.
     */
    private static Matrix4f walking(float bob, float walked) {
        double step = walked * Math.PI;
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9, 0.05f, 512)
                .translate((float) (Math.sin(step) * bob * 0.5), (float) -Math.abs(Math.cos(step) * bob), 0)
                .rotateZ((float) Math.toRadians(Math.sin(step) * bob * 3))
                .rotateX((float) Math.toRadians(Math.abs(Math.cos(step - 0.2) * bob) * 5));
        return projection.mul(VIEW);
    }

    private static Vector3f unproject(Matrix4f inverse, float x, float y, float depth) {
        Vector4f p = inverse.transform(new Vector4f(x, y, depth * 2 - 1, 1));
        return new Vector3f(p.x, p.y, p.z).div(p.w);
    }

    /** How far {@code point} is from the line of sight through its own pixel, as light_beam.fsh finds it from {@code eye}. */
    private static float missed(Matrix4f viewProj, Vector3f eye, Vector3f point) {
        Vector4f clip = viewProj.transform(new Vector4f(point, 1));
        assertTrue(clip.w > 0, "in front");
        Vector3f near = unproject(viewProj.invert(new Matrix4f()), clip.x / clip.w, clip.y / clip.w, 0.5f);
        Vector3f way = near.sub(eye).normalize(), to = new Vector3f(point).sub(eye);
        return to.sub(new Vector3f(way).mul(new Vector3f(point).sub(eye).dot(way))).length();
    }

    /** While the player walks, the eye is off the camera; seen from it, a beam's every point is where the picture has it. */
    @Test
    void theLineOfSightStartsAtTheEye() {
        assertTrue(FxPasses.eye(walking(0, 0).invert(new Matrix4f())).length() < 1e-4f, "standing, the eye is the camera");
        Matrix4f turn = VIEW.invert(new Matrix4f());
        Vector3f ahead = turn.transformDirection(new Vector3f(0, 0, -1)), right = turn.transformDirection(new Vector3f(1, 0, 0));
        Vector3f up = turn.transformDirection(new Vector3f(0, 1, 0));
        for (int i = 0; i < 8; i++) {
            Matrix4f viewProj = walking(0.1f, i / 8f);
            Vector3f eye = FxPasses.eye(viewProj.invert(new Matrix4f()));
            assertTrue(eye.length() > 0.04f && eye.length() < 0.12f, "a walking eye is " + eye.length() + " off the camera");
            Vector4f at = viewProj.transform(new Vector4f(eye, 1));
            assertEquals(0, Math.max(Math.max(Math.abs(at.x), Math.abs(at.y)), Math.abs(at.w)) / Math.abs(at.z), 1e-4, "only the eye goes to x = y = w = 0");
            for (float far : new float[] {2.5f, 9, 24}) {
                for (float aside : new float[] {-0.5f, 0, 0.4f}) {
                    Vector3f point = new Vector3f(ahead).mul(far).add(new Vector3f(right).mul(aside * far)).add(new Vector3f(up).mul(-0.2f * aside * far));
                    assertEquals(0, missed(viewProj, eye, point), 0.01, "seen from the eye");
                    assertTrue(missed(viewProj, new Vector3f(), point) > 0.5f, "seen from the camera, as before, it is a long way off");
                }
            }
        }
    }
}
