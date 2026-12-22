package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * The bodies relics are made of, worked out rather than modelled: a {@link Solid} is its faces, about its middle, and
 * {@link #draw} puts them in a colour, each face flat. Those that are round are cut into flats on purpose.
 */
public final class Solids {
    /** White, a pixel: the colour is each corner's. */
    static final ResourceLocation WHITE = ApocAnomaly.id("textures/entity/white.png");
    /** Lit as anything is. */
    public static final RenderType SOLID = RenderType.entityCutoutNoCull(WHITE);
    /** Seen through, and lit as anything is. */
    public static final RenderType GLASS = RenderType.entityTranslucent(WHITE);
    /** Its own light: as bright in the dark. Unlike the game's own it goes into the depth, or bent space behind it would take it along: draw what is inside it first. */
    public static final RenderType GLOW = Kinds.glow();

    /** Only for what a render type is made of, which is not to be had from elsewhere. */
    private static final class Kinds extends RenderStateShard {
        private Kinds() {
            super("", () -> {}, () -> {});
        }

        static RenderType glow() {
            return RenderType.create("apoc_anomaly_glow", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true,
                    RenderType.CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER).setTextureState(new TextureStateShard(WHITE, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL).setOverlayState(OVERLAY).createCompositeState(true));
        }
    }

    /** @param faces each of three or four corners, going round it */
    public record Solid(List<Vector3f[]> faces) {
        /** The same, so many times as large. */
        public Solid scaled(float by) {
            return new Solid(faces.stream().map(f -> {
                Vector3f[] to = new Vector3f[f.length];
                for (int i = 0; i < f.length; i++) to[i] = new Vector3f(f[i]).mul(by);
                return to;
            }).toList());
        }

        /** Its edges as thin bars, {@code thick} across: a cage of it. */
        public Solid edges(float thick) {
            List<Vector3f[]> bars = new ArrayList<>();
            List<Vector3f[]> done = new ArrayList<>();
            for (Vector3f[] f : faces) {
                for (int i = 0; i < f.length; i++) {
                    Vector3f a = f[i], b = f[(i + 1) % f.length];
                    if (done.stream().anyMatch(d -> d[0].distance(b) < 1.0e-3f && d[1].distance(a) < 1.0e-3f)) continue;
                    done.add(new Vector3f[] {a, b});
                    bars.addAll(bar(a, b, thick).faces());
                }
            }
            return new Solid(List.copyOf(bars));
        }

        public Solid and(Solid other) {
            List<Vector3f[]> all = new ArrayList<>(faces);
            all.addAll(other.faces);
            return new Solid(List.copyOf(all));
        }
    }

    private Solids() {}

    private static Vector3f v(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    /** Twenty triangles, its corners at a distance of 1. */
    public static Solid icosahedron() {
        double t = (1 + Math.sqrt(5)) / 2, l = Math.sqrt(1 + t * t), a = 1 / l, b = t / l;
        Vector3f[] c = {v(-a, b, 0), v(a, b, 0), v(-a, -b, 0), v(a, -b, 0), v(0, -a, b), v(0, a, b), v(0, -a, -b), v(0, a, -b), v(b, 0, -a), v(b, 0, a), v(-b, 0, -a), v(-b, 0, a)};
        int[][] f = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        return of(c, f);
    }

    /** Upright, {@code sides} round, from point to point at a height of 1 and -1, {@code wide} at its middle: 4 is an octahedron, more a crystal. */
    public static Solid spindle(int sides, float wide) {
        List<Vector3f[]> faces = new ArrayList<>();
        for (int i = 0; i < sides; i++) {
            Vector3f a = round(i, sides, wide, 0), b = round(i + 1, sides, wide, 0);
            faces.add(new Vector3f[] {v(0, 1, 0), b, a});
            faces.add(new Vector3f[] {v(0, -1, 0), a, b});
        }
        return new Solid(List.copyOf(faces));
    }

    /** Upright, {@code sides} round: {@code foot} wide at -{@code half} high, {@code head} at {@code half}; 0 for a point. */
    public static Solid prism(int sides, float foot, float head, float half) {
        List<Vector3f[]> faces = new ArrayList<>();
        Vector3f[] top = new Vector3f[sides], bottom = new Vector3f[sides];
        for (int i = 0; i < sides; i++) {
            top[i] = round(i, sides, head, half);
            bottom[i] = round(i, sides, foot, -half);
        }
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides;
            // To a point it is triangles: with two corners in one place a face has no way it looks, and is not drawn.
            faces.add(head <= 0 ? new Vector3f[] {bottom[i], top[i], bottom[j]} : foot <= 0 ? new Vector3f[] {bottom[i], top[i], top[j]} : new Vector3f[] {bottom[i], top[i], top[j], bottom[j]});
            if (head > 0) faces.add(new Vector3f[] {v(0, half, 0), top[j], top[i]});
            if (foot > 0) faces.add(new Vector3f[] {v(0, -half, 0), bottom[i], bottom[j]});
        }
        return new Solid(List.copyOf(faces));
    }

    /** A cube, its corners at a distance of 1. */
    public static Solid cube() {
        float h = (float) (1 / Math.sqrt(3));
        return bar(v(0, -h, 0), v(0, h, 0), 2 * h);
    }

    /** Lying, 1 from its middle to its tube's, the tube {@code thick} through: {@code round} pieces round, each of {@code sides} faces. */
    public static Solid ring(int round, int sides, float thick) {
        return tube(round, sides, thick, true, t -> {
            double w = t * Math.TAU;
            return v(Math.cos(w), 0, Math.sin(w));
        });
    }

    /** Upright, {@code turns} turns between a height of -1 and 1, {@code wide} from its axis. */
    public static Solid helix(float turns, float wide, float thick) {
        return tube(Math.max(8, Math.round(turns * 14)), 5, thick, false, t -> {
            double w = t * turns * Math.TAU;
            return v(Math.cos(w) * wide, t * 2 - 1, Math.sin(w) * wide);
        });
    }

    /** A tube along a line, given for 0 to 1. */
    public static Solid tube(int pieces, int sides, float thick, boolean closed, java.util.function.DoubleFunction<Vector3f> line) {
        Vector3f[][] rings = new Vector3f[pieces + 1][];
        for (int i = 0; i <= pieces; i++) {
            double t = i / (double) pieces;
            Vector3f at = line.apply(t), on = new Vector3f(line.apply(t + 1.0e-3)).sub(line.apply(t - 1.0e-3)).normalize();
            Vector3f side = Math.abs(on.y) > 0.95f ? v(1, 0, 0) : v(0, 1, 0);
            Vector3f u = new Vector3f(on).cross(side).normalize(), w = new Vector3f(on).cross(u).normalize();
            rings[i] = new Vector3f[sides];
            for (int s = 0; s < sides; s++) {
                double a = s * Math.TAU / sides;
                rings[i][s] = new Vector3f(at).add(new Vector3f(u).mul((float) Math.cos(a) * thick / 2)).add(new Vector3f(w).mul((float) Math.sin(a) * thick / 2));
            }
        }
        List<Vector3f[]> faces = new ArrayList<>();
        for (int i = 0; i < pieces; i++) {
            for (int s = 0; s < sides; s++) {
                int n = (s + 1) % sides;
                faces.add(new Vector3f[] {rings[i][s], rings[i][n], rings[i + 1][n], rings[i + 1][s]});
            }
        }
        if (!closed) {
            faces.add(rings[0]);
            faces.add(rings[pieces]);
        }
        // Ends of more than four corners are cut up as they are drawn.
        return new Solid(List.copyOf(faces));
    }

    /** A square bar from {@code a} to {@code b}. */
    public static Solid bar(Vector3f a, Vector3f b, float thick) {
        Vector3f on = new Vector3f(b).sub(a).normalize(), side = Math.abs(on.y) > 0.9f ? v(1, 0, 0) : v(0, 1, 0);
        Vector3f u = new Vector3f(on).cross(side).normalize().mul(thick / 2), w = new Vector3f(on).cross(new Vector3f(u)).normalize().mul(thick / 2);
        BiFunction<Vector3f, Integer, Vector3f> corner = (end, i) -> new Vector3f(end).add(new Vector3f(u).mul(i == 0 || i == 3 ? 1 : -1)).add(new Vector3f(w).mul(i < 2 ? 1 : -1));
        List<Vector3f[]> faces = new ArrayList<>();
        Vector3f[] from = new Vector3f[4], to = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            from[i] = corner.apply(a, i);
            to[i] = corner.apply(b, i);
        }
        for (int i = 0; i < 4; i++) faces.add(new Vector3f[] {from[i], from[(i + 1) % 4], to[(i + 1) % 4], to[i]});
        faces.add(from);
        faces.add(to);
        return new Solid(List.copyOf(faces));
    }

    private static Vector3f round(int i, int sides, float wide, float high) {
        double a = i * Math.TAU / sides;
        return v(Math.cos(a) * wide, high, Math.sin(a) * wide);
    }

    private static Solid of(Vector3f[] corners, int[][] faces) {
        List<Vector3f[]> all = new ArrayList<>();
        for (int[] f : faces) {
            Vector3f[] face = new Vector3f[f.length];
            for (int i = 0; i < f.length; i++) face[i] = corners[f[i]];
            all.add(face);
        }
        return new Solid(List.copyOf(all));
    }

    /** Draws {@code solid} in {@code argb} into a buffer of one of the types here. */
    public static void draw(Solid solid, PoseStack pose, VertexConsumer into, int argb, int light) {
        draw(solid, pose, into, argb, 0, light);
    }

    /**
     * The same, each face lighter or darker by up to {@code facets} (0–1) by the way it looks, so that they are told apart
     * where nothing lights them (what glows by itself).
     */
    public static void draw(Solid solid, PoseStack pose, VertexConsumer into, int argb, float facets, int light) {
        draw(solid, pose, into, argb, facets, light, false);
    }

    /**
     * The same for what shines, into a buffer of {@link #GLOW}: as bright whichever way a face looks. {@link #draw} has it
     * darker where the game's light does not fall on it, by which even what glows looks dull from below.
     */
    public static void shine(Solid solid, PoseStack pose, VertexConsumer into, int argb, float facets) {
        draw(solid, pose, into, argb, facets, LightTexture.FULL_BRIGHT, true);
    }

    private static void draw(Solid solid, PoseStack pose, VertexConsumer into, int argb, float facets, int light, boolean shines) {
        PoseStack.Pose last = pose.last();
        // The light comes from above, in the world and in a slot; and a slot's pose is upside down.
        float up = shines ? last.pose().determinant3x3() < 0 ? -1 : 1 : 0;
        for (Vector3f[] f : solid.faces()) {
            Vector3f normal = new Vector3f(f[1]).sub(f[0]).cross(new Vector3f(f[2]).sub(f[0]));
            if (normal.lengthSquared() < 1.0e-12f) continue;
            normal.normalize();
            Vector3f middle = new Vector3f();
            for (Vector3f c : f) middle.add(c);
            if (normal.dot(middle) < 0) normal.negate();
            int color = argb;
            if (facets > 0) {
                Vector3f turned = last.transformNormal(normal, new Vector3f());
                float by = 1 - facets * (0.5f - 0.5f * (0.75f * turned.y + 0.45f * turned.x - 0.3f * turned.z));
                color = FastColor.ARGB32.color(FastColor.ARGB32.alpha(argb), dim(FastColor.ARGB32.red(argb), by), dim(FastColor.ARGB32.green(argb), by), dim(FastColor.ARGB32.blue(argb), by));
            }
            // As quads, each one or two of the fan's triangles.
            for (int i = 1; i + 1 < f.length; i += 2) {
                corner(into, last, f[0], normal, up, color, light);
                corner(into, last, f[i], normal, up, color, light);
                corner(into, last, f[i + 1], normal, up, color, light);
                corner(into, last, f[Math.min(i + 2, f.length - 1)], normal, up, color, light);
            }
        }
    }

    private static int dim(int part, float by) {
        return Mth.clamp((int) (part * by), 0, 255);
    }

    /** @param up not 0: it is lit from there, whatever {@code normal} is */
    private static void corner(VertexConsumer into, PoseStack.Pose pose, Vector3f at, Vector3f normal, float up, int color, int light) {
        VertexConsumer on = into.addVertex(pose, at.x, at.y, at.z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light);
        if (up != 0) on.setNormal(0, up, 0);
        else on.setNormal(pose, normal.x, normal.y, normal.z);
    }
}
