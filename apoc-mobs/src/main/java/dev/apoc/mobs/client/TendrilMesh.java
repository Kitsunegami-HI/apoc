package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.entity.TendrilPose;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

final class TendrilMesh {
    private static final int SIDES = 7, STEPS = 14;
    private final Vector3f[] rings = new Vector3f[2 * SIDES];
    private final Vector3f[] normals = new Vector3f[2 * SIDES];

    TendrilMesh() {
        for (int i = 0; i < rings.length; i++) {
            rings[i] = new Vector3f();
            normals[i] = new Vector3f();
        }
    }

    /** Sweep a tapering tube along a cubic. Carry the radial axis along the curve to avoid twists at vertical tangents. */
    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, TendrilPose.Curve curve) {
        Vector3f base = curve.base(), a = curve.a(), b = curve.b(), tip = curve.tip();
        Vector3f axis = new Vector3f(0, 0, 1), across = new Vector3f(), tangent = new Vector3f(), point = new Vector3f();
        Vector3f da = new Vector3f(a).sub(base), db = new Vector3f(b).sub(a), dc = new Vector3f(tip).sub(b);
        for (int i = 0; i <= STEPS; i++) {
            float t = (float) i / STEPS, u = 1 - t;
            curve.point(t, point);
            tangent.set(da).mul(u * u).fma(2 * u * t, db).fma(t * t, dc).normalize();
            tangent.cross(axis, across).normalize();
            across.cross(tangent, axis);
            float radius = curve.radius(t);
            int row = (i & 1) * SIDES;
            for (int j = 0; j < SIDES; j++) {
                float angle = j * Mth.TWO_PI / SIDES;
                Vector3f n = normals[row + j].set(axis).mul(Mth.cos(angle)).fma(Mth.sin(angle), across);
                rings[row + j].set(point).fma(radius, n);
            }
            if (i == 0) continue;
            int last = SIDES - row;
            for (int j = 0; j < SIDES; j++) {
                int next = (j + 1) % SIDES;
                if (i == 1) {
                    // Close the cut end, also visible while the severed piece turns in the air.
                    for (int k = 0; k < 4; k++) {
                        Vector3f p = k < 2 ? base : rings[last + (k == 2 ? next : j)];
                        out.addVertex(pose, p.x, p.y, p.z).setColor(200, 130, 215, 255).setUv(0.17F, 0.05F)
                                .setOverlay(overlay).setLight(light).setNormal(pose, -tangent.x, -tangent.y, -tangent.z);
                    }
                }
                vertex(pose, out, light, overlay, last + j, j, i - 1);
                vertex(pose, out, light, overlay, last + next, j + 1, i - 1);
                vertex(pose, out, light, overlay, row + next, j + 1, i);
                vertex(pose, out, light, overlay, row + j, j, i);
            }
        }
    }

    private void vertex(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int index, int u, int v) {
        Vector3f p = rings[index], n = normals[index];
        out.addVertex(pose, p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv((float) u / SIDES, (float) v / STEPS)
                .setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
    }
}
