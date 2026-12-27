package dev.apoc.facility.radiation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/**
 * How a radiation source flares: {@code quiet} ticks at its own strength, {@code rise} rising, {@code bright} at
 * {@code strength}, {@code fall} falling, over and over. It goes by the level's game time, so that all that shows it keeps
 * time with the dose.
 */
public record Flare(int quiet, int rise, int bright, int fall, double strength) {
    private static final int MOST = 1_000_000;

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
