package dev.apoc.fx.client.dissolve;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * A block model's face cut into small cells, the see-through texels dropped. A ghost block draws only the cells still
 * there, with the block's own texture, so nothing needs a shader of its own. Cut once per face and detail, kept only
 * while something dissolves.
 */
final class DissolveMesh {
    /** Floats per cell: four corners (x y z u v), the middle (x y z), the normal (x y z). */
    static final int STRIDE = 4 * 5 + 3 + 3;

    /** How fine to cut. A whole block comes to 6144, 1536, 384 or 96 cells. */
    enum Detail {
        /** Four cells a texel: a few blocks. */
        FINE(0.5f),
        /** One cell a texel. */
        TEXEL(1),
        /** One cell per four texels: many blocks at once. */
        COARSE(2),
        /** One cell per sixteen texels: hundreds of blocks at once. */
        CHUNKY(4);

        /** Texels along a cell's edge. */
        final float texels;

        Detail(float texels) {
            this.texels = texels;
        }

        /** Up to this many ghosts at once are cut at each detail; more than the last go {@link #CHUNKY}. */
        static final int FINE_BLOCKS = 16, TEXEL_BLOCKS = 64, COARSE_BLOCKS = 160;

        /**
         * The detail for {@code blocks} ghosts dissolving at once on this client (not how many one call sent: a wave
         * that sends many small groups would otherwise cut each at full detail).
         */
        static Detail forBlocks(int blocks) {
            return blocks <= FINE_BLOCKS ? FINE : blocks <= TEXEL_BLOCKS ? TEXEL : blocks <= COARSE_BLOCKS ? COARSE : CHUNKY;
        }

        Detail coarser() {
            return this == CHUNKY ? CHUNKY : values()[ordinal() + 1];
        }
    }

    private static final Map<BakedQuad, float[][]> CACHE = new IdentityHashMap<>();

    private DissolveMesh() {}

    /** Fine cells take memory: drop them once nothing is dissolving, and with every resource reload. */
    static void clear() {
        CACHE.clear();
    }

    /** Drops every cut face not in {@code used}: when a group ends, what only it used goes. */
    static void retain(Set<BakedQuad> used) {
        CACHE.keySet().retainAll(used);
    }

    /** {@code quad} cut at {@code detail}: {@link #STRIDE} floats a cell, in the block's model space. */
    static float[] cells(BakedQuad quad, Detail detail) {
        float[][] byDetail = CACHE.computeIfAbsent(quad, q -> new float[Detail.values().length][]);
        float[] cells = byDetail[detail.ordinal()];
        if (cells == null) {
            cells = cut(quad, detail.texels);
            byDetail[detail.ordinal()] = cells;
        }
        return cells;
    }

    /** Block vertex data: 8 ints a corner, position at 0–2 and uv at 4–5. */
    private static float vx(int[] v, int corner, int i) {
        return Float.intBitsToFloat(v[corner * 8 + i]);
    }

    private static float[] cut(BakedQuad q, float step) {
        int[] v = q.getVertices();
        if (v.length < 32) return new float[0];
        float px = vx(v, 0, 0), py = vx(v, 0, 1), pz = vx(v, 0, 2);
        float ex = vx(v, 1, 0) - px, ey = vx(v, 1, 1) - py, ez = vx(v, 1, 2) - pz;
        float fx = vx(v, 3, 0) - px, fy = vx(v, 3, 1) - py, fz = vx(v, 3, 2) - pz;
        Vector3f n = new Vector3f(ey * fz - ez * fy, ez * fx - ex * fz, ex * fy - ey * fx);
        if (n.lengthSquared() < 1e-16f) return new float[0];
        n.normalize();
        Vector3f facing = q.getDirection().step();
        if (n.dot(facing) < 0) n.negate();
        float u0 = vx(v, 0, 4), v0 = vx(v, 0, 5);
        float du1 = vx(v, 1, 4) - u0, dv1 = vx(v, 1, 5) - v0, du3 = vx(v, 3, 4) - u0, dv3 = vx(v, 3, 5) - v0;
        TextureAtlasSprite sprite = q.getSprite();
        SpriteContents contents = sprite.contents();
        float perU = contents.width() / Math.max(1e-6f, sprite.getU1() - sprite.getU0());
        float perV = contents.height() / Math.max(1e-6f, sprite.getV1() - sprite.getV0());
        int ns = Mth.clamp(Math.round(Math.max(Math.abs(du1) * perU, Math.abs(dv1) * perV) / step), 1, 64);
        int nt = Mth.clamp(Math.round(Math.max(Math.abs(du3) * perU, Math.abs(dv3) * perV) / step), 1, 64);
        List<float[]> cells = new ArrayList<>(ns * nt);
        for (int i = 0; i < ns; i++) {
            for (int j = 0; j < nt; j++) {
                float s0 = i / (float) ns, s1 = (i + 1f) / ns, t0 = j / (float) nt, t1 = (j + 1f) / nt;
                float sc = (s0 + s1) / 2, tc = (t0 + t1) / 2;
                int tx = Mth.clamp((int) Math.floor((u0 + sc * du1 + tc * du3 - sprite.getU0()) * perU), 0, contents.width() - 1);
                int ty = Mth.clamp((int) Math.floor((v0 + sc * dv1 + tc * dv3 - sprite.getV0()) * perV), 0, contents.height() - 1);
                if (contents.isTransparent(0, tx, ty)) continue;
                float[] c = new float[STRIDE];
                int o = 0;
                float[][] st = {{s0, t0}, {s1, t0}, {s1, t1}, {s0, t1}};
                for (float[] p : st) {
                    c[o++] = px + p[0] * ex + p[1] * fx;
                    c[o++] = py + p[0] * ey + p[1] * fy;
                    c[o++] = pz + p[0] * ez + p[1] * fz;
                    c[o++] = u0 + p[0] * du1 + p[1] * du3;
                    c[o++] = v0 + p[0] * dv1 + p[1] * dv3;
                }
                c[o++] = px + sc * ex + tc * fx;
                c[o++] = py + sc * ey + tc * fy;
                c[o++] = pz + sc * ez + tc * fz;
                c[o++] = n.x;
                c[o++] = n.y;
                c[o] = n.z;
                cells.add(c);
            }
        }
        float[] flat = new float[cells.size() * STRIDE];
        for (int i = 0; i < cells.size(); i++) System.arraycopy(cells.get(i), 0, flat, i * STRIDE, STRIDE);
        return flat;
    }
}
