package dev.apoc.companion.client.squad;

import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Where a point of the world falls on the screen this frame, from the camera and the matrices the level was drawn with
 * (kept as the level finishes drawing), so marks can be drawn over everything, walls too.
 */
final class Projection {
    /** How far the ring that marks off the screen keep to stays in from the sides, and from the top and bottom (GUI pixels). */
    private static final float RING_SIDE = 26, RING_END = 44;
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static boolean ready;

    /** A point on the screen in GUI pixels, and whether it is in front of the camera and on the screen. */
    record OnScreen(float x, float y, boolean visible) {}

    private Projection() {}

    static void capture(Matrix4f view, Matrix4f projection, Vec3 cameraPos) {
        VIEW.set(view);
        PROJECTION.set(projection);
        camera = cameraPos;
        ready = true;
    }

    static Vec3 camera() {
        return camera;
    }

    /**
     * Where {@code p} falls on a screen of {@code width} × {@code height} GUI pixels. Off the screen or behind the camera:
     * the point in its direction on a ring inset from the screen's edges, which keeps clear of the corners (where the HUD
     * is) and of the hotbar; not visible.
     */
    static @Nullable OnScreen project(Vec3 p, int width, int height) {
        if (!ready) return null;
        Vector4f v = new Vector4f((float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z), 1);
        VIEW.transform(v);
        float vx = v.x, vy = v.y;
        PROJECTION.transform(v);
        float dx, dy;
        if (v.w > 0.05f) {
            float x = (v.x / v.w * 0.5f + 0.5f) * width, y = (0.5f - v.y / v.w * 0.5f) * height;
            if (x >= 0 && x <= width && y >= 0 && y <= height) return new OnScreen(x, y, true);
            dx = x - width / 2f;
            dy = y - height / 2f;
        } else {
            // Behind: the way it lies across the camera's own axes; straight behind, at the bottom.
            dx = vx;
            dy = -vy;
            if (Math.abs(dx) < 1e-4f && Math.abs(dy) < 1e-4f) dy = 1;
        }
        float rx = Math.max(8, width / 2f - RING_SIDE), ry = Math.max(8, height / 2f - RING_END);
        float scale = (float) (1 / Math.sqrt((dx / rx) * (dx / rx) + (dy / ry) * (dy / ry)));
        return new OnScreen(width / 2f + dx * scale, height / 2f + dy * scale, false);
    }
}
