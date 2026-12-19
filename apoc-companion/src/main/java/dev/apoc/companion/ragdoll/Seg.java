package dev.apoc.companion.ragdoll;

import javax.annotation.Nullable;

/**
 * A body or tail bone as drawn: its capsule's centre {@code p} (for a tail bone, its pivot) and its turn {@code q} from rest,
 * in the solver's frame, with its half axis {@code h} at rest and radius {@code r}.
 */
public final class Seg {
    public final String name;
    /** The solver's body behind it; null for a tail bone, or a body posed by her clips. */
    public final @Nullable Part part;
    public final double[] h;
    public final double r;
    /** Its capsule's centre at rest (a body's); null for a tail bone. */
    public final @Nullable double[] c;
    public double[] p, q;

    public Seg(String name, @Nullable Part part, double[] h, double r, @Nullable double[] c, double[] p, double[] q) {
        this.name = name;
        this.part = part;
        this.h = h;
        this.r = r;
        this.c = c;
        this.p = p;
        this.q = q;
    }

    /** The same bone at {@code p}, {@code q}. */
    public Seg at(double[] p, double[] q) {
        return new Seg(name, part, h, r, c, p, q);
    }
}
