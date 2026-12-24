package dev.apoc.mobs.crow;

import net.minecraft.util.Mth;

/** How a crow holds itself on the client, from tick to tick: what the pose is made of besides the time ({@code client.crow}). */
public final class CrowGait {
    /** Four beats a second, and a little. */
    private static final float BEAT = Mth.TWO_PI * 4.1F / 20;
    /** Phase of its steps for each block it walks: the feet do not slide. */
    private static final float STEPS = 18.5F;

    private float fold = 1, foldO = 1, glide, glideO, tail, tailO, wing, wingO, walk, walkO, pitch, pitchO, bank, bankO, sleep, sleepO, watch, watchO;
    private byte act;
    private int actAt = -1000;

    void act(byte what, int tick) {
        act = what;
        actAt = tick;
    }

    void tick(Crow crow) {
        foldO = fold;
        glideO = glide;
        tailO = tail;
        wingO = wing;
        walkO = walk;
        pitchO = pitch;
        bankO = bank;
        sleepO = sleep;
        watchO = watch;
        boolean flies = crow.way() == Crow.Way.FLYING;
        if (flies && foldO > 0.99F) wing = wingO = Mth.HALF_PI;
        fold = Mth.approach(fold, flies ? 0 : 1, flies ? 0.5F : 0.22F);
        glide = Mth.approach(glide, crow.gliding() ? 1 : 0, 0.18F);
        tail = Mth.approach(tail, crow.landing() ? 1 : flies ? 0.15F : 0, 0.16F);
        wing += BEAT * (1 - 0.8F * glide) * (crow.landing() ? 1.25F : 1);
        double dx = crow.getX() - crow.xo, dy = crow.getY() - crow.yo, dz = crow.getZ() - crow.zo, flat = Math.sqrt(dx * dx + dz * dz);
        if (crow.way() == Crow.Way.GROUND && flat > 0.004 && flat < 0.4) {
            walk += (float) flat * STEPS;
        } else {
            // The feet come together.
            float together = Mth.ceil(walk / Mth.PI - 0.02F) * Mth.PI;
            walk = Mth.approach(walk, together, 0.5F);
        }
        float climb = flies && flat + Math.abs(dy) > 0.05 ? (float) (Mth.atan2(dy, Math.max(flat, 0.12)) * Mth.RAD_TO_DEG) : 0;
        pitch += (Mth.clamp(climb * 0.7F, -38, 32) - pitch) * 0.3F;
        float turns = flies ? Mth.clamp(Mth.degreesDifference(crow.yRotO, crow.getYRot()) * 5, -48, 48) : 0;
        bank += (turns - bank) * 0.2F;
        sleep = Mth.approach(sleep, crow.asleep() ? 1 : 0, 0.05F);
        watch = Mth.approach(watch, crow.watching() ? 1 : 0, 0.25F);
    }

    public float fold(float partial) {
        return Mth.lerp(partial, foldO, fold);
    }

    public float glide(float partial) {
        return Mth.lerp(partial, glideO, glide);
    }

    public float tail(float partial) {
        return Mth.lerp(partial, tailO, tail);
    }

    public float wing(float partial) {
        return Mth.lerp(partial, wingO, wing);
    }

    public float walk(float partial) {
        return Mth.lerp(partial, walkO, walk);
    }

    /** How steeply it climbs, in degrees. */
    public float pitch(float partial) {
        return Mth.lerp(partial, pitchO, pitch);
    }

    /** How far it leans to its right, in degrees. */
    public float bank(float partial) {
        return Mth.lerp(partial, bankO, bank);
    }

    public float sleep(float partial) {
        return Mth.lerp(partial, sleepO, sleep);
    }

    public float watch(float partial) {
        return Mth.lerp(partial, watchO, watch);
    }

    /** What it did last (one of {@link Crow}'s events), and how many ticks ago. */
    public byte act() {
        return act;
    }

    public float since(float age) {
        return age - actAt;
    }
}
