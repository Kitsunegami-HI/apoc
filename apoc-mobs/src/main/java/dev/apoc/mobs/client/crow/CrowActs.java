package dev.apoc.mobs.client.crow;

import net.minecraft.util.Mth;

/**
 * What a crow does with itself, as poses out of the time alone: no state is kept, so an entity and a bird of the flock
 * use the same. Times are in ticks and may be fractions; {@code seed} tells one bird from another.
 */
public final class CrowActs {
    private CrowActs() {}

    /** How long one caw takes with its bow, in ticks, and from the beginning of one to the next in a row of them. */
    public static final float CAW = 11, EVERY = 15;
    /** How long it wipes its bill, and how long it ruffles its feathers. */
    public static final float WIPE = 26, RUFFLE = 30;
    /** Wing beats: radians a tick. A crow rows along at some four beats a second, slower than any small bird. */
    public static final float BEAT = Mth.TWO_PI * 4.1F / 20;

    /** {@link CrowPose#walk} for each block it walks, so that the feet do not slide; a hop takes it a third of a block. */
    public static final float STEPS = 18.5F;

    /** Standing with nothing to look at: never quite still. The head goes in quick steps and holds between them. */
    public static CrowPose standing(int seed, float time) {
        float yaw = jerky(seed, time, 17, 0) * 62;
        float pitch = jerky(seed, time, 23, 1) * 20 + 4;
        // Now and then it looks at something with one eye.
        float tilt = jerky(seed, time, 29, 2);
        tilt = Math.abs(tilt) > 0.55F ? tilt * 34 : tilt * 6;
        return CrowPose.STANDING.withHead(yaw, pitch, tilt).withBreath(time * 0.16F + seed);
    }

    /** Looking at something: the bill towards it (degrees, relative to the body), or one eye when it is near ahead. */
    public static CrowPose watching(int seed, float time, float yaw, float pitch) {
        // It cannot see well straight ahead: it turns the head aside by steps, this eye and then the other.
        float aside = jerky(seed, time, 31, 3);
        aside = Math.signum(aside) * (24 + 22 * Math.abs(aside));
        float tilt = jerky(seed, time, 19, 4) * 26;
        return CrowPose.STANDING.withHead(Mth.clamp(yaw + aside, -115, 115), pitch * 0.8F, tilt).withBreath(time * 0.16F + seed);
    }

    /** One caw, {@code t} ticks after it began: it draws itself up, throws itself forward, bill wide, and comes back. */
    public static CrowPose caw(CrowPose p, float t) {
        if (t < 0 || t > CAW) return p;
        float bow = pulse(t, 0.5F, 3.2F, 6.5F, CAW), open = pulse(t, 0.8F, 2, 6, 8.5F);
        return new CrowPose(p.walk(), p.headYaw() * (1 - bow), Mth.lerp(bow, p.headPitch() - 10 * pulse(t, 0, 0.8F, 1, 2.5F), -4),
                p.headTilt() * (1 - bow), p.wing(), p.fold() - 0.05F * bow, p.glide(), Math.max(p.tail(), 0.35F * bow), open,
                Math.max(p.crouch(), 0.75F * bow), Math.max(p.puff(), 0.45F * bow), p.breath());
    }

    /** {@code count} caws in a row, a bow with each: one every {@link #EVERY} ticks. */
    public static CrowPose calls(CrowPose p, float t, int count) {
        int k = Mth.floor(t / EVERY);
        return k < 0 || k >= count ? p : caw(p, t - k * EVERY);
    }

    /** Wipes its bill on what it stands on, one side and the other. */
    public static CrowPose wipe(CrowPose p, float t) {
        if (t < 0 || t > WIPE) return p;
        float down = pulse(t, 0, 4, WIPE - 5, WIPE), rub = Mth.sin(t * 1.15F);
        return p.withHead(Mth.lerp(down, p.headYaw(), 30 * rub), Mth.lerp(down, p.headPitch(), 62), Mth.lerp(down, p.headTilt(), 38 * rub))
                .withCrouch(Math.max(p.crouch(), 0.7F * down));
    }

    /** Fluffs itself up and shakes, then lays the feathers down again. */
    public static CrowPose ruffle(CrowPose p, float t) {
        if (t < 0 || t > RUFFLE) return p;
        float up = pulse(t, 0, 5, 16, RUFFLE), shake = pulse(t, 5, 7, 14, 17) * Mth.sin(t * 2.6F);
        return new CrowPose(p.walk(), p.headYaw() * (1 - up) + 16 * shake, Mth.lerp(up, p.headPitch(), 12), p.headTilt() * (1 - up) + 22 * shake,
                t * 2.2F, p.fold() - 0.1F * up - 0.05F * Math.abs(shake), p.glide(), Math.max(p.tail(), 0.5F * up), p.beak(), p.crouch(),
                Math.max(p.puff(), up), p.breath());
    }

    /** Beating along. */
    public static CrowPose flying(float wing, float headYaw, float headPitch) {
        return new CrowPose(0, headYaw, headPitch, 0, wing, 0, 0, 0.1F, 0, 0, 0, 0);
    }

    /** Sailing: {@code t} only stirs the wings a little. */
    public static CrowPose gliding(int seed, float t, float headYaw, float headPitch) {
        return new CrowPose(0, headYaw, headPitch, 0, t * 0.3F + seed, 0, 0.93F, 0.35F, 0, 0, 0, 0);
    }

    /** Coming in: wings back, tail wide, the feet out in front. */
    public static CrowPose landing(float wing, float headPitch) {
        return new CrowPose(0, 0, headPitch, 0, wing, 0, 0.25F, 1, 0, 0, 0, 0);
    }

    /**
     * -1 to 1 in steps: holds one value for about {@code hold} ticks (some longer, some shorter), then is at the next
     * within a tick and a half.
     */
    static float jerky(int seed, float time, float hold, int which) {
        int cell = Mth.floor(time / hold);
        float turn = (cell + 0.75F * (chance(seed, cell, which + 40) + 1) / 2) * hold;
        if (time < turn) {
            cell--;
            turn = (cell + 0.75F * (chance(seed, cell, which + 40) + 1) / 2) * hold;
        }
        float s = Mth.clamp((time - turn) / 1.6F, 0, 1);
        return Mth.lerp(s * s * (3 - 2 * s), chance(seed, cell - 1, which), chance(seed, cell, which));
    }

    private static float chance(int seed, int cell, int which) {
        long x = seed * 0x9E3779B97F4A7C15L + cell * 0xC2B2AE3D27D4EB4FL + which * 0x165667B19E3779F9L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return ((x ^ (x >>> 31)) & 0xFFFFFF) / (float) 0x7FFFFF - 1;
    }

    /** Up from {@code a} to {@code b}, held to {@code c}, down again to {@code d}. */
    private static float pulse(float t, float a, float b, float c, float d) {
        float x = t < b ? Mth.clamp((t - a) / (b - a), 0, 1) : 1 - Mth.clamp((t - c) / (d - c), 0, 1);
        return x * x * (3 - 2 * x);
    }
}
