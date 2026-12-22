package dev.apoc.anomaly.field;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Time in a {@link SlowBubble} for all but players and what is very fast: it ticks only now and then, and all it does is
 * slower for it, whatever it is. {@link #owed} runs from 0 to 1 between one of its ticks and the next, and on a client what
 * the last one did is drawn over all of that time ({@link SlowBubble#partial}), or it would go by jerks.
 */
final class SlowTicks {
    private static final float NEARLY = 1 - 1.0e-4f;

    /** Of one that has only come in, so that it ticks at once. */
    float pace = 1;
    /** How much of its next tick it has lived through already, 0–1. */
    float owed;
    private boolean waits;
    private double x, y, z;
    private float yaw, pitch;

    /** A tick of the world's: whether it is one of its own as well. */
    boolean next() {
        owed += pace;
        waits = owed < NEARLY;
        if (!waits) owed = Math.max(0, owed - 1);
        return !waits;
    }

    /** The same of one that is carried: it goes by the time of what carries it, which has ticked already. */
    boolean with(SlowTicks carrier) {
        owed = carrier.owed;
        pace = carrier.pace;
        waits = carrier.waits;
        return !waits;
    }

    /** It is about to tick, at {@code pace} from now on. */
    void ticks(Entity e, float pace) {
        this.pace = pace;
        x = e.xOld;
        y = e.yOld;
        z = e.zOld;
        yaw = e.yRotO;
        pitch = e.xRotO;
    }

    /** It does not: neither is it older, nor has it come to where it is any longer ago. */
    void waits(Entity e) {
        if (e.tickCount > 1) e.tickCount--;
        // It can be hit as often as anywhere else, by whoever is not in here.
        if (e instanceof LivingEntity && e.invulnerableTime > 0) e.invulnerableTime--;
        if (!e.level().isClientSide) return;
        e.xo = e.xOld = x;
        e.yo = e.yOld = y;
        e.zo = e.zOld = z;
        e.yRotO = yaw;
        e.xRotO = pitch;
    }
}
