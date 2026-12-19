package dev.apoc.companion.client.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.RAD;
import static dev.apoc.companion.ragdoll.Maths.add;
import static dev.apoc.companion.ragdoll.Maths.cross;
import static dev.apoc.companion.ragdoll.Maths.exp;
import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.mul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;
import static dev.apoc.companion.ragdoll.Maths.unit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.ragdoll.Skeleton;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * With F3+B (hitboxes shown): her ragdoll's capsules (green), each joint's limits as arcs from the joint at its parent's
 * turn (front–back and a hinge's in orange, sideways in blue), and her tail's bones (white) and guides as balls of their
 * radii (yellow).
 */
public final class RagdollDebug {
    private static final int SIDES = 12;

    private RagdollDebug() {}

    public static void draw(CompanionEntity her, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Ragdolls.Debug d = Ragdolls.debug(her);
        if (d == null) return;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Painter paint = new Painter(lines, pose.last(), d, her, partialTick);
        if (d.body() != null) {
            Map<String, Seg> byName = new HashMap<>();
            for (Seg g : d.body()) byName.put(g.name, g);
            for (Seg g : d.body()) {
                capsule(paint, g);
                Skeleton.Segment s = d.setup().skeleton.segment(g.name);
                RagdollConfig.Joint j = d.setup().config.joints().get(g.name);
                if (s != null && s.parent() != null && j != null && byName.containsKey(s.parent())) limits(paint, g, byName.get(s.parent()), s, j);
            }
        }
        if (d.tail() != null) {
            for (int i = 0; i < d.tail().size(); i++) {
                Seg g = d.tail().get(i);
                double[] tip = sum(g.p, mul(rot(g.q, g.h), 2));
                paint.line(g.p, tip, 255, 255, 255);
            }
        }
        if (d.guides() != null && d.setup().config.tail() != null) {
            // Each guide as a ball of its radius: three rings.
            double[] radii = d.setup().config.tail().radii();
            double[][] g = d.guides();
            for (int i = 0; i < g.length && i < radii.length; i++) {
                for (double[][] plane : new double[][][] {{{1, 0, 0}, {0, 1, 0}}, {{0, 1, 0}, {0, 0, 1}}, {{1, 0, 0}, {0, 0, 1}}}) {
                    for (int k = 0; k < SIDES; k++) {
                        double t0 = 2 * Math.PI * k / SIDES, t1 = 2 * Math.PI * (k + 1) / SIDES;
                        paint.line(add(add(g[i], plane[0], Math.cos(t0) * radii[i]), plane[1], Math.sin(t0) * radii[i]),
                                add(add(g[i], plane[0], Math.cos(t1) * radii[i]), plane[1], Math.sin(t1) * radii[i]), 255, 230, 60);
                    }
                }
                if (i > 0) paint.line(g[i - 1], g[i], 255, 230, 60);
            }
        }
    }

    /** Two rings at its ends, four lines between, two arcs over each end. */
    private static void capsule(Painter paint, Seg g) {
        double[] h = rot(g.q, g.h), a = sum(g.p, h), b = sub(g.p, h);
        double[] u = len(h) > 1e-6 ? unit(h) : rot(g.q, new double[] {0, 1, 0});
        double[] v = unit(cross(u, Math.abs(u[1]) < .9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0})), w = cross(u, v);
        for (int i = 0; i < SIDES; i++) {
            double t0 = 2 * Math.PI * i / SIDES, t1 = 2 * Math.PI * (i + 1) / SIDES;
            double[] r0 = add(mul(v, Math.cos(t0) * g.r), w, Math.sin(t0) * g.r), r1 = add(mul(v, Math.cos(t1) * g.r), w, Math.sin(t1) * g.r);
            paint.line(sum(a, r0), sum(a, r1), 90, 230, 120);
            paint.line(sum(b, r0), sum(b, r1), 90, 230, 120);
        }
        for (double[] side : new double[][] {v, w, mul(v, -1), mul(w, -1)}) paint.line(add(a, side, g.r), add(b, side, g.r), 90, 230, 120);
        for (double[] side : new double[][] {v, w}) {
            for (int i = 0; i < SIDES / 2; i++) {
                double t0 = Math.PI * i / (SIDES / 2), t1 = Math.PI * (i + 1) / (SIDES / 2);
                paint.line(add(a, add(mul(side, Math.cos(t0)), u, Math.sin(t0)), g.r), add(a, add(mul(side, Math.cos(t1)), u, Math.sin(t1)), g.r), 90, 230, 120);
                paint.line(add(b, add(mul(side, Math.cos(t0)), u, -Math.sin(t0)), g.r), add(b, add(mul(side, Math.cos(t1)), u, -Math.sin(t1)), g.r), 90, 230, 120);
            }
        }
    }

    /** The joint's ranges, as arcs swept by the body's rest direction turned within them, in the parent's frame. */
    private static void limits(Painter paint, Seg g, Seg parent, Skeleton.Segment s, RagdollConfig.Joint j) {
        double[] joint = sum(g.p, rot(g.q, sub(s.anchor(), s.c())));
        double[] rest = RagdollSetup.along(s);
        double reach = RagdollSetup.reach(s) * .8;
        double side = g.name.startsWith("Right") ? 1 : -1;
        if (j.hinge()) {
            double sign = g.name.endsWith("LowerLeg") ? -1 : 1;
            arc(paint, joint, parent.q, rest, reach, j.axis(), sign * j.range()[0], sign * j.range()[1], 255, 150, 40);
        } else {
            arc(paint, joint, parent.q, rest, reach, 0, j.swing()[0], j.swing()[1], 255, 150, 40);
            double lo = side > 0 ? j.lateral()[0] : -j.lateral()[1], hi = side > 0 ? j.lateral()[1] : -j.lateral()[0];
            arc(paint, joint, parent.q, rest, reach, 2, lo, hi, 80, 160, 255);
        }
    }

    private static void arc(Painter paint, double[] joint, double[] parentQ, double[] rest, double reach, int axis, double from, double to, int r, int g, int b) {
        double[] previous = null;
        int steps = 16;
        for (int i = 0; i <= steps; i++) {
            double angle = (from + (to - from) * i / steps) * RAD;
            double[] turn = {0, 0, 0};
            turn[axis] = angle;
            double[] point = add(joint, rot(parentQ, rot(exp(turn), rest)), reach);
            if (i == 0 || i == steps) paint.line(joint, point, r, g, b);
            if (previous != null) paint.line(previous, point, r, g, b);
            previous = point;
        }
    }

    /** Lines in the solver's frame, drawn from her feet. */
    private record Painter(VertexConsumer lines, PoseStack.Pose pose, Ragdolls.Debug debug, CompanionEntity her, float partialTick) {
        void line(double[] from, double[] to, int r, int g, int b) {
            double[] a = debug.fromFeet(her, partialTick, from), c = debug.fromFeet(her, partialTick, to), n = unit(sub(c, a));
            lines.addVertex(pose, (float) a[0], (float) a[1], (float) a[2]).setColor(r, g, b, 255).setNormal(pose, (float) n[0], (float) n[1], (float) n[2]);
            lines.addVertex(pose, (float) c[0], (float) c[1], (float) c[2]).setColor(r, g, b, 255).setNormal(pose, (float) n[0], (float) n[1], (float) n[2]);
        }
    }
}
