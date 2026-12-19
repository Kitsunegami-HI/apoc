package dev.apoc.companion.room;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Finds the room behind a door (the squad AI plan, 七: 认出房间): a flood fill of the floor one can stand on, from the cell
 * just inside the door, a cell at a time from a queue (never recursive), and only so many cells a call, so it can be
 * spread over ticks ({@link #step}).
 * <ul>
 *   <li>A cell is in the room when feet and head are free and there is a floor under it. From one it goes to the four
 *   beside it on the level, up onto a step (a slab, stairs), and down one where the floor drops a block.</li>
 *   <li>The door it came in by is never gone back through, even once it is blown away.</li>
 *   <li>Another door, trapdoor or gate, and a gap one block wide in a wall (open on both sides, not the inside of a
 *   corridor), are openings: noted, not gone through. A wider gap is gone through: what lies beyond is the room too.</li>
 *   <li>Past {@link #CAP} cells it stops: the room is a hall ({@link Room#hall}), too big to clear, and only a limited
 *   push goes in.</li>
 * </ul>
 * Also noted: cover in it (a block one high, or a pillar with the room on both sides).
 */
public final class RoomFill {
    /** The most cells a room has; past it, a hall. */
    public static final int CAP = 1500;
    private static final Direction[] FLAT = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private final Cells cells;
    private final BlockPos door;
    private final Direction out;
    private final int cap;
    private final LongOpenHashSet room = new LongOpenHashSet();
    private final LongOpenHashSet seen = new LongOpenHashSet();
    private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
    private final Set<Long> blocked = new java.util.HashSet<>();
    private final Set<Room.Opening> openings = new LinkedHashSet<>();
    private final Set<BlockPos> cover = new LinkedHashSet<>();
    private boolean hall, done;
    private int processed;
    private final BlockPos seed;

    /**
     * @param door  the door's lower cell (or, for a hole in a wall, the hole's)
     * @param out   the way out of the room through it: toward the side the squad stands on
     * @param extra cells the fill must not enter besides the door's two (a hole's)
     */
    public RoomFill(Cells cells, BlockPos door, Direction out, int cap, List<BlockPos> extra) {
        this.cells = cells;
        this.door = door.immutable();
        this.out = out;
        this.cap = cap;
        blocked.add(door.asLong());
        blocked.add(door.above().asLong());
        for (BlockPos p : extra) blocked.add(p.asLong());
        BlockPos in = door.relative(out.getOpposite());
        // Through a thick wall (a hole two deep), the first cell one can stand in.
        for (int i = 0; i < 3 && !standable(in.getX(), in.getY(), in.getZ()); i++) {
            BlockPos down = in.below();
            if (standable(down.getX(), down.getY(), down.getZ())) {
                in = down;
                break;
            }
            in = in.relative(out.getOpposite());
        }
        this.seed = in.immutable();
        if (standable(seed.getX(), seed.getY(), seed.getZ())) {
            seen.add(seed.asLong());
            queue.enqueue(seed.asLong());
        }
    }

    public RoomFill(Cells cells, BlockPos door, Direction out) {
        this(cells, door, out, CAP, List.of());
    }

    /** Goes on for at most {@code budget} cells; whether it is done. */
    public boolean step(int budget) {
        while (!done && budget-- > 0) {
            if (queue.isEmpty() || room.size() >= cap) {
                hall = !queue.isEmpty();
                done = true;
                break;
            }
            long at = queue.dequeueLong();
            processed++;
            room.add(at);
            int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at);
            for (Direction d : FLAT) visit(x, y, z, d);
        }
        if (!done && queue.isEmpty()) done = true;
        return done;
    }

    /** Runs it to the end at once (for tests and small rooms). */
    public Room run() {
        while (!step(Integer.MAX_VALUE)) {
            // keep going
        }
        return result();
    }

    public boolean done() {
        return done;
    }

    /** How many cells it has gone through so far. */
    public int processed() {
        return processed;
    }

    /** The room as found; only once {@link #done}. */
    public Room result() {
        return new Room(door, out, seed, room, hall, List.copyOf(openings), List.copyOf(cover));
    }

    private void visit(int x, int y, int z, Direction d) {
        int nx = x + d.getStepX(), nz = z + d.getStepZ();
        if (!cells.loaded(nx, y, nz)) return;
        if (blocked.contains(BlockPos.asLong(nx, y, nz)) || blocked.contains(BlockPos.asLong(nx, y + 1, nz))) return;
        Cells.Kind feet = cells.at(nx, y, nz), head = cells.at(nx, y + 1, nz);
        if (feet == Cells.Kind.DOOR || head == Cells.Kind.DOOR) {
            BlockPos base = feet == Cells.Kind.DOOR ? new BlockPos(nx, y, nz) : new BlockPos(nx, y + 1, nz);
            if (cells.at(base.getX(), base.getY() - 1, base.getZ()) == Cells.Kind.DOOR) base = base.below();
            openings.add(new Room.Opening(base, true, d));
            return;
        }
        int ny;
        if (standable(nx, y, nz)) {
            ny = y;
        } else if (feet == Cells.Kind.STEP && free(nx, y + 1, nz) && free(nx, y + 2, nz) && free(x, y + 2, z)) {
            ny = y + 1; // up onto the step
        } else if (feet == Cells.Kind.OPEN && head == Cells.Kind.OPEN && standable(nx, y - 1, nz)) {
            ny = y - 1; // down where the floor drops
        } else {
            if (feet != Cells.Kind.OPEN && head == Cells.Kind.OPEN && feet != Cells.Kind.STEP) cover.add(new BlockPos(nx, y, nz));
            else if (feet == Cells.Kind.SOLID && pillar(nx, y, nz, d)) cover.add(new BlockPos(nx, y, nz));
            return;
        }
        long next = BlockPos.asLong(nx, ny, nz);
        if (seen.contains(next)) return;
        // A gap one wide in a wall, going on, from a cell that is not itself in such a gap (not the inside of a corridor).
        if (gap(nx, ny, nz, d) && !gap(x, y, z, d)) {
            seen.add(next);
            openings.add(new Room.Opening(new BlockPos(nx, ny, nz), false, d));
            return;
        }
        seen.add(next);
        queue.enqueue(next);
    }

    /** Whether one can stand at feet x, y, z: feet and head free, a floor (or a step) under the feet. */
    private boolean standable(int x, int y, int z) {
        if (!free(x, y, z) || !free(x, y + 1, z)) return false;
        Cells.Kind below = cells.at(x, y - 1, z);
        return below == Cells.Kind.SOLID || below == Cells.Kind.STEP;
    }

    private boolean free(int x, int y, int z) {
        return cells.at(x, y, z) == Cells.Kind.OPEN;
    }

    /** Whether feet x, y, z, gone into going {@code d}, is walled on both sides across {@code d} (feet and head) and open on beyond. */
    private boolean gap(int x, int y, int z, Direction d) {
        Direction a = d.getClockWise(), b = d.getCounterClockWise();
        int bx = x + d.getStepX(), bz = z + d.getStepZ();
        return walled(x + a.getStepX(), y, z + a.getStepZ()) && walled(x + b.getStepX(), y, z + b.getStepZ())
                && cells.at(bx, y, bz) != Cells.Kind.SOLID && cells.at(bx, y + 1, bz) == Cells.Kind.OPEN;
    }

    private boolean walled(int x, int y, int z) {
        // The door it came in by is wall to it, blown away or not.
        if (blocked.contains(BlockPos.asLong(x, y, z))) return true;
        Cells.Kind feet = cells.at(x, y, z), head = cells.at(x, y + 1, z);
        return (feet == Cells.Kind.SOLID || feet == Cells.Kind.DOOR) && (head == Cells.Kind.SOLID || head == Cells.Kind.DOOR);
    }

    /** Whether the solid block at x, y, z, met going {@code d}, stands free: open to either side of it across {@code d}. */
    private boolean pillar(int x, int y, int z, Direction d) {
        Direction a = d.getClockWise(), b = d.getCounterClockWise();
        return free(x + a.getStepX(), y, z + a.getStepZ()) && free(x + b.getStepX(), y, z + b.getStepZ());
    }
}
