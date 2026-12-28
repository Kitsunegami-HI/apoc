package dev.apoc.facility.radiation;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * How a radiation source flares: {@code quiet} ticks at its own strength, {@code rise} rising, {@code bright} at
 * {@code strength}, {@code fall} falling, over and over. It goes by the level's game time, so that all that shows it keeps
 * time with the dose: light goes by {@link #share}, and sound by that, {@link #knock} and {@link #fades}.
 */
public record Flare(int quiet, int rise, int bright, int fall, double strength) {
    private static final int MOST = 1_000_000;

    /** For how many ticks before it rises the pipes knock. */
    public static final int WARNS = 160;
    /** The knocks, in ticks from the first: one, or two or three together, and less and less between them; and how hard each is. */
    private static final int[] KNOCKS = {0, 17, 22, 41, 57, 61, 66, 82, 96, 100, 112, 123, 127, 137, 146, 150, 157};
    private static final float[] HARD = {1, 0.7f, 0.95f, 0.8f, 0.9f, 0.55f, 1, 0.75f, 1, 0.6f, 0.85f, 0.95f, 0.6f, 0.9f, 0.8f, 0.55f, 1};

    /**
     * One of them.
     *
     * @param along how far along the pipes it is, from 0 to 1
     * @param hard  how hard, from 0 to 1
     */
    public record Knock(int which, double along, float hard) {}

    /** What {@code tag} says; the lengths it leaves out are 0. */
    static Flare of(CompoundTag tag, double strength) {
        return new Flare(ticks(tag, "quiet"), ticks(tag, "rise"), ticks(tag, "bright"), ticks(tag, "fall"), strength);
    }

    private static int ticks(CompoundTag tag, String name) {
        return Mth.clamp(tag.getInt(name), 0, MOST);
    }

    /** How long a round of it is, in ticks. */
    public int round() {
        return quiet + rise + bright + fall;
    }

    /** How far it is at {@code time} from quiet (0) to its brightest (1). */
    public double share(long time) {
        if (round() == 0) return 0;
        int t = Math.floorMod(time, round());
        if (t < quiet) return 0;
        if ((t -= quiet) < rise) return (double) t / rise;
        return (t -= rise) < bright ? 1 : 1 - (double) (t - bright) / fall;
    }

    /** The knock there is at {@code time}, if there is one: only while it is quiet, and only if it is going to rise. */
    public @Nullable Knock knock(long time) {
        if (round() == quiet) return null;
        int t = Math.floorMod(time, round());
        if (t >= quiet) return null;
        for (int i = 0; i < KNOCKS.length; i++) {
            if (t - (quiet - WARNS) == KNOCKS[i]) return new Knock(i, (double) KNOCKS[i] / KNOCKS[KNOCKS.length - 1], HARD[i]);
        }
        return null;
    }

    /** Whether it is at {@code time} that it begins to fall. */
    public boolean fades(long time) {
        double now = share(time);
        return share(time + 1) < now && share(time - 1) <= now;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("quiet", quiet);
        tag.putInt("rise", rise);
        tag.putInt("bright", bright);
        tag.putInt("fall", fall);
        tag.putDouble("strength", strength);
        return tag;
    }
}
