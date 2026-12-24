package dev.apoc.land.place;

import dev.apoc.land.look.Patches;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The land as it is once a place is built in it, told by how high it was before: at the edges of its buildings, on its ways, and
 * round both as it is made to meet them. So a chunk knows of the next one what it does not see yet.
 *
 * @param bank    how far round its buildings the land is shaped
 * @param heralds the small things some way off that belong to it
 * @param dice    what of its ways is worn away goes by this
 */
public record Contour(Rims rims, int bank, List<Track.Walked> ways, List<BoundingBox> heralds, long dice) {
    public static final int NONE = Integer.MIN_VALUE;

    /** The highest block of a dry column that was {@code was} high; {@link #NONE} in a building where nobody says it. */
    public int top(int x, int z, int was) {
        int y = rims.shaped(x, z, bank, was);
        if (rims.holds(x, z)) return y;
        for (BoundingBox its : heralds) if (its.intersects(x, z, x, z)) return NONE;
        for (Track.Walked way : ways) y = way.shaped(x, z, y);
        return y;
    }

    /** Whether one of its ways has a hand in the column: it lies there, or the land beside it is made to meet it. */
    boolean trodden(int x, int z) {
        return !rims.holds(x, z) && ways.stream().anyMatch(w -> w.reaches(x, z));
    }

    /** What of a way lies there; null if none does, or it is worn away: that is so in patches, not stone by stone. */
    public BlockState on(int x, int z) {
        if (rims.holds(x, z)) return null;
        float roll = 0.6f * Patches.waves(dice, x, z, 5) + 0.4f * Patches.roll(Patches.dice(dice, x, 89, z), 0);
        for (Track.Walked way : ways) {
            BlockState its = way.on(x, z, roll);
            if (its != null) return its;
        }
        return null;
    }

    /** The stair of one of its ways that is the top of the land there; null if none is. */
    public BlockState stair(int x, int z) {
        if (rims.holds(x, z)) return null;
        for (Track.Walked way : ways) {
            BlockState its = way.stair(x, z);
            if (its != null) return its;
        }
        return null;
    }

    /** Whether the edge of one of its ways is no more than {@code by} blocks off the middle of a column. */
    public boolean near(int x, int z, double by) {
        return ways.stream().anyMatch(w -> w.near(x, z, by));
    }

    /** Whether one is to see over what grows there: right beside one of them, or who walks on it loses it; and round a stone that is to be read. */
    public boolean seen(int x, int z) {
        return near(x, z, 1) || ways.stream().flatMap(w -> w.stops().stream()).anyMatch(s -> !s.what().count().isEmpty() && Math.abs(s.x() - x) <= 1 && Math.abs(s.z() - z) <= 1);
    }

    /** Whether something there would be in the way of who walks on one of them. */
    public boolean blocks(int x, int y, int z) {
        for (Track.Walked way : ways) {
            int ground = way.height(x, z, 0.5);
            if (ground != NONE && y > ground && y <= ground + 3) return true;
        }
        return false;
    }

    /** Whether any of it lies across {@code box}. */
    static boolean across(List<Track.Walked> ways, BoundingBox box) {
        return ways.stream().flatMap(w -> w.boxes().stream()).anyMatch(b -> Plan.across(b, box));
    }
}
