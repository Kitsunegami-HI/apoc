package dev.apoc.ark.client.tram;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.ark.tram.TramShape;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

/**
 * The tram as it is for now: a rough block of her, plain colours on plain boxes, for the trial of how she goes. Every face is
 * cut to pieces of a block at most, so that one plain texture does for all and the dissolving has something to cut.
 */
final class TramBody {
    /** Which light falls on a piece: the world's, her lamps', or its own. */
    enum Light {
        OUT, IN, GLOW
    }

    private static final int CREAM = 0xD8C9A0, RED = 0x8E3B33, DARK = 0x4E2A28, FLOOR = 0x8B7355, CEILING = 0xCBBF9F, METAL = 0x767B7E, BENCH = 0x7C4331, UNDER = 0x35363A, LAMP = 0xFFE9B8, TAIL = 0xB8352A;

    /** One face: its corners, which way it looks, its colour. */
    private record Face(float[] at, float nx, float ny, float nz, int colour, float u, float v) {}

    private final List<List<Face>> faces = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());

    private void box(Light light, int colour, double x0, double y0, double z0, double x1, double y1, double z1) {
        for (Direction side : Direction.values()) face(light, colour, side, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1);
    }

    private void face(Light light, int colour, Direction side, float x0, float y0, float z0, float x1, float y1, float z1) {
        boolean far = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float[] from = {x0, y0, z0}, to = {x1, y1, z1};
        int across = side.getAxis().ordinal(), a = (across + 1) % 3, b = (across + 2) % 3;
        for (float s = from[a]; s < to[a] - 1e-4f; s += 1) for (float t = from[b]; t < to[b] - 1e-4f; t += 1) {
            float s1 = Math.min(to[a], s + 1), t1 = Math.min(to[b], t + 1);
            float[] at = new float[12];
            float[][] corners = {{s, t}, {s1, t}, {s1, t1}, {s, t1}};
            for (int i = 0; i < 4; i++) {
                float[] corner = corners[far ? i : 3 - i];
                at[i * 3 + across] = far ? to[across] : from[across];
                at[i * 3 + a] = corner[0];
                at[i * 3 + b] = corner[1];
            }
            faces.get(light.ordinal()).add(new Face(at, side.getStepX(), side.getStepY(), side.getStepZ(), colour, s1 - s, t1 - t));
        }
    }

    private void both(Light light, int colour, double x0, double y0, double z0, double x1, double y1, double z1) {
        box(light, colour, x0, y0, z0, x1, y1, z1);
        box(light, colour, -x1, y0, z0, -x0, y1, z1);
    }

    /** What stays where it is. */
    static TramBody body() {
        TramBody b = new TramBody();
        double half = TramShape.HALF, lng = TramShape.LONG, from = TramShape.DOOR_FROM, to = TramShape.DOOR_TO;
        b.box(Light.IN, FLOOR, -half + 0.02, 0.9, -lng + 0.02, half - 0.02, 1, lng - 0.02);
        b.box(Light.OUT, UNDER, -half, 0.5, -lng, half, 0.9, lng);
        for (double[] z : new double[][] {{-lng, -to}, {-from, from}, {to, lng}}) {
            b.both(Light.OUT, RED, 1.42, 0.9, z[0], half, 1.95, z[1]);
            b.both(Light.IN, DARK, 1.35, 1, z[0], 1.42, 1.95, z[1]);
        }
        b.both(Light.OUT, CREAM, 1.42, 2.95, -lng, half, 3.4, lng);
        b.both(Light.IN, CEILING, 1.35, 2.95, -lng + 0.2, 1.42, 3.4, lng - 0.2);
        // Between the windows, and the rail across the middle of them.
        for (double z : new double[] {-lng + 0.08, -to - 0.08, -from + 0.08, -2.6, -1.3, 0, 1.3, 2.6, from - 0.08, to + 0.08, lng - 0.08}) {
            b.both(Light.OUT, CREAM, 1.42, 1.95, z - 0.08, half, 2.95, z + 0.08);
            b.both(Light.IN, DARK, 1.35, 1.95, z - 0.08, 1.42, 2.95, z + 0.08);
        }
        b.both(Light.IN, DARK, 1.4, 2.42, -from, 1.46, 2.48, from);
        for (int end = -1; end <= 1; end += 2) {
            double in = end * (lng - 0.2), out = end * lng, z0 = Math.min(in, out), z1 = Math.max(in, out);
            b.box(Light.OUT, RED, -half, 0.9, z0, half, 1.95, z1);
            b.box(Light.OUT, CREAM, -half, 2.95, z0, half, 3.4, z1);
            for (double x : new double[] {-1.42, -0.5, 0.5, 1.42}) b.box(Light.OUT, CREAM, x - 0.08, 1.95, z0, x + 0.08, 2.95, z1);
            b.box(Light.OUT, METAL, -0.9, 0.42, end > 0 ? lng : -lng - 0.18, 0.9, 0.62, end > 0 ? lng + 0.18 : -lng);
            // The driver's stand, one at either end.
            b.box(Light.IN, METAL, 0.35, 1, end * 5.75 - 0.16, 0.8, 1.95, end * 5.75 + 0.16);
            b.box(Light.IN, 0xB08D4F, 0.52, 1.95, end * 5.75 - 0.05, 0.62, 2.1, end * 5.75 + 0.05);
        }
        b.box(Light.OUT, CREAM, -half, 3.4, -lng, half, 3.55, lng);
        b.box(Light.OUT, CREAM, -1.1, 3.55, -lng + 0.3, 1.1, 3.7, lng - 0.3);
        b.box(Light.IN, CEILING, -1.35, 3.36, -lng + 0.2, 1.35, 3.4, lng - 0.2);
        b.both(Light.IN, BENCH, 0.78, 1.32, -3.5, 1.35, 1.44, 3.5);
        b.both(Light.IN, DARK, 0.86, 1, -3.45, 0.92, 1.32, 3.45);
        b.both(Light.IN, BENCH, 1.27, 1.44, -3.5, 1.35, 1.92, 3.5);
        for (double z : new double[] {-3.6, 3.6}) b.both(Light.IN, METAL, 0.74, 1, z - 0.03, 0.8, 3.36, z + 0.03);
        for (double z : new double[] {-3.9, 3.9}) b.box(Light.OUT, UNDER, -0.95, 0.34, z - 1.1, 0.95, 0.9, z + 1.1);
        // What it takes its current from.
        b.box(Light.OUT, METAL, -0.5, 3.7, -0.7, 0.5, 3.8, 0.7);
        b.both(Light.OUT, METAL, 0.3, 3.8, -0.04, 0.36, 4.62, 0.04);
        b.box(Light.OUT, METAL, -0.85, 4.62, -0.06, 0.85, 4.68, 0.06);
        return b;
    }

    /** What shines once she is lit: the lamps under the ceiling, those before and behind, the board. */
    static TramBody lamps() {
        TramBody b = new TramBody();
        double lng = TramShape.LONG;
        for (double z : new double[] {-3.9, 0, 3.9}) b.box(Light.GLOW, LAMP, -0.16, 3.28, z - 0.16, 0.16, 3.37, z + 0.16);
        b.both(Light.GLOW, LAMP, 0.85, 1.2, lng, 1.1, 1.45, lng + 0.05);
        b.both(Light.GLOW, TAIL, 0.9, 1.25, -lng - 0.04, 1.06, 1.41, -lng);
        b.box(Light.GLOW, 0xF3E7C4, -0.62, 3.02, lng, 0.62, 3.32, lng + 0.03);
        return b;
    }

    /** One leaf of a door, from where it is shut, on the left and ahead: {@code away} is where it slides to. */
    static TramBody leaf() {
        TramBody b = new TramBody();
        double from = TramShape.DOOR_FROM, to = TramShape.DOOR_TO;
        b.box(Light.OUT, CREAM, 1.38, 1, from, 1.45, 1.95, to);
        b.box(Light.OUT, CREAM, 1.38, 2.9, from, 1.45, 3.05, to);
        for (double z : new double[] {from + 0.07, (from + to) / 2, to - 0.07}) b.box(Light.OUT, CREAM, 1.38, 1.95, z - 0.07, 1.45, 2.9, z + 0.07);
        return b;
    }

    void draw(PoseStack stack, VertexConsumer to, int out, int in, int glow) {
        PoseStack.Pose pose = stack.last();
        int[] lights = {out, in, glow};
        for (int i = 0; i < 3; i++) for (Face f : faces.get(i)) for (int k = 0; k < 4; k++) {
            to.addVertex(pose, f.at[k * 3], f.at[k * 3 + 1], f.at[k * 3 + 2]).setColor(0xFF000000 | f.colour)
                    .setUv(k == 1 || k == 2 ? f.u : 0, k > 1 ? f.v : 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lights[i]).setNormal(pose, f.nx, f.ny, f.nz);
        }
    }
}
