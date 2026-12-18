package dev.apoc.companion.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.RAD;
import static dev.apoc.companion.ragdoll.Maths.ZERO;
import static dev.apoc.companion.ragdoll.Maths.add;
import static dev.apoc.companion.ragdoll.Maths.clamp;
import static dev.apoc.companion.ragdoll.Maths.cross;
import static dev.apoc.companion.ragdoll.Maths.dot;
import static dev.apoc.companion.ragdoll.Maths.exp;
import static dev.apoc.companion.ragdoll.Maths.inv;
import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.log;
import static dev.apoc.companion.ragdoll.Maths.mixV;
import static dev.apoc.companion.ragdoll.Maths.mul;
import static dev.apoc.companion.ragdoll.Maths.norm;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;
import static dev.apoc.companion.ragdoll.Maths.unit;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Her tail on its own (the lead's V10, {@code physics-tail.js}'s {@code TailChain}, ported operation for operation): five
 * guide points, each leading two of its ten bones, under Verlet with a weak spring back to its own curve, kept from
 * bending too sharply, out of the ground and (softly) out of her hips and legs; the bones are then laid along the guides
 * and turned out of the ground by their cubes' corners. It follows the body one way: nothing of it pushes back.
 */
public final class TailChain {
    private static final double[][] BASIS = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    /** The bodies it keeps out of. */
    private static final Set<String> OBSTACLES = Set.of("DownBody", "UpperBody", "RightLeg", "LeftLeg", "LeftLowerLeg", "RightLowerLeg", "LeftFoot", "RightFoot");

    /** A cube of a tail bone: its centre and half edges from the bone's pivot, at rest. */
    record Shape(double[] c, double[][] axes) {}

    /** What the tail hangs from: the body as drawn, and where its root is ({@code null}: on the chest, as in a ragdoll). */
    public record Body(List<Seg> segs, @Nullable double[] rootP, @Nullable double[] rootQ) {
        public static Body of(List<Seg> segs) {
            return new Body(segs, null, null);
        }
    }

    private record Obstacle(double[] p, double[] hWorld, double r) {}

    public final RagdollConfig.Tail cfg;
    final List<Skeleton.TailBone> bones;
    final List<List<Shape>> shapes = new ArrayList<>();
    final double[][] rest = new double[6][];
    final double[] L = new double[5];
    final double[] radius;
    List<Box> boxes;
    /** Its root's turn (the body's at its anchor) and where its root is, as of the last tick. */
    public double[] Q, base;
    private List<Obstacle> obstacles = List.of();
    double[][] x, old;
    double[][] frame;
    public double speed;
    int quiet, post;
    public boolean sleep;
    public int age;
    /** The bones as drawn (pivot and turn), root to tip. */
    public List<Seg> mesh;

    public TailChain(List<Skeleton.TailBone> bones, RagdollConfig.Tail cfg, Body body, List<Box> boxes) {
        for (Skeleton.TailBone g : bones) shapes.add(boxesOf(g));
        this.bones = bones;
        this.cfg = cfg;
        this.boxes = boxes;
        this.radius = cfg.radii();
        rest[0] = ZERO;
        for (int i = 0; i < 10; i += 2) {
            double[] a = bones.get(i).axis(), b = bones.get(i + 1).axis(), seg = sum(a, b);
            L[i / 2] = (len(a) + len(b)) * .988;
            rest[i / 2 + 1] = sum(rest[i / 2], seg);
        }
        attach(body);
        x = new double[6][];
        for (int i = 0; i < 6; i++) x[i] = sum(base, rot(Q, rest[i]));
        old = x.clone();
        frame = new double[10][];
        for (int i = 0; i < 10; i++) frame[i] = Q;
        mesh = fixed();
        if (cfg.enabled()) fit();
    }

    static List<Shape> boxesOf(Skeleton.TailBone g) {
        List<Shape> shapes = new ArrayList<>();
        double[][] v = g.verts();
        for (int i = 0; i < v.length; i += 8) {
            double[] o = v[i];
            double[][] axes = new double[3][];
            int[] js = {1, 2, 4};
            for (int k = 0; k < 3; k++) axes[k] = mul(sub(v[i + js[k]], o), .5);
            shapes.add(new Shape(sum(sum(sum(o, axes[0]), axes[1]), axes[2]), axes));
        }
        return shapes;
    }

    /** Hangs it on {@code body} as it is now. UpBody turns about the waist, which is on the pelvis. */
    public void attach(Body body) {
        Seg chest = body.segs().get(1);
        Q = body.rootQ() != null ? body.rootQ() : chest.q;
        base = body.rootP() != null ? body.rootP() : sum(chest.p, rot(chest.q, sub(bones.get(0).c(), chest.c)));
        List<Obstacle> obstacles = new ArrayList<>();
        for (Seg b : body.segs()) if (OBSTACLES.contains(b.name)) obstacles.add(new Obstacle(b.p, rot(b.q, b.h), b.r));
        this.obstacles = obstacles;
    }

