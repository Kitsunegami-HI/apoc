package dev.apoc.map.client;

import org.joml.Matrix4f;

/**
 * The far view's own projection: the world's projection for this frame (field of view, aspect, the view bobbing vanilla
 * folds into it) with the near and far planes moved, so terrain thousands of blocks away fits in the depth range without
 * vanilla's fog or far plane. Pure maths: tested on its own.
 */
final class FarProjection {
    private FarProjection() {}

    /**
     * {@code projection} with its depth mapping replaced by one from {@code near} to {@code far} blocks (OpenGL clip
     * space, -1 to 1). Vanilla's projection is a perspective times a rigid bob (rotation and translation), so its last row
     * is minus the view-space depth; the depth row is rebuilt from it, which keeps x, y and w, and so the picture, as they
     * were.
     */
    static Matrix4f withDepthRange(Matrix4f projection, float near, float far, Matrix4f dest) {
        float a = (far + near) / (near - far), b = 2 * far * near / (near - far);
        dest.set(projection);
        // Row 3 is (m03, m13, m23, m33) in JOML's column-major names; the new row 2 is -a * row 3 + (0, 0, 0, b).
        dest.m02(-a * projection.m03());
        dest.m12(-a * projection.m13());
        dest.m22(-a * projection.m23());
        dest.m32(-a * projection.m33() + b);
        return dest.determineProperties();
    }
}
