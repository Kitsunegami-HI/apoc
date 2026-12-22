package dev.apoc.raid.nest;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Where a nest's veins go. The ways over the surfaces round its core are searched, nearest first, each a little longer or
 * shorter than it is by chance, so that no two nests run alike ({@link #search}, a part at a time). Then the veins are
 * laid along them ({@link #lay}): thick about the core, and beyond that in strands, each the shortest way back from
 * somewhere far off or from a door, so every vein hangs together with the core.
 *
 * <p>A vein lies in a cell of air, on the faces round it that would hold a painting. The way goes on through what
 * leaves room for it (a door, a chair, a window's bars), where no vein is put, and across one cell of open air at a time,
 * which is how it gets round a corner; not over open ground, and not through a wall.
 */
public final class Growth {
    /** What a cell is, by {@link Space#cell}: its low six bits are its own sides that are whole, by {@link Direction#ordinal}. */
    public static final int OPEN = 1 << 6, AIR = 1 << 7, DOOR = 1 << 8, BARE = 1 << 9;

    /** The world as the search sees it. */
    public interface Space {
        /**
         * What is at {@code pos}: its whole sides, and of {@link #OPEN} (there is room in it), {@link #AIR} (a vein may be put
         * in it), {@link #DOOR} (it is part of a door: the way goes on through, whatever its sides) and {@link #BARE} (no
         * vein is to be on it: something that is worked, or has things in it).
         */
        int cell(BlockPos pos);

        /** The one block the door at {@code pos} goes by. */
        long door(BlockPos pos);
    }

    /** A vein: where, and on which sides of that cell (bits by {@link Direction#ordinal}). */
    public record Vein(long pos, int faces) {}

    /** A door a strand comes to: the block it goes by, and how far the way there is. */
    public record Door(long pos, float cost) {}

    /** What a nest is to look like. */
    public record Shape(int most, float thick, int strands, double doors) {}

    private record Step(long pos, float cost) {}

    private static final Direction[] SIDES = Direction.values();
    /** How much longer than it is a step may count, by chance; and a step over open air. */
    private static final float ROUGH = 2.2f, GAP = 2.5f;
    /** How many times as far as over floors it lies thick over walls and ceilings. */
    private static final float HIGH = 1.8f;
    /** Cells beyond this many are not searched, however far the reach. */
    private static final int MOST_SEARCHED = 60_000;

    private final Space space;
    private final BlockPos root;
    private final int reach, up;
    private final long seed;
    private final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
    private final Long2FloatOpenHashMap costs = new Long2FloatOpenHashMap();
    private final Long2LongOpenHashMap from = new Long2LongOpenHashMap();
    private final PriorityQueue<Step> open = new PriorityQueue<>(Comparator.comparingDouble(Step::cost));
    /** Those reached for good, nearest first. */
    private final LongLinkedOpenHashSet reached = new LongLinkedOpenHashSet();
    /** The doors come to, by the block each goes by, and the cell the way first came to them in. */
    private final Long2LongOpenHashMap doors = new Long2LongOpenHashMap();

    /**
     * @param root  the cell the core stands in
     * @param reach how far from it, each way across, and half as far up and down
     */
    public Growth(Space space, BlockPos root, int reach, long seed) {
        this.space = space;
        this.root = root.immutable();
        this.reach = reach;
        this.up = Math.max(4, reach / 2);
        this.seed = seed;
        cells.defaultReturnValue(-1);
        costs.defaultReturnValue(Float.MAX_VALUE);
        costs.put(root.asLong(), 0);
        open.add(new Step(root.asLong(), 0));
    }

    private int cell(BlockPos pos) {
        long key = pos.asLong();
        int known = cells.get(key);
        if (known >= 0) return known;
        int cell = space.cell(pos);
        cells.put(key, cell);
        return cell;
    }

    /** The sides of the cell at {@code pos} a vein in it may be on. */
    private int faces(BlockPos pos) {
        int faces = 0;
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction d : SIDES) {
            int there = cell(beside.setWithOffset(pos, d));
            if ((there & (BARE | DOOR)) == 0 && (there >> d.getOpposite().ordinal() & 1) != 0) faces |= 1 << d.ordinal();
        }
        return faces;
    }

    private boolean within(BlockPos pos) {
        return Math.abs(pos.getX() - root.getX()) <= reach && Math.abs(pos.getZ() - root.getZ()) <= reach && Math.abs(pos.getY() - root.getY()) <= up;
    }

    /** Searches {@code most} cells on: whether that was all. */
    public boolean search(int most) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), to = new BlockPos.MutableBlockPos();
        for (int done = 0; done < most; ) {
            Step step = open.poll();
            if (step == null || reached.size() >= MOST_SEARCHED) return true;
            if (!reached.add(step.pos())) continue;
            done++;
            at.set(step.pos());
            int here = cell(at);
            boolean door = (here & DOOR) != 0;
            if (door) doors.putIfAbsent(space.door(at), step.pos());
            boolean held = door || faces(at) != 0;
            for (Direction d : SIDES) {
                to.setWithOffset(at, d);
                long key = to.asLong();
                if (!within(to) || reached.contains(key)) continue;
                int there = cell(to);
                boolean through = (there & DOOR) != 0;
                if ((there & OPEN) == 0 && !through) continue;
                // Not through the whole side of either (a floor of slabs); a door is no hindrance.
                if (!through && (there >> d.getOpposite().ordinal() & 1) != 0 || !door && (here >> d.ordinal() & 1) != 0) continue;
                boolean holds = through || faces(to) != 0;
                if (!held && !holds) continue;
                float cost = step.cost() + 1 + ROUGH * chance(key, 1) + (holds ? 0 : GAP);
                if (cost >= costs.get(key)) continue;
                costs.put(key, cost);
                from.put(key, step.pos());
                open.add(new Step(key, cost));
            }
        }
        return false;
    }

    /** What the search found laid out: the veins, the nearest first, and the doors they hold. */
    public record Plan(List<Vein> veins, List<Door> doors) {}

    /** Lays the veins, the search over. */
    public Plan lay(Shape shape) {
        RandomSource random = RandomSource.create(seed);
        LongArrayList places = new LongArrayList();
        float far = 1;
        for (long pos : reached) {
            if ((cells.get(pos) & AIR) == 0 || faces(BlockPos.of(pos)) == 0) continue;
            places.add(pos);
            far = Math.max(far, costs.get(pos));
        }
        // Where the strands go: doors, the nearer the likelier, and places far off and far from each other.
        List<Door> held = new ArrayList<>();
        LongArrayList ends = new LongArrayList();
        for (long door : doors.keySet().longStream().sorted().toArray()) {
            float cost = costs.get(doors.get(door));
            if (random.nextDouble() >= shape.doors() * (1.25 - 0.5 * cost / far)) continue;
            held.add(new Door(door, cost));
            ends.add(doors.get(door));
        }
        int own = 0;
        while (own < shape.strands() && !places.isEmpty()) {
            long best = Long.MIN_VALUE;
            double apart = -1;
            for (int i = 0; i < 16; i++) {
                long pos = places.getLong(random.nextInt(places.size()));
                if (i % 4 != 0 && !wall(pos)) continue; // most run out over the walls
                double nearest = costs.get(pos);
                for (long end : ends) nearest = Math.min(nearest, Math.sqrt(BlockPos.of(end).distSqr(BlockPos.of(pos))));
                if (nearest > apart) {
                    apart = nearest;
                    best = pos;
                }
            }
            ends.add(best);
            own++;
        }
        LongLinkedOpenHashSet strand = new LongLinkedOpenHashSet();
        for (long end : ends) {
            for (long pos = end; pos != root.asLong() && strand.add(pos); ) pos = from.get(pos);
        }
        // The strands first, for each is to hang together; then what thickens them, and the mass about the core.
        LongOpenHashSet taken = new LongOpenHashSet();
        LongArrayList chosen = new LongArrayList();
        for (long pos : places) {
            if (chosen.size() < shape.most() && strand.contains(pos) && taken.add(pos)) chosen.add(pos);
        }
        for (long pos : places) {
            if (chosen.size() >= shape.most()) break;
            if (taken.contains(pos)) continue;
            // Over walls and ceilings it spreads further than over floors, which are left with ways between.
            boolean high = wall(pos);
            float cost = costs.get(pos), thick = high ? shape.thick() * HIGH : shape.thick();
            boolean mass = cost <= thick && blot(pos) > 0.62f * cost / thick;
            boolean beside = !mass && beside(pos, strand) && chance(pos, 3) < (high ? 0.6f : 0.35f) * (1 - 0.8f * cost / far);
            if ((mass || beside) && taken.add(pos)) chosen.add(pos);
        }
        chosen.sort((a, b) -> Float.compare(costs.get(a), costs.get(b)));
        List<Vein> veins = new ArrayList<>(chosen.size());
        for (long pos : chosen) veins.add(new Vein(pos, on(pos, strand.contains(pos), costs.get(pos) <= shape.thick())));
        held.sort(Comparator.comparingDouble(Door::cost));
        return new Plan(veins, held);
    }

    /** Whether there is a wall or a ceiling for a vein in this cell. */
    private boolean wall(long pos) {
        return (faces(BlockPos.of(pos)) & ~(1 << Direction.DOWN.ordinal())) != 0;
    }

    private boolean beside(long pos, LongLinkedOpenHashSet strand) {
        for (Direction d : SIDES) if (strand.contains(BlockPos.offset(pos, d))) return true;
        return false;
    }

    /** The sides a vein in this cell is on: about the core most there are, along a strand few, but never none. */
    private int on(long pos, boolean strand, boolean thick) {
        int all = faces(BlockPos.of(pos)), on = 0;
        float each = thick ? 0.85f : strand ? 0.5f : 0.3f;
        for (Direction d : SIDES) if ((all >> d.ordinal() & 1) != 0 && chance(pos, 7 + d.ordinal()) < each) on |= 1 << d.ordinal();
        if (on != 0) return on;
        // One of them, as the cell it came from has it if it can: a strand runs on along the wall it is on.
        int before = from.containsKey(pos) ? faces(BlockPos.of(from.get(pos))) & all : 0;
        return Integer.lowestOneBit(before != 0 ? before : all);
    }

    /** By chance, 0–1, the same each time for the same cell. */
    private float chance(long pos, int which) {
        long z = seed ^ pos * 0x9E3779B97F4A7C15L ^ which * 0xD1B54A32D192ED03L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 40) / (float) (1 << 24);
    }

    /** The same, but alike in cells near each other: blots about three cells wide. */
    private float blot(long pos) {
        int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
        int cx = Math.floorDiv(x, 3), cy = Math.floorDiv(y, 3), cz = Math.floorDiv(z, 3);
        float tx = Math.floorMod(x, 3) / 3f, ty = Math.floorMod(y, 3) / 3f, tz = Math.floorMod(z, 3) / 3f, sum = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
            float w = (dx == 0 ? 1 - tx : tx) * (dy == 0 ? 1 - ty : ty) * (dz == 0 ? 1 - tz : tz);
            sum += w * chance(BlockPos.asLong(cx + dx, cy + dy, cz + dz), 5);
        }
        return Mth.clamp(sum, 0, 1);
    }
}
