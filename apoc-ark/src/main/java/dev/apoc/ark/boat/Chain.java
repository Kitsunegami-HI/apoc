package dev.apoc.ark.boat;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** What a boat is moored by, for one tick: from {@code to}, {@code length} blocks to her middle. Arithmetic alone. */
record Chain(Vec3 to, double length) {
    /** Of what is left of it she may go this much in a tick: so she slows down over the last few blocks. */
    private static final double SOFT = 0.1;
    /** Caught at its end she keeps this much of her way from one tick to the next. */
    private static final double GIVES = 0.85;
    private static final double E = 1.0E-6;

    /** How far from {@code to}, seen from above, she may be in the next tick, now at {@code at} after going {@code went}. */
    private double may(Vec3 at, Vec3 went) {
        double down = at.y - to.y, reach = Math.sqrt(Math.max(0, length * length - down * down));
        double off = Math.hypot(at.x - to.x, at.z - to.z), was = Math.hypot(at.x - went.x - to.x, at.z - went.z - to.z);
        return off + Math.max(0, Math.max((reach - off) * SOFT, (off - was) * GIVES));
    }

    private double after(Vec3 at, Vec3 step) {
        return Math.hypot(at.x + step.x - to.x, at.z + step.z - to.z);
    }

    /** {@code step} as far as {@code chains} let her take it, and round what they hold her by for the rest; {@code step} itself if they do. */
    static Vec3 let(List<Chain> chains, Vec3 at, Vec3 went, Vec3 step) {
        for (int i = 0; i < 4; i++) {
            boolean all = true;
            for (Chain chain : chains) {
                double may = chain.may(at, went), after = chain.after(at, step);
                if (after <= may + E) continue;
                all = false;
                double share = may / after;
                step = new Vec3((at.x + step.x - chain.to.x) * share + chain.to.x - at.x, step.y, (at.z + step.z - chain.to.z) * share + chain.to.z - at.z);
            }
            if (all) return step;
        }
        // Between several that pull apart she stays where she is.
        return new Vec3(0, step.y, 0);
    }

    /** Whether they let her take {@code step}. */
    static boolean allow(List<Chain> chains, Vec3 at, Vec3 went, Vec3 step) {
        for (Chain chain : chains) if (chain.after(at, step) > chain.may(at, went) + 2 * E) return false;
        return true;
    }
}
