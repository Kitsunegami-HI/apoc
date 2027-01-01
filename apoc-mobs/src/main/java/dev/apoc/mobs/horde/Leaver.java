package dev.apoc.mobs.horde;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * One of a {@link HordeSea} that is on its way: it turns round and walks off, by the way they came as long as it can be seen
 * close by ({@link Footing}), then away from where the horde was, round whatever it meets, until it is under the horizon.
 * Client and server each walk it by themselves, from the same start and by the same steps; a hand's breadth between them does
 * not matter.
 */
public final class Leaver {
    /** So far from where the horde was it begins to sink under the horizon, in blocks, give or take; and over how many it does. */
    public static final float FAR = 150, SINKS = 20;
    private static final float PACE = 2.3F, TURNS = 170;
    /** How far to one side of straight away each goes at most, in degrees. */
    private static final float ASTRAY = 28;
    /** What it gets up without going round, in blocks; for how long it goes round things far off before it goes through them, in seconds. */
    private static final float STEP = 1.3F, PATIENCE = 25;

    /** How high it is to stand there; NaN where that is not known. */
    public interface Ground {
        float at(double x, double z);
    }

    /** Its number in the sea, or one below 0 for one that was real. */
    public final int id;
    public final ResourceLocation kind;
    public final @Nullable ResourceLocation strain;
    private final double fromX, fromZ;
    private final float pace, astray, waits, far;
    public double x, z, xOld, zOld;
    /** How high it stands; NaN until that is known. */
    public float y, yOld;
    public float yaw, yawOld, step, speed;
    private float age, rounding;
    private boolean round;

    /**
     * @param fromX where the horde's middle is: it goes away from there
     * @param yaw   the way it faces as it turns
     */
    public Leaver(int id, ResourceLocation kind, @Nullable ResourceLocation strain, double x, float y, double z, float yaw, float step, double fromX, double fromZ) {
        this.id = id;
        this.kind = kind;
        this.strain = strain;
        this.fromX = fromX;
        this.fromZ = fromZ;
        xOld = this.x = x;
        yOld = this.y = y;
        zOld = this.z = z;
        yawOld = this.yaw = yaw;
        this.step = step;
        int h = id * 0x9E3779B9;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        pace = PACE * (0.8F + 0.4F * (h & 255) / 255F);
        astray = ASTRAY * ((h >> 8 & 255) / 127.5F - 1);
        waits = 0.8F * (h >> 16 & 255) / 255F;
        // Who stands that far out already goes on a little before it is under.
        float there = (float) Math.sqrt((x - fromX) * (x - fromX) + (z - fromZ) * (z - fromZ)), last = (h >>> 24) / 255F;
        far = Math.max(FAR + 40 * (last - 0.5F), there + 8 + 20 * last);
    }

    /** Goes on for so many seconds, a fifth of one at most. */
    public void go(@Nullable Footing footing, Ground ground, float seconds) {
        xOld = x;
        yOld = y;
        zOld = z;
        yawOld = yaw;
        age += seconds;
        if (age < waits) return;
        double ax = x - fromX, az = z - fromZ;
        float away = (float) (Mth.atan2(az, ax) * Mth.RAD_TO_DEG) - 90 + astray;
        // Straight away, until something stands there: from then on round everything, as they came.
        boolean near = footing != null && footing.looked(x, z);
        if (near && !round) round = !footing.clear(x, z, away);
        float way = near ? round ? footing.out(x, z) : away : round(ground, away, seconds);
        if (Float.isNaN(way)) way = away;
        float off = Mth.wrapDegrees(way - yaw);
        yaw += Mth.clamp(off, -TURNS * seconds, TURNS * seconds);
        // It does not walk sideways: first it turns.
        float turned = Mth.clamp(1.4F - Math.abs(off) / 70, 0.15F, 1);
        speed = Mth.lerp(Math.min(1, seconds * 4), speed, pace * turned);
        float r = yaw * Mth.DEG_TO_RAD;
        double toX = x - Mth.sin(r) * speed * seconds, toZ = z + Mth.cos(r) * speed * seconds;
        // Along a wall, not into it; but whoever is within one comes out again.
        boolean walls = !near && rounding <= PATIENCE && !wall(ground, x, z);
        if (!walls || !wall(ground, toX, z)) x = toX;
        if (!walls || !wall(ground, x, toZ)) z = toZ;
        step = Mth.frac(step + speed * seconds * 0.42F);
        float h = ground.at(x, z);
        if (Float.isNaN(y)) yOld = y = h;
        // Up by steps, down as it may be, a roof's edge too; within something too high for it, it stays as it is.
        else if (h <= y + STEP) y += Mth.clamp(h - y, -10 * seconds, 7 * seconds);
    }

    /** Away, or along what stands there, always to the same side of it, until it can go on. */
    private float round(Ground ground, float away, float seconds) {
        if (rounding > PATIENCE) return away;
        if (free(ground, away)) {
            rounding = Math.max(0, rounding - seconds / 2);
            return away;
        }
        rounding += seconds;
        int side = (id & 1) == 0 ? 30 : -30;
        for (int k = 1; k <= 5; k++) if (free(ground, away + k * side)) return away + k * side;
        return away;
    }

    private boolean wall(Ground ground, double x, double z) {
        return ground.at(x, z) > y + STEP;
    }

    private boolean free(Ground ground, float way) {
        float r = way * Mth.DEG_TO_RAD, dx = -Mth.sin(r), dz = Mth.cos(r), from = y;
        for (float far = 0.8F; far < 2.5F; far += 0.8F) {
            float h = ground.at(x + dx * far, z + dz * far);
            if (Float.isNaN(h)) return true;
            if (h > from + STEP) return false;
            from = h;
        }
        return true;
    }

    /** How much of it is under the horizon, 0 to 1: then it is gone. */
    public float sunk() {
        double ax = x - fromX, az = z - fromZ;
        return Mth.clamp((float) (Math.sqrt(ax * ax + az * az) - far) / SINKS, 0, 1);
    }

    public boolean gone() {
        return sunk() >= 1;
    }

    /** Somebody stands where it goes: it goes round them. */
    public void makeWay(double px, double pz) {
        double dx = x - px, dz = z - pz, d = Math.sqrt(dx * dx + dz * dz);
        if (d >= 1.2 || d < 0.01) return;
        x = px + dx / d * 1.2;
        z = pz + dz / d * 1.2;
    }
}
