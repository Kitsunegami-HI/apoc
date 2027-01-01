package dev.apoc.mobs.horde;

import java.util.BitSet;
import net.minecraft.util.Mth;

/**
 * Where about its middle those of a {@link HordeSea} can have come to on foot: from all round, up a step at a time and down a
 * few blocks. So none of them stands in a yard with a wall round it, on a roof or in a room: they press against the wall from
 * outside, and what is inside are real ones, that came over it or through it. Further off than {@link #OUT} nobody asks.
 */
public final class Footing {
    public static final int OUT = 48, ACROSS = 2 * OUT + 1;
    private static final float UP = 1.3F, DOWN = 6;
    /** One beside which the land falls away by this much within three blocks, or eight, is on top of something, and nobody starts from there. */
    private static final float ATOP = 2.5F, WELL_ATOP = 6;

    private final int x, z;
    private final BitSet reached = new BitSet(ACROSS * ACROSS);

    public interface Heights {
        /** The height one stands at there; NaN where that is not known. */
        float at(int x, int z);
    }

    /** About the block {@code x}, {@code z}. */
    public Footing(int x, int z, Heights heights) {
        this.x = x - OUT;
        this.z = z - OUT;
        float[] h = new float[ACROSS * ACROSS];
        for (int i = 0; i < h.length; i++) h[i] = heights.at(this.x + i % ACROSS, this.z + i / ACROSS);
        int[] open = new int[h.length];
        int n = 0;
        for (int k = 0; k < ACROSS; k++) for (int i : new int[] {k, (ACROSS - 1) * ACROSS + k, k * ACROSS, k * ACROSS + ACROSS - 1}) {
            if (reached.get(i) || Float.isNaN(h[i]) || atop(h, i)) continue;
            reached.set(i);
            open[n++] = i;
        }
        for (int k = 0; k < n; k++) {
            int i = open[k], cx = i % ACROSS, cz = i / ACROSS;
            for (int way = 0; way < 4; way++) {
                int tx = cx + (way == 0 ? 1 : way == 1 ? -1 : 0), tz = cz + (way == 2 ? 1 : way == 3 ? -1 : 0), to = tz * ACROSS + tx;
                if (tx < 0 || tz < 0 || tx >= ACROSS || tz >= ACROSS || reached.get(to)) continue;
                float rise = h[to] - h[i];
                if (!(rise <= UP && rise >= -DOWN)) continue;
                reached.set(to);
                open[n++] = to;
            }
        }
    }

    private static boolean atop(float[] h, int i) {
        int cx = i % ACROSS, cz = i / ACROSS;
        for (int far : new int[] {3, 8}) for (int dx = -far; dx <= far; dx += far) for (int dz = -far; dz <= far; dz += far) {
            int tx = Mth.clamp(cx + dx, 0, ACROSS - 1), tz = Mth.clamp(cz + dz, 0, ACROSS - 1);
            if (h[i] - h[tz * ACROSS + tx] > (far == 3 ? ATOP : WELL_ATOP)) return true;
        }
        return false;
    }

    /** Whether it is near enough to have been looked at. */
    public boolean looked(double x, double z) {
        int cx = Mth.floor(x) - this.x, cz = Mth.floor(z) - this.z;
        return cx >= 0 && cz >= 0 && cx < ACROSS && cz < ACROSS;
    }

    public boolean has(double x, double z) {
        int cx = Mth.floor(x) - this.x, cz = Mth.floor(z) - this.z;
        return cx < 0 || cz < 0 || cx >= ACROSS || cz >= ACROSS || reached.get(cz * ACROSS + cx);
    }
}
