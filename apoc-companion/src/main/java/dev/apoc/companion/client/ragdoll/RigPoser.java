package dev.apoc.companion.client.ragdoll;

import static dev.apoc.companion.ragdoll.Maths.exp;
import static dev.apoc.companion.ragdoll.Maths.inv;
import static dev.apoc.companion.ragdoll.Maths.log;
import static dev.apoc.companion.ragdoll.Maths.mixV;
import static dev.apoc.companion.ragdoll.Maths.mul;
import static dev.apoc.companion.ragdoll.Maths.norm;
import static dev.apoc.companion.ragdoll.Maths.qmul;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static dev.apoc.companion.ragdoll.Maths.sum;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.ragdoll.Skeleton;
import dev.apoc.companion.ragdoll.TailChain;
import java.util.ArrayList;
import java.util.List;

/**
 * Between her bones and the ragdoll: the body as her clips pose it ({@link #body}), the ragdoll's bodies written back as
 * the bones' turns ({@link #write}), and her tail's bones as turns from its root ({@link TailPose}). All in her model's
 * frame ({@link RigFrames}).
 */
public final class RigPoser {
    private RigPoser() {}

    /** Each body's capsule centre and turn as her bones have them now (her clips' pose), in the model's frame. */
    public static List<Seg> body(Rig rig, RagdollSetup setup) {
        RigFrames frames = new RigFrames(rig);
        List<Seg> out = new ArrayList<>();
        for (Skeleton.Segment g : setup.skeleton.segments()) {
            RigFrames.Frame f = frames.of(g.name());
            out.add(new Seg(g.name(), null, g.h(), setup.config.bodies().get(g.name()).radius(), g.c(), f.apply(g.c()), f.q()));
        }
        return out;
    }

    /** Where her tail hangs as her bones have it now: its root's pivot and the turn of the bone it hangs from. */
    public static double[][] tailRoot(Rig rig, RagdollSetup setup) {
        RigFrames frames = new RigFrames(rig);
        GeoBone root = rig.bone(setup.tail.get(0));
        RigFrames.Frame on = root.getParent() == null ? frames.of(setup.tailAnchor) : frames.of(root.getParent());
        return new double[][] {on.apply(RigFrames.pivot(root)), frames.of(setup.tailAnchor).q()};
    }

    private static void atRest(Rig rig, String name) {
        GeoBone b = rig.bone(name);
        float[] r = rig.rest(name);
        b.updateRotation(r[0], r[1], r[2]);
        b.updatePosition(0, 0, 0);
    }

    /**
     * The ragdoll's bodies ({@code body}, in skeleton order, model frame) as her bones: the pelvis's turn on the bone over
     * the body, which is moved to put the pelvis where it lies; each other body's turn at its anchor's bone; the bones
     * between at rest. What hangs on them (clothes, gear, hair, what she holds) goes with them.
     */
    public static void write(Rig rig, RagdollSetup setup, List<Seg> body) {
        RigFrames frames = new RigFrames(rig);
        for (String name : setup.overCarrier) atRest(rig, name);
        Seg pelvis = body.get(0);
        GeoBone carrier = rig.bone(setup.carrier);
        for (String name : setup.atRest.get(pelvis.name)) atRest(rig, name);
        RigFrames.Frame over = carrier.getParent() == null ? RigFrames.Frame.IDENTITY : frames.of(carrier.getParent());
        RigFrames.turn(carrier, RigFrames.localOf(over, qmul(pelvis.q, inv(setup.restBelowAnchor.get(pelvis.name)))));
        carrier.updatePosition(0, 0, 0);
        frames.clear();
        double[] at = frames.of(pelvis.name).apply(pelvis.c);
        RigFrames.offset(carrier, rot(inv(over.q()), sub(pelvis.p, at)));
        for (int i = 1; i < body.size(); i++) {
            Seg s = body.get(i);
            for (String name : setup.atRest.get(s.name)) atRest(rig, name);
            frames.clear();
            GeoBone anchor = rig.bone(setup.anchorBone.get(s.name));
            RigFrames.turn(anchor, RigFrames.localOf(frames.of(anchor.getParent()), qmul(s.q, inv(setup.restBelowAnchor.get(s.name)))));
            anchor.updatePosition(0, 0, 0);
        }
    }

    /**
     * Her tail as turns from its root: each bone's turn on the one before (the first on the root's turn), and how far the
     * root has slid from its pivot (in the root's frame). Written under whatever her body is drawn as, it stays on her.
     */
    public record TailPose(double[][] turns, double[] slide) {
        public static TailPose of(List<Seg> mesh, double[] rootQ, double[] base) {
            double[][] turns = new double[mesh.size()][];
            double[] before = rootQ;
            for (int i = 0; i < mesh.size(); i++) {
                turns[i] = qmul(inv(before), mesh.get(i).q);
                before = mesh.get(i).q;
            }
            return new TailPose(turns, rot(inv(rootQ), sub(mesh.get(0).p, base)));
        }

        public static TailPose of(TailChain tail, List<Seg> mesh) {
            return of(mesh, tail.Q, tail.base);
        }

        /** Between {@code a} and {@code b}, {@code t} of the way. */
        public static TailPose between(TailPose a, TailPose b, double t) {
            double[][] turns = new double[a.turns.length][];
            for (int i = 0; i < turns.length; i++) turns[i] = slerp(a.turns[i], b.turns[i], t);
            return new TailPose(turns, mixV(a.slide, b.slide, t));
        }

        public void write(Rig rig, RagdollSetup setup) {
            for (int i = 0; i < turns.length && i < setup.tail.size(); i++) {
                GeoBone bone = rig.bone(setup.tail.get(i));
                RigFrames.turn(bone, turns[i]);
                if (i == 0) RigFrames.offset(bone, slide);
                else bone.updatePosition(0, 0, 0);
            }
        }
    }

    /** {@code a} turned {@code t} of the way to {@code b}, the short way. */
    public static double[] slerp(double[] a, double[] b, double t) {
        return norm(qmul(exp(mul(log(qmul(b, inv(a))), t)), a));
    }

    /** Where the model's frame sits in the solver's: turned about y by her body's yaw, at her feet. */
    public record Placement(double[] turn, double[] feet) {
        /** For a body yaw of {@code yaw} degrees (as her renderer turns her: 180 − yaw about y), her feet at {@code feet}. */
        public static Placement of(double yaw, double[] feet) {
            return new Placement(exp(new double[] {0, (180 - yaw) * Math.PI / 180, 0}), feet);
        }

        public Seg toSolver(Seg s) {
            return s.at(sum(rot(turn, s.p), feet), qmul(turn, s.q));
        }

        public Seg toModel(Seg s) {
            return s.at(rot(inv(turn), sub(s.p, feet)), qmul(inv(turn), s.q));
        }

        public double[] pointToSolver(double[] p) {
            return sum(rot(turn, p), feet);
        }

        public double[] turnToSolver(double[] q) {
            return qmul(turn, q);
        }
    }
}
