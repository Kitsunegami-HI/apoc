package dev.apoc.mobs.horde;

import net.minecraft.util.Mth;

/**
 * Where each of a {@link HordeSea} is, out of thousands: reckoned from a seed, the time and how many are gone, the same on
 * both sides, so that nothing about any one of them is ever sent. They come in from the horizon to a ring (or a part of
 * one) about its middle and stand there as thick as people in a crowd, those after them behind, and behind those, thinner,
 * the ones still on their way, as far as the eye reaches; as the first of them go, all move up.
 */
public final class Tide {
    /** How near the middle the first of them stand, in blocks, more or less: nearer they are real. And the nearest that any of them comes. */
    public static final float FRONT = 42, CLOSEST = 28;
    /** How many stand on a square block, and how far off their places they stray, in blocks. */
    private static final float THICK = 0.5F, STRAY = 2.5F;
    /** The share of them that are still on their way for as long as there are others, and how far behind those, in blocks. */
    private static final float BEHIND = 0.4F, FAR_BEHIND = 110;
    /** From how much further out than its place each of them comes in, in blocks. */
    private static final float NEAREST = 70, FURTHEST = 130;
    /** In blocks a second, near the origin. */
    public static final float PACE = 1.7F;

    /** One of them, reused by a whole pass. */
    public static final class One {
        /** From the middle, east and south. */
        public float x, z;
        /** The way it faces, as an entity's. In degrees. */
        public float yaw;
        /** Where it is in its step, 0 to 1. */
        public float step;
        public boolean walking;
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
        float front = FRONT + 8 * Mth.sin(one) + 5 * Mth.sin(other), pours = 8 * 0.13F * Mth.cos(one) - 5 * 0.21F * Mth.cos(other);
        // As many on each square block whichever the ring, so the wider a ring, the more.
        float place = Mth.sqrt(front * front + 2 * Math.max(0, i - gone) / (arc * THICK)) + (b - 0.3F) * STRAY;
        // One that has still a way to go comes on a little as others fall, and is never where it was going.
        float straggles = (g >>> 20 & 255) / 255F;
        if (straggles < BEHIND) place += 6 + FAR_BEHIND * d * Mth.sqrt(c);
        float speed = pace * (0.85F + 0.3F * c), togo = Mth.lerp(d, NEAREST, FURTHEST) - speed * age;
        out.walking = togo > 0 || away > 0 || Math.abs(pours) > 0.5F;
        float r = place + Math.max(0, togo) + away * speed;
        // Nobody keeps to a straight line, and nobody stands quite still.
        float sway = Mth.sin(age * (0.5F + 0.4F * c) + a * 40) * (out.walking ? 0.6F : 0.25F);
        float cos = Mth.cos(angle), sin = Mth.sin(angle);
        out.x = cos * r - sin * sway;
        out.z = sin * r + cos * sway;
        float facing = (float) (Mth.atan2(-out.z, -out.x) * Mth.RAD_TO_DEG) - 90 + sway * 20;
        out.yaw = away > 0 ? facing + 180 : facing;
        out.step = Mth.frac((out.walking ? age * speed * 0.42F : age * 0.25F) + c * 7);
    }

    /** Two bits more of chance about the {@code i}th, for how it looks. */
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
