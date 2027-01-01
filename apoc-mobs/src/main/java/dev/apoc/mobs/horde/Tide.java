package dev.apoc.mobs.horde;

import net.minecraft.util.Mth;

/**
 * Where each of a {@link HordeSea} is, out of thousands: reckoned from a seed, the time and how many are gone, the same on
 * both sides, so that nothing about any one of them is ever sent. They come in from the horizon and press in on the middle,
 * all about it or from a part of the way round: thickest where they meet the real ones at whoever they are after, thinner the
 * further back, with no gap anywhere, and the last of them still on their way as far as the eye reaches. As the first of
 * them go, all move up.
 */
public final class Tide {
    /** How near the middle the first of them stand, in blocks, more or less, for nearer they are real; and the nearest that any of them comes to a player. */
    public static final float FRONT = 7.5F, CLOSEST = 5;
    /**
     * So many stand in each block further out, for each radian of the way round: as many on every ring, so that each row
     * behind is as full to look at as the one before it.
     */
    private static final float ROW = 12;
    /** How far off their places they stray, in blocks. */
    private static final float STRAY = 2.5F;
    /** The share of them that are still on their way for as long as there are others, and how far behind those at most, in blocks: most of them not very far, so that it thins out and nowhere ends. */
    private static final float BEHIND = 0.35F, FAR_BEHIND = 130;
    /** From how much further out than its place each of them comes in, in blocks. */
    private static final float NEAREST = 70, FURTHEST = 130;
    /** In blocks a second, near the origin. */
    public static final float PACE = 1.7F;
    /** How far one in the press shoves forward, in blocks, and what share of the time it takes; the rest it is shoved back. */
    private static final float SHOVE = 1.5F, SHOVING = 0.3F;

    public enum Gait { STAND, WALK, RUN }

    /** One of them, reused by a whole pass. */
    public static final class One {
        /** From the middle, east and south. */
        public float x, z;
        /** The way it faces, as an entity's. In degrees. */
        public float yaw;
        /** Where it is in its step, 0 to 1. */
        public float step;
        public Gait gait = Gait.STAND;

        /** Makes way for somebody at {@code px}, {@code pz} from the middle: none of them is nearer to a player than {@link #CLOSEST}. */
        public void makeWay(double px, double pz) {
            double dx = x - px, dz = z - pz, d = dx * dx + dz * dz;
            if (d >= CLOSEST * CLOSEST) return;
            d = Math.sqrt(d);
            if (d < 0.01) {
                dx = d = 1;
                dz = 0;
            }
            x = (float) (px + dx / d * CLOSEST);
            z = (float) (pz + dz / d * CLOSEST);
        }
    }

    private final int seed;
    private final float side, arc, pace;

    /**
     * @param side which way from the middle they come, in radians
     * @param arc  how much of the way round they take up, in radians: 2 pi for all about it
     * @param pace in blocks a second
     */
    public Tide(int seed, float side, float arc, float pace) {
        this.seed = seed;
        this.side = side;
        this.arc = arc;
        this.pace = pace;
    }

    /**
     * Where the {@code i}th is, by its own two looks at chance.
     *
     * @param age  seconds since it set out
     * @param time seconds by the world's clock: their front is no circle, and pours forward here as it falls back there
     * @param gone how many are gone: so far has each moved up
     * @param away seconds since they were called back; 0 while they are not
     */
    public void place(int i, float age, float time, float gone, float away, One out) {
        int h = hash(seed, i), g = hash(h, 77);
        float a = unit(h), b = unit(h >>> 11 ^ g << 7), c = unit(g), d = unit(g >>> 9 ^ h << 5);
        float angle = side + (a - 0.5F) * arc, one = angle * 3 + time * 0.13F + (seed & 63), other = angle * 8 - time * 0.21F + (seed >> 6 & 63);
        float front = FRONT + 1.5F * Mth.sin(one) + Mth.sin(other);
        // By chance each is further back than its turn, or nearer, by up to two thirds: so there is no last row.
        float place = front + Math.max(0, i - gone) / (arc * ROW) * (0.3F + 1.4F * b) + c * STRAY;
        // One that has still a way to go comes on a little as others fall, and is never where it was going.
        float straggles = (g >>> 20 & 255) / 255F;
        if (straggles < BEHIND) place += FAR_BEHIND * d * c;
        float speed = pace * (0.85F + 0.3F * c), togo = Mth.lerp(d, NEAREST, FURTHEST) - speed * age;
        // In the press each shoves forward, quickly, and is shoved back again, slowly.
        float shove = Mth.frac(time * (0.13F + 0.09F * c) + a * 11);
        boolean shoving = shove < SHOVING;
        float r = place + Math.max(0, togo) + away * speed;
        if (togo <= 0 && away == 0) r -= SHOVE * smooth(shoving ? shove / SHOVING : (1 - shove) / (1 - SHOVING));
        r = Math.max(r, CLOSEST);
        out.gait = togo > 0 || away > 0 ? pace > 3 ? Gait.RUN : Gait.WALK : shoving ? Gait.WALK : Gait.STAND;
        // Nobody keeps to a straight line, and nobody stands quite still.
        float sway = Mth.sin(age * (0.5F + 0.4F * c) + a * 40) * (togo > 0 ? 0.6F : 0.3F);
        float cos = Mth.cos(angle), sin = Mth.sin(angle);
        out.x = cos * r - sin * sway;
        out.z = sin * r + cos * sway;
        float facing = (float) (Mth.atan2(-out.z, -out.x) * Mth.RAD_TO_DEG) - 90 + sway * 20;
        out.yaw = away > 0 ? facing + 180 : facing;
        out.step = Mth.frac(switch (out.gait) {
            case RUN -> age * speed * 0.36F;
            case WALK -> age * (togo > 0 ? speed * 0.42F : 0.7F);
            case STAND -> age * 0.25F;
        } + c * 7);
    }

    private static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    /** More bits of chance about the {@code i}th, for how it looks. */
    public int look(int i) {
        return hash(seed ^ 0x5bd1, i) >>> 8;
    }

    public float arc() {
        return arc;
    }

    private static float unit(int h) {
        return (h & 0xffff) / 65536F;
    }

    private static int hash(int a, int b) {
        int h = a * 0x9E3779B9 + b * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0xC2B2AE35;
        h ^= h >>> 13;
        h *= 0x27D4EB2F;
        return h ^ h >>> 16;
    }
}