    /** The bones as her model has them at rest, on the root. */
    public List<Seg> fixed() {
        List<Seg> out = new ArrayList<>();
        for (int i = 0; i < 10; i++) out.add(part(i, sum(base, rot(Q, sub(bones.get(i).c(), bones.get(0).c()))), Q));
        return out;
    }

    Seg part(int i, double[] p, double[] q) {
        Skeleton.TailBone g = bones.get(i);
        return new Seg(g.name(), null, mul(g.axis(), .5), (radius[i >> 1] + radius[(i >> 1) + 1]) * .5, null, p, q);
    }

    private static @Nullable double[] nearSphere(double[] p, double r, Obstacle body) {
        double[] arm = body.hWorld();
        double t = clamp(dot(sub(p, body.p()), arm) / dot(arm, arm), -1, 1);
        double[] delta = sub(p, add(body.p(), arm, t));
        double distance = len(delta), over = r + body.r() - distance;
        if (!(over > 0)) return null;
        double[] u = unit(delta);
        return new double[] {u[0], u[1], u[2], over};
    }

    /** How far a ball of radius {@code r} at {@code p}, {@code s} along the tail, is moved out of her body (from halfway) and the ground. */
    private double[] contact(double[] p, double r, double s, boolean soft) {
        double[] original = p;
        if (s > .36) {
            for (Obstacle b : obstacles) {
                double[] c = nearSphere(p, r * .85, b);
                if (c != null) p = add(p, new double[] {c[0], c[1], c[2]}, c[3] * Math.min(1, (s - .36) * 1.4) * (soft ? .24 : .74));
            }
        }
        for (Box box : boxes) {
            double[] c = Doll.contact(p, r, box);
            if (c != null) p = add(p, new double[] {c[0], c[1], c[2]}, c[3]);
        }
        return sub(p, original);
    }

    public void wake() {
        post = 0;
        quiet = 0;
        sleep = false;
        age = 0;
    }

