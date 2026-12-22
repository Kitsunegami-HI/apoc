package dev.apoc.raid.client.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.renderer.LightTexture;

/**
 * The outside of a {@link CoreShape}: faces of one colour next to each other are one. In voxels, from the shape's corner.
 */
final class CoreMesh {
    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** Four corners a face, x, y and z each. */
    private final float[] corners;
    private final byte[] colours, dirs;

    private CoreMesh(float[] corners, byte[] colours, byte[] dirs) {
        this.corners = corners;
        this.colours = colours;
        this.dirs = dirs;
    }

    int faces() {
        return colours.length;
    }

    /** @param scale how many voxels one cell of the shape is across */
    static CoreMesh of(CoreShape s, float scale) {
        FloatArrayList corners = new FloatArrayList();
        ByteArrayList colours = new ByteArrayList(), dirs = new ByteArrayList();
        int[] dim = {s.n, s.h, s.n};
        for (int d = 0; d < 6; d++) {
            int[] dir = DIRS[d], p = new int[3];
            int axis = d / 2, u = (axis + 1) % 3, v = (axis + 2) % 3, sign = dir[axis];
            byte[] mask = new byte[dim[u] * dim[v]];
            for (int k = 0; k < dim[axis]; k++) {
                for (int a = 0; a < dim[u]; a++) for (int b = 0; b < dim[v]; b++) {
                    p[axis] = k;
                    p[u] = a;
                    p[v] = b;
                    byte here = s.get(p[0], p[1], p[2]);
                    mask[a * dim[v] + b] = s.get(p[0] + dir[0], p[1] + dir[1], p[2] + dir[2]) == CoreShape.EMPTY ? here : CoreShape.EMPTY;
                }
                for (int a = 0; a < dim[u]; a++) for (int b = 0; b < dim[v]; ) {
                    byte c = mask[a * dim[v] + b];
                    if (c == CoreShape.EMPTY) {
                        b++;
                        continue;
                    }
                    int wide = 1, long_ = 1;
                    while (b + wide < dim[v] && mask[a * dim[v] + b + wide] == c) wide++;
                    while (a + long_ < dim[u] && same(mask, (a + long_) * dim[v] + b, wide, c)) long_++;
                    for (int i = 0; i < long_; i++) for (int t = 0; t < wide; t++) mask[(a + i) * dim[v] + b + t] = CoreShape.EMPTY;
                    float[] us = {a, a + long_, a + long_, a}, vs = {b, b, b + wide, b + wide};
                    // u × v is the axis's own way: turned about for the faces that look back.
                    for (int i = 0; i < 4; i++) {
                        int at = sign > 0 ? i : 3 - i;
                        float[] point = new float[3];
                        point[axis] = (k + (sign > 0 ? 1 : 0)) * scale;
                        point[u] = us[at] * scale;
                        point[v] = vs[at] * scale;
                        for (float f : point) corners.add(f);
                    }
                    colours.add(c);
                    dirs.add((byte) d);
                    b += wide;
                }
            }
        }
        return new CoreMesh(corners.toFloatArray(), colours.toByteArray(), dirs.toByteArray());
    }

    private static boolean same(byte[] mask, int from, int count, byte c) {
        for (int t = 0; t < count; t++) if (mask[from + t] != c) return false;
        return true;
    }

    /** What glows is at full light, as bright as {@code glow} (0–1); the rest at {@code light}. */
    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float glow) {
        int g = Math.round(255 * Math.clamp(glow, 0, 1)), glowing = 0xFF000000 | g << 16 | g << 8 | g;
        for (int q = 0; q < colours.length; q++) {
            byte c = colours[q];
            boolean glows = CoreShape.glows(c);
            int[] n = DIRS[dirs[q]];
            for (int i = 0; i < 4; i++) {
                int o = q * 12 + i * 3;
                out.addVertex(pose, corners[o], corners[o + 1], corners[o + 2]).setColor(glows ? glowing : 0xFFFFFFFF).setUv((c + 0.5f) / 16, 0.5f / 16)
                        .setOverlay(overlay).setLight(glows ? LightTexture.FULL_BRIGHT : light).setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }
}
