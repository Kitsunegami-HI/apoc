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
import static dev.apoc.companion.ragdoll.Maths.mul;
import static dev.apoc.companion.ragdoll.Maths.norm;
import static dev.apoc.companion.ragdoll.Maths.orOne;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;
import static dev.apoc.companion.ragdoll.Maths.unit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * Her body as a ragdoll (the companion spec, section 12; the lead's V9 reference solver {@code physics.js}, ported
 * operation for operation): fifteen rigid capsules on fourteen joints, Verlet in four steps a tick at 20 ticks a second,
 * rounds of joints, limits, some limbs kept apart, the ground pushed out of with friction, and the pelvis kept within a block
 * of where the entity is; at rest it stops ({@link #sleep}) until hit again or the ground changes. Units are model units
 * (32 a block), y up. No game in it: the ground is boxes.
 */
public final class Doll {
    /** Steps a tick. */
    static final int STEPS = 4;

    public final RagdollConfig cfg;
    public List<Box> boxes;
    /** Ticks worked. */
    public int age;
    public final List<Part> parts = new ArrayList<>();
    private final List<Part[]> pairs = new ArrayList<>();
    private final Map<String, Part> byName = new HashMap<>();
    public boolean sleep;
    /** The fastest part last tick (blocks a tick, turning counted at its ends); ticks slow enough to settle, to sleep. */
    public double speed;
    int settle, quiet;
    /** Where the pelvis is kept within a block of: the entity's feet. */
    public double[] target = ZERO;

    /**
     * A ragdoll of {@code skeleton} starting where {@code startP}, {@code startQ} have each body (its capsule's centre and
     * turn, in skeleton order), hit towards {@code dir} as hard as {@code strength}.
     */
    public Doll(Skeleton skeleton, RagdollConfig cfg, List<Box> boxes, double[][] startP, double[][] startQ, double[] dir, double strength) {
        this.cfg = cfg;
        this.boxes = boxes;
        List<Skeleton.Segment> rig = skeleton.segments();
        for (int i = 0; i < rig.size(); i++) {
            Skeleton.Segment g = rig.get(i);
            RagdollConfig.Body info = cfg.bodies().get(g.name());
            RagdollConfig.Joint j = cfg.joints().get(g.name());
            Part a = g.parent() == null ? null : byName.get(g.parent());
            if (info == null || (a == null) != (i == 0) || a != null && j == null) throw new IllegalArgumentException("no body or joint for " + g.name());
            Part b = new Part(g, a, info, j, startP[i], startQ[i]);
            byName.put(g.name(), b);
            parts.add(b);
            for (Part v : parts) {
                if (v == a || v == b || a != null && v == a.parent || v.parent == a) continue;
                String n = g.name();
                if (n.endsWith("Leg") && v.name.endsWith("Leg") || n.endsWith("Hand") || n.endsWith("ForeArm") || n.endsWith("Foot") || v.name.endsWith("Hand")) {
                    pairs.add(new Part[] {v, b});
                }
            }
        }
        impact(dir, strength);
    }

    /** Started from the pose in the skeleton file (where the lead's tests start). */
    public static Doll fromRig(Skeleton skeleton, RagdollConfig cfg, List<Box> boxes, double[] dir, double strength) {
        int n = skeleton.segments().size();
        double[][] p = new double[n][], q = new double[n][];
        for (int i = 0; i < n; i++) {
            Skeleton.Segment g = skeleton.segments().get(i);
            p[i] = g.pos().clone();
            q[i] = Maths.fromMat(g.rot());
        }
        return new Doll(skeleton, cfg, boxes, p, q, dir, strength);
    }

    public @Nullable Part part(String name) {
        return byName.get(name);
    }

    public void wake() {
        settle = 0;
        sleep = false;
        quiet = 0;
        speed = 0;
    }

    /** The ground changed: on new boxes, awake. */
    public void terrain(List<Box> boxes) {
        this.boxes = boxes;
        wake();
    }

    /** A hit towards {@code dir} as hard as {@code power}: the chest takes it, the head, hips and arms in part. */
    public void impact(double[] dir, double power) {
        wake();
        double[] v = mul(unit(dir), 32 * Math.min(cfg.impulse().max(), cfg.impulse().scale() * power) / STEPS);
        for (Part b : parts) {
            double w = b.name.equals("UpperBody") ? 1 : b.name.equals("Head") ? .74 : b.name.equals("DownBody") ? .34 : b.name.contains("Arm") ? .37 : .06;
            b.prev = add(b.prev, v, -w);
            if (b.name.equals("UpperBody")) b.prevQ = qmul(exp(mul(cross(new double[] {1.1, 2, .6}, v), -.028)), b.prevQ);
        }
    }

    /** {@code p} moved so the body's joint is within a block of {@link #target}. */
    double[] leash(double[] p, double[] q, Skeleton.Segment s) {
        double[] offset = sub(add(p, rot(q, sub(s.anchor(), s.c())), 1), target);
        double l = len(offset);
        return l > 32 ? add(p, offset, 32 / l - 1) : p;
    }

    public void tick() {
        if (sleep) return;
        List<Part> parts = this.parts;
        int n = parts.size(), steps = STEPS;
        double[][] initialP = new double[n][], initialQ = new double[n][];
        for (int i = 0; i < n; i++) {
            initialP[i] = parts.get(i).p;
            initialQ[i] = parts.get(i).q;
        }
        double d = Math.pow(1 - cfg.damping(), 1.0 / steps);
        age++;
        for (int step = 0; step < steps; step++) {
            for (Part b : parts) {
                double[] vel = mul(sub(b.p, b.prev), d), omega = mul(log(qmul(b.q, inv(b.prevQ))), d * .945);
                vel[1] -= 2.56 * cfg.gravity() / (steps * steps);
                b.prev = b.p;
                b.prevQ = b.q;
                b.p = sum(b.p, vel);
                b.q = norm(qmul(exp(omega), b.q));
            }
            int rounds = cfg.iterations() * (step + 1) / steps - cfg.iterations() * step / steps;
            for (int i = 0; i < rounds; i++) {
                boolean flip = (i + step) % 2 != 0;
                for (int k = 1; k < n; k++) link(parts.get(flip ? n - k : k));
                for (Part[] pair : pairs) apart(pair[0], pair[1]);
                for (Part b : parts) resolve(b, boxes, cfg.friction());
                Part root = parts.get(0);
                root.p = leash(root.p, root.q, root.segment);
            }
        }
        // Static friction at rest: relax the last sub-pixel rocking across voxel edges.
        if (age > 104 && speed < .036 && settle > 4) {
            for (int i = 0; i < n; i++) {
                Part b = parts.get(i);
                double[] p = initialP[i], q = initialQ[i];
                double[] dp = sub(b.p, p), dq = log(qmul(b.q, inv(q)));
                if (len(dp) + b.hl * len(dq) > .98) continue;
                b.p = add(p, dp, .31);
                b.q = qmul(exp(mul(dq, .31)), q);
                b.prev = b.p;
                b.prevQ = b.q;
            }
            Part root = parts.get(0);
            root.p = leash(root.p, root.q, root.segment);
        }
        speed = 0;
        for (int i = 0; i < n; i++) {
            Part b = parts.get(i);
            double[] p = initialP[i], q = initialQ[i];
            b.q = norm(b.q);
            speed = Math.max(speed, (len(sub(p, b.p)) + b.hl * len(log(qmul(b.q, inv(q))))) / 32);
        }
        settle = speed < .036 ? settle + 1 : 0;
        quiet = speed < cfg.sleepSpeed() ? quiet + 1 : 0;
        if (quiet >= cfg.sleepTicks()) {
            sleep = true;
            for (Part b : parts) {
                b.prev = b.p;
                b.prevQ = b.q;
            }
        }
    }

    private static void shift(Part b, double[] arm, double[] correction) {
        b.p = add(b.p, correction, b.im);
        b.q = qmul(exp(mul(cross(arm, correction), b.ii)), b.q);
    }

    /** The joint held together, then turned back within its limits. */
    private static void link(Part b) {
        Part a = b.parent;
        double[] u = rot(a.q, b.a), v = rot(b.q, b.b), d = sub(sum(b.p, v), sum(a.p, u));
        double l = len(d);
        if (l > 1e-7) {
            double[] n = mul(d, 1 / l), x = cross(u, n), y = cross(v, n);
            double[] delta = mul(d, .95 / (a.im + b.im + dot(x, x) * a.ii + dot(y, y) * b.ii));
            shift(a, u, delta);
            shift(b, v, mul(delta, -1));
        }
        double[] rel = qmul(inv(a.q), b.q), error = log(qmul(limited(rel, b.name, b.joint), inv(rel)));
        if (dot(error, error) > 1e-12) {
            double[] delta = mul(rot(a.q, error), 1 / (a.ii + b.ii));
            a.q = qmul(exp(mul(delta, -a.ii)), a.q);
            b.q = qmul(exp(mul(delta, b.ii)), b.q);
        }
    }

    /**
     * {@code q}, a body's turn in its parent's frame, brought within its joint's limits. A hinge turns about its axis only;
     * a ball's twist about its own y is split off, and its swing kept within an ellipse of the front–back and sideways
     * ranges (sideways mirrored left to right).
     */
    public static double[] limited(double[] q, String n, RagdollConfig.Joint j) {
        double side = n.startsWith("Right") ? 1 : -1;
        if (j.hinge()) {
            double s = n.endsWith("LowerLeg") ? -1 : 1;
            double[] e = {0, 0, 0};
            e[j.axis()] = s * clamp(s * Maths.twist(q, j.axis()), j.range()[0] * RAD, j.range()[1] * RAD);
            return exp(e);
        }
        double yaw = Maths.twist(q, 1);
        double[] swing = log(qmul(q, exp(new double[] {0, -yaw, 0}))), lat = j.lateral();
        double x = clamp(swing[0], j.swing()[0] * RAD, j.swing()[1] * RAD), z = side * clamp(swing[2] * side, lat[0] * RAD, lat[1] * RAD);
        double f = Math.max(1, Maths.hypot(x / orOne(RAD * (x > 0 ? j.swing()[1] : j.swing()[0])), z / (RAD * (z * side > 0 ? lat[1] : lat[0]))));
        return qmul(exp(new double[] {x / f, 0, z / f}), exp(new double[] {0, clamp(yaw, j.twist()[0] * RAD, j.twist()[1] * RAD), 0}));
    }

    /** Where along {@code p + t h}, t in −1..1, a segment comes nearest a box. */
    static double closest(double[] p, double[] h, Box box) {
        double[] cuts = new double[8];
        int count = 0;
        cuts[count++] = -1;
        cuts[count++] = 1;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(h[i]) < 1e-9) continue;
            for (double plane : new double[] {box.a()[i], box.b()[i]}) {
                double f = (plane - p[i]) / h[i];
                if (f > -1 && f < 1) cuts[count++] = f;
            }
        }
        java.util.Arrays.sort(cuts, 0, count);
        double best = Double.POSITIVE_INFINITY, t = 0;
        for (int k = 1; k < count; k++) {
            double lo = cuts[k - 1], hi = cuts[k], m = (lo + hi) * .5, A = 0, B = 0;
            for (int i = 0; i < 3; i++) {
                double x = p[i] + m * h[i], y = clamp(x, box.a()[i], box.b()[i]);
                if (x != y) {
                    A += h[i] * h[i];
                    B += h[i] * (p[i] - y);
                }
            }
            double f = A != 0 && !Double.isNaN(A) ? clamp(-B / A, lo, hi) : m, d = 0;
            for (int i = 0; i < 3; i++) {
                double x = p[i] + f * h[i], e = x - clamp(x, box.a()[i], box.b()[i]);
                d += e * e;
            }
            if (d < best) {
                best = d;
                t = f;
            }
        }
        return t;
    }

    /** How deep a ball at {@code p} of radius {@code r} is in a box, and which way out; null for not at all. */
    static @Nullable double[] contact(double[] p, double r, Box box) {
        double[] a = box.a(), b = box.b();
        for (int i = 0; i < 3; i++) if (p[i] <= a[i] - r || p[i] >= b[i] + r) return null;
        double[] d = {p[0] - clamp(p[0], a[0], b[0]), p[1] - clamp(p[1], a[1], b[1]), p[2] - clamp(p[2], a[2], b[2])};
        double l = len(d);
        if (l >= r) return null;
        if (l > 1e-9) {
            double[] n = mul(d, 1 / l);
            return new double[] {n[0], n[1], n[2], r - l};
        }
        double min = 1e9;
        double[] n = null;
        for (int i = 0; i < 3; i++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double v = sign == 1 ? b[i] - p[i] : p[i] - a[i];
                if (v < min) {
                    min = v;
                    n = new double[] {0, 0, 0};
                    n[i] = sign;
                }
            }
        }
        return new double[] {n[0], n[1], n[2], min + r};
    }

    private static boolean apart(double[] p, double[] h, double r, Box box) {
        for (int i = 0; i < 3; i++) {
            if (p[i] + Math.abs(h[i]) + r < box.a()[i] || p[i] - Math.abs(h[i]) - r > box.b()[i]) return true;
        }
        return false;
    }

    /** Pushes the body out of the ground, dragging it along as it slides; how deep it was in. */
    static double resolve(Part b, List<Box> boxes, double friction) {
        double worst = 0;
        double[] h = rot(b.q, b.h());
        for (Box box : boxes) {
            if (apart(b.p, h, b.r, box)) continue;
            double best = 0, at = 0;
            double[] n = null;
            for (double f : b.samples) {
                double[] c = contact(add(b.p, h, f), b.r, box);
                if (c != null && c[3] > best) {
                    n = new double[] {c[0], c[1], c[2]};
                    best = c[3];
                    at = f;
                }
            }
            if (best == 0) continue;
            worst = Math.max(worst, best);
            double[] arm = add(mul(h, at), n, -b.r), z = cross(arm, n);
            double force = best / (b.im + dot(z, z) * b.ii);
            double[] old = rot(b.prevQ, rot(inv(b.q), arm)), travel = sub(sum(b.p, arm), sum(b.prev, old)), tangent = add(travel, n, -dot(n, travel));
            double drag = Math.min(friction * force / orOne(len(tangent)), .92 / (b.im + dot(arm, arm) * b.ii));
            shift(b, arm, add(mul(n, force), tangent, -drag));
        }
        return worst;
    }

    /** A contact found by {@link #measure}: the point, the way out, how deep, and whose. */
    public record Contact(double[] point, double[] n, double depth, Seg seg) {}

    /** How deep a drawn body is in the ground at most (its own samples and the nearest point to each box); each contact to {@code record}. */
    public static double measure(Seg b, double[] samples, List<Box> boxes, @Nullable List<Contact> record) {
        double worst = 0;
        double[] h = rot(b.q, b.h);
        for (Box box : boxes) {
            if (apart(b.p, h, b.r, box)) continue;
            double best = 0, at = 0;
            double[] n = null;
            double[] tries = java.util.Arrays.copyOf(samples, samples.length + 1);
            tries[samples.length] = closest(b.p, h, box);
            for (double f : tries) {
                double[] c = contact(add(b.p, h, f), b.r, box);
                if (c != null && c[3] > best) {
                    n = new double[] {c[0], c[1], c[2]};
                    best = c[3];
                    at = f;
                }
            }
            if (best == 0) continue;
            worst = Math.max(worst, best);
            if (record != null) record.add(new Contact(add(b.p, h, at), n, best, b));
        }
        return worst;
    }

    /** How deep a drawn body is in the boxes at most. */
    public static double depth(Seg b, List<Box> boxes) {
        return measure(b, b.part.samples, boxes, null);
    }

    /** Two limbs kept from passing through each other. */
    private static void apart(Part a, Part b) {
        double[] h = rot(a.q, a.h()), k = rot(b.q, b.h());
        double rad = (a.r + b.r) * .94;
        if (len(sub(a.p, b.p)) > rad + a.hl + b.hl) return;
        double s = 0, t = 0;
        double[] v = sub(b.p, a.p);
        for (int i = 0; i < 3; i++) {
            s = clamp(dot(add(v, k, t), h) / dot(h, h), -1, 1);
            t = clamp(-dot(add(v, h, -s), k) / dot(k, k), -1, 1);
        }
        double[] u = mul(h, s), w = mul(k, t), d = sub(add(v, k, t), u);
        double l = len(d);
        if (l >= rad || l < 1e-8) return;
        double[] n = mul(d, 1 / l), x = cross(u, n), y = cross(w, n);
        double[] delta = mul(n, .63 * (rad - l) / (a.im + b.im + dot(x, x) * a.ii + dot(y, y) * b.ii));
        shift(a, u, mul(delta, -1));
        shift(b, w, delta);
    }

    /**
     * The body as drawn: rebuilt from the pelvis out so the joints never part and every limit holds, then, as long as a
     * capsule is in the ground by 0.008 or more, each contact turned out up its chain (and, later, by the pelvis), never
     * by stretching a limb.
     */
    public List<Seg> pose() {
        List<Seg> state = new ArrayList<>();
        Map<String, Seg> map = new HashMap<>();
        for (Part b : parts) {
            Seg a = b.parent == null ? null : map.get(b.parent.name);
            double[] q = b.q, p = b.p;
            if (a != null) {
                q = qmul(a.q, limited(qmul(inv(a.q), b.q), b.name, b.joint));
                p = sub(sum(a.p, rot(a.q, b.a)), rot(q, b.b));
            }
            Seg part = new Seg(b.name, b, b.h(), b.r, b.segment.c(), p, q);
            state.add(part);
            map.put(b.name, part);
        }
        for (int pass = 0; pass < 50; pass++) {
            List<Contact> contacts = new ArrayList<>();
            for (Seg b : state) measure(b, b.part.samples, boxes, contacts);
            if (contacts.isEmpty()) break;
            contacts.sort((x, y) -> Double.compare(y.depth(), x.depth()));
            if (contacts.get(0).depth() < .008) break;
            Map<String, double[]> turn = new HashMap<>();
            double[] move = {0, 0, 0};
            double rootWeight = pass < 13 ? .23 : 1.5;
            for (Contact c : contacts) {
                double[] point = c.point(), n = c.n();
                List<Object[]> steps = new ArrayList<>();
                double den = rootWeight, delta = dot(move, n);
                Seg b = c.seg();
                while (b.part.parent != null) {
                    double[] pivot = sum(b.p, rot(b.q, b.part.b)), axis = cross(sub(point, pivot), n);
                    if (b.part.joint.hinge()) {
                        double[] unitAxis = {0, 0, 0};
                        unitAxis[b.part.joint.axis()] = 1;
                        double[] hinge = rot(map.get(b.part.parent.name).q, unitAxis);
                        axis = mul(hinge, dot(axis, hinge));
                    }
                    double w = 1 / (15 + dot(axis, axis) * .2);
                    steps.add(new Object[] {b, axis, w});
                    den += w * dot(axis, axis);
                    delta += dot(turn.getOrDefault(b.name, ZERO), axis);
                    b = map.get(b.part.parent.name);
                }
                if (pass >= 27) {
                    double[] axis = cross(sub(point, b.p), n);
                    double w = .016;
                    den += w * dot(axis, axis);
                    delta += dot(turn.getOrDefault(b.name, ZERO), axis);
                    steps.add(new Object[] {b, axis, w});
                }
                double push = Math.max(0, (c.depth() - delta) * .97 / den);
                move = add(move, n, rootWeight * push);
                for (Object[] s : steps) {
                    Seg x = (Seg) s[0];
                    turn.put(x.name, add(turn.getOrDefault(x.name, ZERO), (double[]) s[1], (double) s[2] * push));
                }
            }
            Map<String, double[]> old = new HashMap<>();
            for (Seg b : state) {
                old.put(b.name, b.q);
                if (b.part.parent == null) {
                    if (turn.containsKey(b.name)) b.q = qmul(exp(turn.get(b.name)), b.q);
                    b.p = sum(b.p, move);
                    b.p = leash(b.p, b.q, b.part.segment);
                    continue;
                }
                Seg parent = map.get(b.part.parent.name);
                double[] local = qmul(inv(old.get(parent.name)), b.q);
                b.q = qmul(parent.q, limited(qmul(exp(rot(inv(parent.q), turn.getOrDefault(b.name, ZERO))), local), b.name, b.part.joint));
                b.p = sub(sum(parent.p, rot(parent.q, b.part.a)), rot(b.q, b.part.b));
            }
        }
        return state;
    }
}
