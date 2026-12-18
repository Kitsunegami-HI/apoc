package dev.apoc.companion.ragdoll;

import javax.annotation.Nullable;

/**
 * One body of the ragdoll as the solver moves it: a rigid capsule with its centre {@code p}, its turn {@code q} from rest,
 * and where they were a step ago (Verlet: the difference is its speed).
 */
public final class Part {
    public final String name;
    public final @Nullable Part parent;
    public final Skeleton.Segment segment;
    /** Its joint to its parent; null for the pelvis. */
    public final @Nullable RagdollConfig.Joint joint;
    /** Capsule radius, half length, inverse mass and inverse inertia. */
    public final double r, hl, im, ii;
    /** Where along its axis it is tested against the ground (−1 to 1). */
    final double[] samples;
    /** Its joint from the parent's centre and from its own, at rest; null for the pelvis. */
    public final @Nullable double[] a, b;
    public double[] p, q, prev, prevQ;

    Part(Skeleton.Segment g, @Nullable Part parent, RagdollConfig.Body info, @Nullable RagdollConfig.Joint joint, double[] p, double[] q) {
        this.name = g.name();
        this.parent = parent;
        this.segment = g;
        this.joint = joint;
        this.r = info.radius();
        this.hl = Maths.len(g.h());
        this.im = 1 / info.mass();
        this.ii = im / (.68 * r * r + .45 * hl * hl);
        int n = Math.max(2, (int) Math.ceil(2 * hl / (.83 * r)));
        this.samples = new double[n + 1];
        for (int i = 0; i <= n; i++) samples[i] = 2.0 * i / n - 1;
        this.a = parent == null ? null : Maths.sub(g.anchor(), parent.segment.c());
        this.b = parent == null ? null : Maths.sub(g.anchor(), g.c());
        this.p = p;
        this.q = q;
        this.prev = p;
        this.prevQ = q;
    }

    public double[] h() {
        return segment.h();
    }
}
