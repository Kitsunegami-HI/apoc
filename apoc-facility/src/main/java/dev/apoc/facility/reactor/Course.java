package dev.apoc.facility.reactor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.radiation.Flare;
import dev.apoc.lib.service.RegionQuery;
import net.minecraft.util.Mth;

/**
 * How far a reactor has gone, each step by the game time it came or is to come, {@link #NEVER} if it is none: the same to the server, whose
 * dose goes by it, and to the clients, whose light and sound do.
 *
 * @param flares it flares once, there and then, whatever its clock says
 * @param stays  from then on it does not fall again
 * @param omen   it is going to blow up: from then on pipes, light and horns tell
 * @param due    and then it does
 * @param blown  it has
 */
public record Course(long flares, long stays, long omen, long due, long blown) {
    public static final long NEVER = -1;
    public static final Course QUIET = new Course(NEVER, NEVER, NEVER, NEVER, NEVER);

    /** Ticks: it is as bright as it gets so soon after a push, and so soon after the omen begins; how long the omen is by itself, and by hand. */
    static final int LEAPS = 20, SWELLS = 100;
    public static final int OMEN = 1200, HORN = 400;
    /** One blast of the horns begins so long after another. */
    public static final int BLASTS = 130;
    /** Between two knocks as the omen begins, and at its end. */
    private static final double SLOW = 13, FAST = 2.2;
    /** So early in the time between two refreshes it does not happen yet; and the last stretch is so long: ten minutes and thirty. */
    static final long EARLY = 12_000, LATE = 36_000;

    public static final Codec<Course> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.optionalFieldOf("flares", NEVER).forGetter(Course::flares),
            Codec.LONG.optionalFieldOf("stays", NEVER).forGetter(Course::stays),
            Codec.LONG.optionalFieldOf("omen", NEVER).forGetter(Course::omen),
            Codec.LONG.optionalFieldOf("due", NEVER).forGetter(Course::due),
            Codec.LONG.optionalFieldOf("blown", NEVER).forGetter(Course::blown)
    ).apply(i, Course::new));

    /** Which of the three stretches of the time between two refreshes it is, from 1; 0 for none, while all is new. */
    static int stretch(RegionQuery.Cycle cycle) {
        if (cycle.until() < LATE) return 3;
        if (cycle.since() >= cycle.until()) return 2;
        return cycle.since() >= EARLY ? 1 : 0;
    }

    public boolean gone() {
        return blown != NEVER;
    }

    /** Whether the omen is on at {@code time}. */
    public boolean omen(long time) {
        return omen != NEVER && time >= omen && !gone();
    }

    /** How bright it is at {@code time}, from quiet (0) to its brightest (1): by its clock or by what has been done to it, whichever is more. After the blast nothing of that is left. */
    public double share(long time, Flare flare) {
        if (gone()) return 0;
        double share = flare.share(time);
        if (flares != NEVER && time >= flares) {
            long t = time - flares - LEAPS;
            share = Math.max(share, t < 0 ? 1 + (double) t / LEAPS : t < flare.bright() ? 1 : flare.fall() == 0 ? 0 : 1 - (double) (t - flare.bright()) / flare.fall());
        }
        if (stays != NEVER && time >= stays) share = Math.max(share, Math.min(1, (double) (time - stays) / LEAPS));
        if (omen(time)) share = Math.max(share, Math.min(1, (double) (time - omen) / SWELLS));
        return Math.max(0, share);
    }

    /** How white its light has turned at {@code time}, 0 to 1: all through the omen, most of it at the end. */
    public double white(long time) {
        return omen(time) ? Mth.square(Mth.clamp((double) (time - omen) / Math.max(1, due - omen), 0, 1)) : 0;
    }

    /** Which knock of the omen there is at {@code time}, from 0; -1 for none. They come faster and faster, without a pause. */
    public int knock(long time) {
        if (!omen(time) || time >= due) return -1;
        int now = knocks(time - omen), before = knocks(time - omen - 1);
        return now > before ? now - 1 : -1;
    }

    /** How many there have been {@code t} ticks into it. */
    private int knocks(long t) {
        if (t < 0) return 0;
        double from = 1 / SLOW, to = 1 / FAST;
        return 1 + (int) (from * t + (to - from) * t * t / (2 * Math.max(1, due - omen)));
    }

    /** Whether the horns begin a blast at {@code time}; no more when there is no time left for one. */
    public boolean horn(long time) {
        return omen(time) && time < due - BLASTS / 3 && (time - omen) % BLASTS == 0;
    }
}
