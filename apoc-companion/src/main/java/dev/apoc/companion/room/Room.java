package dev.apoc.companion.room;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/**
 * A room behind a door as {@link RoomFill} found it: the floor one can stand on in it, its extent, its other openings and
 * the cover in it; or, past the fill's cap, a hall (only so much of it known). Where the squad goes in to: the corners
 * along the door's wall either side, and a spot straight ahead, off the door's line ({@link #corner}, {@link #ahead}).
 *
 * @param door      the door's lower cell (a hole's, for a wall blown in)
 * @param out       the way out of it through the door: toward the squad's side
 * @param seed      the cell just inside the door the fill began from
 * @param cells     the feet cells in it ({@link BlockPos#asLong})
 * @param hall      whether it went past the cap: a hall, not a room
 * @param openings  its other doors and gaps
 * @param cover     blocks in it to get behind (a block one high, a pillar)
 */
public record Room(BlockPos door, Direction out, BlockPos seed, LongSet cells, boolean hall, List<Opening> openings, List<BlockPos> cover) {
    /** How far along the door's wall one goes in a hall at most; and straight in (blocks). */
    public static final int HALL_ALONG = 4, HALL_AHEAD = 3;
    /** How far along the door's wall a corner is looked for in a room at most. */
    static final int ALONG_MOST = 16;

    /**
     * Another way into it: a door ({@code door}), or a gap in a wall.
     *
     * @param pos  the door's lower cell, or the gap's feet cell
     * @param way  the way out of the room through it
     */
    public record Opening(BlockPos pos, boolean door, Direction way) {}

    public Room {
        cells = new LongOpenHashSet(cells);
    }

    public int size() {
        return cells.size();
    }

    /** Whether one standing with feet in {@code feet} is in it (on a slab or a step, the cell above counts too). */
    public boolean contains(BlockPos feet) {
        return cells.contains(feet.asLong()) || cells.contains(BlockPos.asLong(feet.getX(), feet.getY() + 1, feet.getZ()));
    }

    public boolean contains(int x, int y, int z) {
        return cells.contains(BlockPos.asLong(x, y, z));
    }

    /** The way along the door's wall that is {@code side} (+1: clockwise of {@link #out}, -1: the other). */
    public Direction along(int side) {
        return side > 0 ? out.getClockWise() : out.getCounterClockWise();
    }

    /** The way into it from the door. */
    public Direction in() {
        return out.getOpposite();
    }

    /** Its extent: the box round its cells, feet to head. Empty for none. */
    public @Nullable AABB box() {
        if (cells.isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (long c : cells) {
            int x = BlockPos.getX(c), y = BlockPos.getY(c), z = BlockPos.getZ(c);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
        }
        return new AABB(x0, y0, z0, x1 + 1, y1 + 2, z1 + 1);
    }

    /**
     * The corner along the door's wall on {@code side}: as far along the row just inside the wall as the room goes (in a
     * hall, {@link #HALL_ALONG} at most); null when the room does not go that way at all (the door is in its corner).
     */
    public @Nullable BlockPos corner(int side) {
        Direction a = along(side);
        int most = hall ? HALL_ALONG : ALONG_MOST;
        BlockPos at = seed, last = null;
        for (int k = 1; k <= most; k++) {
            BlockPos next = near(at.relative(a));
            if (next == null) break;
            at = next;
            last = at;
        }
        return last;
    }

    /**
     * Where one covering straight ahead stands: in from the door half the room's depth (at least one, at most three; in a
     * hall, {@link #HALL_AHEAD}), and one off the door's line on {@code side} if the room goes there, else on it.
     */
    public BlockPos ahead(int side) {
        Direction in = in();
        int deep = 0;
        BlockPos at = seed;
        for (int k = 1; k <= ALONG_MOST; k++) {
            BlockPos next = near(at.relative(in));
            if (next == null) break;
            at = next;
            deep = k;
        }
        int want = hall ? Math.min(HALL_AHEAD, deep) : Math.max(Math.min(1, deep), Math.min(3, (deep + 1) / 2));
        BlockPos on = seed;
        for (int k = 0; k < want; k++) {
            BlockPos next = near(on.relative(in));
            if (next == null) break;
            on = next;
        }
        BlockPos off = near(on.relative(along(side)));
        return off != null ? off : on;
    }

    /** The cell just inside the door on {@code side}; the seed itself when the room does not go that way. */
    public BlockPos byDoor(int side) {
        BlockPos next = near(seed.relative(along(side)));
        return next != null ? next : seed;
    }

    /** {@code p}, or the cell above or below it, whichever is in the room; null for none. */
    private @Nullable BlockPos near(BlockPos p) {
        if (contains(p.getX(), p.getY(), p.getZ())) return p;
        if (contains(p.getX(), p.getY() + 1, p.getZ())) return p.above();
        if (contains(p.getX(), p.getY() - 1, p.getZ())) return p.below();
        return null;
    }
}