    /** One tick on {@code body} as it is now; {@code asleep}: the body is still, so the tail may come to rest too. */
    public void integrate(Body body, List<Box> boxes, double gravity, boolean asleep) {
        if (sleep) return;
        RagdollConfig.Tail C = cfg;
        double[][] x = this.x, start = x.clone();
        double[] anchor = base;
        attach(body);
        this.boxes = boxes;
        age++;
        speed = 0;
        for (int f = 1; f <= 3; f++) {
            x[0] = mixV(anchor, base, f / 3.0);
            double[] friction = new double[6];
            for (int i = 1; i <= 5; i++) {
                double[] v = sub(x[i], old[i]);
                double d = Math.pow(1 - C.damping(), 1.0 / 3);
                if (asleep) d *= .81;
                old[i] = x[i];
                x[i] = add(x[i], v, d * Math.min(1, 6 / Maths.orOne(len(v))));
                x[i][1] -= 2.56 * gravity * C.gravity() / 9;
                // Springing back to its own curve, in the root's frame, hardest near the root.
                double[] rest = rot(Q, sub(this.rest[i], this.rest[i - 1]));
                double[] outward = rot(Q, new double[] {-1, 0, 0});
                if (i == 1 || i == 2) {
                    double pressure = clamp(-rot(Q, new double[] {0, 0, 1})[1], 0, 1);
                    rest = mixV(rest, mul(outward, L[i - 1]), .32 + .6 * pressure);
                }
                x[i] = mixV(x[i], sum(x[i - 1], rest), C.curl() * (i == 1 ? 2.25 : i == 2 ? 1.4 : .55) / 3);
            }
            for (int pass = 0; pass < C.iterations(); pass++) {
                for (int i = 1; i <= 5; i++) {
                    double[] a = x[i - 1], b = x[i], u = unit(sub(b, a));
                    if (i > 1) {
                        double[] v = unit(sub(a, x[i - 2]));
                        u = bendDir(v, u, C.bend() * RAD);
                    }
                    double[] diff = sub(add(a, u, L[i - 1]), b);
                    double w = i == 1 ? 0 : .46;
                    x[i - 1] = add(a, diff, -w);
                    x[i] = add(b, diff, 1 - w);
                }
                for (int i = 1; i <= 5; i++) {
                    for (double t : new double[] {.5, 1}) {
                        double[] p = mixV(x[i - 1], x[i], t);
                        double r = radius[i] * t + radius[i - 1] * (1 - t);
                        double[] corr = contact(p, r, i - 1 + t, false);
                        double l = len(corr);
                        if (l < 1e-7) continue;
                        if (i > 1) x[i - 1] = add(x[i - 1], corr, 1 - t);
                        x[i] = add(x[i], corr, i == 1 ? 1 : t);
                        friction[i] += l;
                    }
                }
            }
            for (int i = 1; i <= 5; i++) {
                double[] v = sub(x[i], old[i]);
                double w = Math.min(.9, C.friction() * friction[i] / (len(v) + .01));
                old[i] = add(old[i], v, w);
            }
        }
        if (asleep) {
            post++;
            if (post > 6) {
                double alpha = Math.max(.08, Math.pow(.93, post - 6));
                for (int i = 1; i <= 5; i++) {
                    x[i] = mixV(start[i], x[i], alpha);
                    old[i] = x[i];
                }
            }
        } else {
            post = 0;
        }
        rebuild();
        double fastest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 6; i++) fastest = Math.max(fastest, len(sub(x[i], start[i])));
        speed = fastest / 32;
        quiet = speed < .009 ? quiet + 1 : 0;
        if (asleep && quiet >= 6) {
            sleep = true;
            old = x.clone();
        }
    }

    /** {@code v}, turned towards {@code prev} so the two are no more than {@code limit} apart. */
    static double[] bendDir(double[] prev, double[] v, double limit) {
        double d = dot(prev, v);
        if (d >= StrictMath.cos(limit)) return v;
        double[] t = unit(add(v, prev, -d));
        if (len(t) < .5) t = unit(cross(prev, new double[] {1, 0, 0}));
        return unit(add(mul(prev, StrictMath.cos(limit)), t, StrictMath.sin(limit)));
    }

    /** The turn that takes {@code a} to {@code b} (unit vectors). */
    static double[] align(double[] a, double[] b) {
        double d = dot(a, b);
        if (d < -.99999) return exp(mul(unit(cross(a, Math.abs(a[1]) < .9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0})), Math.PI));
        double[] c = cross(a, b);
        return norm(new double[] {c[0], c[1], c[2], 1 + d});
    }

    /** The ten bones laid along the guides from the root, each no more than 48° off the one before, out of the ground. */
    void rebuild() {
        double[] p = base, prev = null;
        List<Seg> out = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Skeleton.TailBone seg = bones.get(i);
            int j = i >> 1;
            double[] axis = unit(seg.axis());
            double L = len(seg.axis());
            double[] u = unit(sub(x[j + 1], x[j])), v = u;
            if (i % 2 == 0 && j > 0) v = unit(mixV(u, unit(sub(x[j], x[j - 1])), .25));
            if (i % 2 != 0 && j < 4) v = unit(mixV(u, unit(sub(x[j + 2], x[j + 1])), .25));
            double[] guide = mixV(x[j], x[j + 1], i % 2 != 0 ? 1 : len(seg.axis()) / (L + len(bones.get(i + 1).axis())));
            v = unit(mixV(v, unit(sub(guide, p)), .47));
            if (prev != null) v = bendDir(prev, v, 48 * RAD);
            double[] target = add(p, v, L);
            double r = radius[j + 1];
            if (i % 2 == 0) r = (r + radius[j]) * .5;
            for (int t = 0; t < 3; t++) {
                double[] correction = contact(target, r, (i + 1) * .5, true);
                if (len(correction) < .001) break;
                v = unit(sub(sum(target, correction), p));
                target = add(p, v, L);
            }
            double[] prior = frame[i];
            double[] q = norm(qmul(align(rot(prior, axis), v), prior));
            double[] ref = qmul(align(rot(Q, axis), v), Q);
            double twistError = dot(log(qmul(ref, inv(q))), v);
            q = norm(qmul(exp(mul(v, twistError * .13)), q));
            frame[i] = q;
            out.add(part(i, p, q));
            p = target;
            prev = v;
        }
        mesh = out;
        fit();
    }

    /** A last pass on the cubes' real corners: the bones turned (never stretched) out of the ground. */
    void fit() {
        List<Seg> parts = mesh;
        for (int iter = 0; iter < 9; iter++) {
            boolean change = false;
            for (int i = 0; i < parts.size(); i++) {
                Hit hit = hitFur(parts.get(i), shapes.get(i), boxes);
                if (hit.depth() < .001) continue;
                change = true;
                double depth = hit.depth();
                double[] n = hit.n(), v = hit.v();
                int j = Math.max(0, i - 1);
                double[] origin = parts.get(j).p, axis = cross(sub(v, origin), n);
                double arm = len(axis);
                if (i == 0 && len(sub(v, origin)) < 2.1 || arm < .45 && i == 0) {
                    for (Seg t : parts) t.p = add(t.p, n, depth + .01);
                    continue;
                }
                if (arm < 1 && j > 0) {
                    j--;
                    origin = parts.get(j).p;
                    axis = cross(sub(v, origin), n);
                    arm = len(axis);
                }
                double[] q = exp(mul(unit(axis), Math.min(.35, (depth + .018) / Math.max(.1, arm))));
                for (int k = j; k < 10; k++) {
                    Seg a = parts.get(k);
                    a.p = sum(origin, rot(q, sub(a.p, origin)));
                    a.q = norm(qmul(q, a.q));
                }
            }
            if (!change) break;
        }
    }

    /** How deep a bone's cubes are in the boxes at most, which way out, and the corner deepest in. */
    public record Hit(double depth, @Nullable double[] n, @Nullable double[] v) {}

    /**
     * Separating axes between a bone's cubes and the boxes: catches an edge across an edge, where no corner is inside
     * (V10's {@code hitFur}).
     */
    static Hit hitFur(Seg b, List<Shape> shapes, List<Box> boxes) {
        double best = 0;
        double[] n = null, v = null;
        for (Shape shape : shapes) {
            double[] c = sum(b.p, rot(b.q, shape.c()));
            double[][] e = {rot(b.q, shape.axes()[0]), rot(b.q, shape.axes()[1]), rot(b.q, shape.axes()[2])};
            double[] r = new double[3];
            for (int i = 0; i < 3; i++) r[i] = Math.abs(e[0][i]) + Math.abs(e[1][i]) + Math.abs(e[2][i]);
            double[][] axes = new double[15][];
            for (int i = 0; i < 3; i++) axes[i] = BASIS[i];
            for (int i = 0; i < 3; i++) axes[3 + i] = e[i];
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) axes[6 + 3 * i + k] = cross(e[i], BASIS[k]);
            for (Box box : boxes) {
                double[] a = box.a(), z = box.b();
                if (c[0] + r[0] <= a[0] || c[0] - r[0] >= z[0] || c[1] + r[1] <= a[1] || c[1] - r[1] >= z[1] || c[2] + r[2] <= a[2] || c[2] - r[2] >= z[2]) continue;
                double[] half = mul(sub(z, a), .5), d = sub(c, sum(a, half));
                double over = 1e8;
                double[] normal = null;
                for (double[] axis : axes) {
                    if (dot(axis, axis) < 1e-12) continue;
                    double[] m = unit(axis);
                    double dv = dot(m, d);
                    double pen = Math.abs(dot(e[0], m)) + Math.abs(dot(e[1], m)) + Math.abs(dot(e[2], m)) + Math.abs(m[0]) * half[0] + Math.abs(m[1]) * half[1]
                            + Math.abs(m[2]) * half[2] - Math.abs(dv);
                    if (pen < over) {
                        over = pen;
                        normal = dv >= 0 ? m : mul(m, -1);
                    }
                    if (pen <= 0) break;
                }
                if (over > best) {
                    best = over;
                    n = normal;
                    v = c;
                    for (double[] u : e) {
                        double dp = dot(u, n);
                        if (Math.abs(dp) > 1e-6) v = add(v, u, dp > 0 ? -1 : 1);
                    }
                }
            }
        }
        return new Hit(best, n, v);
    }

    /** How deep the bone's cubes are in the boxes: the deeper of their faces' overlap and their corners'. */
    public double depth(int i, Seg b, List<Box> boxes) {
        double worst = hitFur(b, shapes.get(i), boxes).depth();
        for (double[] vert : bones.get(i).verts()) {
            double[] p = sum(b.p, rot(b.q, vert));
            for (Box box : boxes) {
                double d = Math.min(Math.min(Math.min(p[0] - box.a()[0], p[1] - box.a()[1]), Math.min(p[2] - box.a()[2], box.b()[0] - p[0])),
                        Math.min(box.b()[1] - p[1], box.b()[2] - p[2]));
                if (d > worst) worst = d;
            }
        }
        return worst;
    }

    /**
     * The tail on its way back to her clips' (as V10's get-up preview has it): {@code t} from 0, as it lies, to 1, as at
     * rest on its root; rebuilt down the chain so the pivots stay joined.
     */
    public List<Seg> recovered(double t) {
        double[] p = mixV(mesh.get(0).p, base, t);
        List<Seg> out = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Seg b = mesh.get(i);
            double[] q = norm(qmul(exp(mul(log(qmul(Q, inv(b.q))), t)), b.q));
            out.add(part(i, p, q));
            p = sum(p, rot(q, bones.get(i).axis()));
        }
        return out;
    }

    /** Its guide points, root to tip. */
    public double[][] guides() {
        return x.clone();
    }

    /** Takes on {@code other}'s guides and bones (a tail that was already moving, carried into a new ragdoll). */
    public void adopt(TailChain other) {
        x = other.x.clone();
        old = other.old.clone();
        frame = other.frame.clone();
        List<Seg> mesh = new ArrayList<>();
        for (Seg s : other.mesh) mesh.add(s.at(s.p, s.q));
        this.mesh = mesh;
    }
}
