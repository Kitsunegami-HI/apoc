package dev.apoc.land.place;

import dev.apoc.land.look.Patches;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The power lines that cross the country: rows of masts straight along x and along z, a mast every {@link #APART} blocks in
 * the middle of a chunk, or a chunk on or back where it cannot stand in its own. Each mast is a structure of its own ({@link PylonStructure}) and works out from the seed and the
 * noise of the land where the others of its row are, how they are and which its ropes go to; so it does not matter which is
 * made first.
 *
 * <p>They give way to all that is in the {@link Plan} and to the {@link Railway}, and of two rows that cross that along z to that along x. Many threads
 * ask at once: nothing is worked out inside a map.
 */
public final class PowerLines {
    /** From mast to mast, and from row to row, in blocks; and how many masts in a row are there together or not at all. */
    static final int APART = 48, ROWS = 768, STRETCH = 12;
    private static final float THERE = 0.55f;
    /** Where a mast is tried, in blocks along its row from its own place: so a steep bank or a pond does not break the row. */
    private static final int[] TRIED = {0, 16, -16};
    /** What is kept off, in blocks: the middle of a region, by the whole row; a town; a building or a place; a place in sight; by a mast along z a row along x, whose masts may have fallen that way; and by a rope whatever is under it. */
    static final int CAMP = 60;
    private static final int TOWN = 48, BUILDING = 4, IN_SIGHT = 64, CROSSING = 32, UNDER = 3;
    /** So far round a building the game itself fits the land to it, before anything is built: a mast stands on that as it is. A building that says more heaps its earth up later, over the feet of a mast. */
    private static final int FITTED = 12;
    /** Within so many blocks of its mast a rope has come down that the next one let go of, from and to. */
    private static final int NEAR = 16, FAR = 42;
    /** A row keeps so many chunks off the borders of its strip: so two are never side by side. */
    private static final int EDGE = 8;
    /** How uneven the ground under a mast may be, under one in the water, and under one that fell. */
    private static final int UNEVEN = 4, UNEVEN_WET = 2, UNEVEN_FALLEN = 3;
    /** How many bodies a mast has; how high its base is, each body, and a head over the ground if all is even; and over how many to each side it is evened out. */
    private static final int LEAST = 1, MOST = 4, BASE = 8, BODY = 4, HEAD = BASE + 10, EVENED = 2;
    /** How deep a rope hangs for each block between its masts: 4 from one to the next, 8 over one that is missing. And how far it goes at most: no chunk further off sees it. */
    private static final double SAG = 1 / 12.0;
    private static final int LONGEST = 112;
    /** How many are broken, in pairs; and of all how many have lost their head, and how many fell. The rest of the broken are a base alone. */
    private static final float BROKEN = 0.28f, HEADLESS = 0.10f, FALLEN = 0.12f;

    private static final Map<RandomState, PowerLines> LINES = new ConcurrentHashMap<>();

    public enum State { WHOLE, HEADLESS, FALLEN, BASE }

    /** Where a mast may be: the {@code i}th of a row that runs {@code along} that axis. */
    public record Slot(Direction.Axis along, int row, int i) {
        Slot on(int by) {
            return new Slot(along, row, i + by);
        }

        private long dice(long seed, int of, int i) {
            return Patches.dice(along == Direction.Axis.X ? seed : ~seed, row, of, i);
        }
    }

    /**
     * A mast where it stands.
     *
     * @param foot   the middle of its foot, in the lowest cell that is its own
     * @param bodies how many there are between its base and its head
     * @param lean   whither it fell, if it did
     * @param wet    whether it stands in water
     */
    public record Mast(Slot slot, BlockPos foot, int bodies, State state, Direction lean, boolean wet) {
        /** Which way its row goes on. */
        public Direction way() {
            return slot.along == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        }

        /** How high the lowest cell of its head is. */
        public int head() {
            return foot.getY() + BASE + BODY * bodies;
        }
    }

    private final Plan plan;
    /** The plan's own: so what one asked of the land the other knows. */
    private final Source source;
    private final Map<Slot, Optional<Mast>> masts = new ConcurrentHashMap<>(), nexts = new ConcurrentHashMap<>();

    private PowerLines(Plan plan) {
        this.plan = plan;
        this.source = plan.source();
    }

    public static PowerLines of(ServerLevel level) {
        return of(Plan.of(level));
    }

    static PowerLines of(Structure.GenerationContext context) {
        return of(Plan.of(context));
    }

    private static PowerLines of(Plan plan) {
        PowerLines its = LINES.get(plan.source().noise());
        // A test may have changed the plan.
        if (its == null || its.plan != plan) LINES.put(plan.source().noise(), its = new PowerLines(plan));
        return its;
    }

    /** As a level goes. */
    public static void drop(ServerLevel level) {
        LINES.remove(level.getChunkSource().randomState());
    }

    /** As a server stops. */
    public static void dropAll() {
        LINES.clear();
    }

    /** How far a row keeps off the middle of a region that is so wide: in a small one no chunk is further off than half of it. */
    static int off(int region) {
        return Math.min(CAMP, region / 2 - 16);
    }

    /** Where across the land a row runs: in the middle of a chunk, off the middles of all regions, and past the masts of the rows that cross it. */
    static int line(long seed, Direction.Axis along, int row, int region) {
        for (int n = 0; ; n++) {
            int chunk = ROWS / 16 * row + EDGE + (int) (Patches.roll(new Slot(along, row, 0).dice(seed, 89, n), 0) * (ROWS / 16 - 2 * EDGE)), at = 16 * chunk + 8;
            if (chunk % (APART / 16) != 0 && Math.abs(Math.floorMod(at, region) - region / 2) >= off(region)) return at;
        }
    }

    private int line(Direction.Axis along, int row) {
        return line(source.seed(), along, row, RegionPos.sizeBlocks());
    }

    /** The mast in that chunk, if there is one. */
    public Optional<Mast> at(ChunkPos chunk) {
        for (Direction.Axis along : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            int on = along == Direction.Axis.X ? chunk.x : chunk.z, across = along == Direction.Axis.X ? chunk.z : chunk.x, row = Math.floorDiv(across, ROWS / 16);
            if (line(along, row) != 16 * across + 8) continue;
            // The one that has its own place there or beside.
            Optional<Mast> its = mast(new Slot(along, row, Math.floorDiv(on + 1, APART / 16))).filter(m -> new ChunkPos(m.foot).equals(chunk));
            if (its.isPresent()) return its;
        }
        return Optional.empty();
    }

    /** All that have the middle of their foot within {@code apart} blocks of {@code box}, across. */
    public List<Mast> near(BoundingBox box, int apart) {
        List<Mast> all = new ArrayList<>();
        BoundingBox wide = Plan.around(box, apart);
        for (Direction.Axis along : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            boolean x = along == Direction.Axis.X;
            int first = x ? wide.minX() : wide.minZ(), last = x ? wide.maxX() : wide.maxZ(), low = x ? wide.minZ() : wide.minX(), high = x ? wide.maxZ() : wide.maxX();
            for (int row = Math.floorDiv(low, ROWS); row <= Math.floorDiv(high, ROWS); row++) {
                if (line(along, row) < low || line(along, row) > high) continue;
                for (int i = Math.floorDiv(first, APART) - 1; i <= Math.floorDiv(last, APART) + 1; i++) mast(new Slot(along, row, i)).filter(m -> Plan.across(new BoundingBox(m.foot), wide)).ifPresent(all::add);
            }
        }
        return all;
    }

    public Optional<Mast> mast(Slot slot) {
        Optional<Mast> its = masts.get(slot);
        return its != null ? its : keep(masts, slot, find(slot));
    }

    /** The one its ropes go on to: the next, or that after it where between them there is none. None if they are torn, as they are where the other one is broken. */
    public Optional<Mast> next(Mast from) {
        Optional<Mast> its = nexts.get(from.slot);
        return its != null ? its : keep(nexts, from.slot, from.state != State.WHOLE ? Optional.empty() : mast(from.slot.on(1)).or(() -> mast(from.slot.on(2))).filter(to -> to.state == State.WHOLE && open(from, to)));
    }

    /** Whether the ropes of the one before it come to it. */
    public boolean held(Mast its) {
        return mast(its.slot.on(-1)).or(() -> mast(its.slot.on(-2))).flatMap(this::next).filter(its::equals).isPresent();
    }

    /** How deep the ropes hang between the two. */
    static double sag(Mast from, Mast to) {
        return SAG * (cells(from, to) + 1);
    }

    /** How many blocks of rope there are between the middles of the two. */
    static int cells(Mast from, Mast to) {
        return to.foot.get(to.slot.along) - from.foot.get(from.slot.along) - 1;
    }

    private static Optional<Mast> keep(Map<Slot, Optional<Mast>> in, Slot slot, Optional<Mast> its) {
        Optional<Mast> first = in.putIfAbsent(slot, its);
        return first == null ? its : first;
    }

    private BlockPos middle(Slot slot) {
        int on = APART * slot.i + 8, line = line(slot.along, slot.row);
        return slot.along == Direction.Axis.X ? new BlockPos(on, 0, line) : new BlockPos(line, 0, on);
    }

    private Optional<Mast> find(Slot slot) {
        if (Patches.roll(slot.dice(source.seed(), 97, Math.floorDiv(slot.i, STRETCH)), 0) >= THERE) return Optional.empty();
        try (Ground ground = Ground.of(source)) {
            for (int by : TRIED) {
                BlockPos middle = middle(slot).relative(slot.along, by);
                BoundingBox foot = new BoundingBox(middle).inflatedBy(3, 0, 3);
                Under under = Under.of(ground, foot, 2);
                if (under.deep > 1 || under.uneven() > (under.deep > 0 ? UNEVEN_WET : UNEVEN) || slot.along == Direction.Axis.Z && Math.abs(line(Direction.Axis.X, Math.floorDiv(middle.getZ(), ROWS)) - middle.getZ()) < CROSSING || !free(foot)) continue;
                return Optional.of(stand(slot, middle, ground, under));
            }
        }
        return Optional.empty();
    }

    private Mast stand(Slot slot, BlockPos middle, Ground ground, Under under) {
        long pair = slot.dice(source.seed(), 101, Math.floorDiv(slot.i, 2));
        float roll = Patches.roll(slot.dice(source.seed(), 103, slot.i), 0) * BROKEN;
        State state = Patches.roll(pair, 0) >= BROKEN ? State.WHOLE : roll < HEADLESS ? State.HEADLESS : roll < HEADLESS + FALLEN ? State.FALLEN : State.BASE;
        Direction lean = slot.along == Direction.Axis.X ? Patches.roll(pair, 1) < 0.5f ? Direction.NORTH : Direction.SOUTH : Patches.roll(pair, 1) < 0.5f ? Direction.WEST : Direction.EAST;
        if (state == State.FALLEN) {
            BoundingBox all = MastPart.fallen(middle, lean.getOpposite(), 0).getBoundingBox();
            Under its = Under.of(ground, all, 4);
            if (its.uneven() > UNEVEN_FALLEN || its.deep > 1 || !free(all)) state = State.BASE;
        }
        float even = 0;
        for (int i = -EVENED; i <= EVENED; i++) {
            BlockPos at = middle(slot.on(i));
            even += ground.surface(at.getX(), at.getZ()) / (2f * EVENED + 1);
        }
        int y = under.deep > 0 ? under.low() : under.middle(), bodies = state == State.BASE || state == State.FALLEN ? 0 : Math.clamp(Math.round((even + HEAD - y - BASE) / BODY), LEAST, MOST);
        return new Mast(slot, middle.atY(y + 1), bodies, state, lean, under.deep > 0);
    }

    /** How the ground is under something: its heights, the lowest first, and how deep the water on it. */
    private record Under(int[] heights, int deep) {
        static Under of(Ground ground, BoundingBox box, int step) {
            int n = 0, deep = 0;
            int[] all = new int[(box.getXSpan() / step + 2) * (box.getZSpan() / step + 2)];
            for (int x = box.minX(); ; x = Math.min(x + step, box.maxX())) {
                for (int z = box.minZ(); ; z = Math.min(z + step, box.maxZ())) {
                    all[n] = ground.floor(x, z);
                    deep = Math.max(deep, ground.surface(x, z) - all[n++]);
                    if (z == box.maxZ()) break;
                }
                if (x == box.maxX()) break;
            }
            int[] heights = Arrays.copyOf(all, n);
            Arrays.sort(heights);
            return new Under(heights, deep);
        }

        int low() {
            return heights[0];
        }

        int middle() {
            return heights[heights.length / 2];
        }

        int uneven() {
            return heights[heights.length - 1] - heights[0];
        }
    }

    /** Whether nobody else is there or near, nor the land he heaps up or cuts away, and it does not stand in the picture of a place. */
    private boolean free(BoundingBox box) {
        return plan.free(box, TOWN) && Railway.of(plan).near(box, BUILDING).isEmpty() && !plan.sited().nearer(box, b -> b.bank() > FITTED ? b.bank() + BUILDING : BUILDING)
                && plan.near(box, IN_SIGHT).stream().noneMatch(p -> Plan.across(Plan.around(p.box(), p.site().bank() + BUILDING), box) || p.taken().stream().anyMatch(b -> Plan.across(Plan.around(b, BUILDING), box)))
                && !seen(box);
    }

    /** Whether it would be in the picture of a place. */
    private boolean seen(BoundingBox box) {
        return plan.near(box, IN_SIGHT).stream().flatMap(p -> p.views().stream()).anyMatch(v -> v.meets(box, IN_SIGHT));
    }

    /** Whether ropes can hang between the two: nowhere too steep, over no highway or line that is there before them, through nobody's picture, and well over the ground and all that is built. */
    private boolean open(Mast from, Mast to) {
        int cells = cells(from, to);
        if (cells >= LONGEST) return false;
        int[] rope = Rope.curve(cells, to.head() - from.head(), sag(from, to));
        Direction way = from.way();
        BlockPos first = from.foot.atY(0).relative(way), last = to.foot.atY(0).relative(way, -1);
        BoundingBox box = BoundingBox.fromCorners(first.relative(way.getClockWise(), -4), last.relative(way.getClockWise(), 4));
        if (rope == null || !bare(box, from.slot.along)) return false;
        try (Ground ground = Ground.of(source)) {
            // The lowest of them hang from the ends of the lower arms.
            for (int i = 1; i <= cells; i += 4) for (int side = -4; side <= 4; side += 4) {
                BlockPos at = first.relative(way, i - 1).relative(way.getClockWise(), side);
                if (lowest(from, rope, i - 1, i) < ground.surface(at.getX(), at.getZ()) + 1 + UNDER) return false;
            }
        }
        for (Sited.Building b : plan.sited().near(box, UNDER)) if (lowest(from, rope, b.box()) < b.box().maxY() + 1 + UNDER) return false;
        for (Plan.Placed p : plan.near(box, UNDER)) if (lowest(from, rope, p.box()) < top(p) + UNDER) return false;
        for (Railway.Section s : Railway.of(plan).near(box, UNDER)) if (lowest(from, rope, s.box()) < s.box().maxY() + 1 + UNDER) return false;
        return true;
    }

    /** How a rope lies whose other end came down with a broken mast on that side: from a clamp to the ground some way on, its heights as {@link Rope} has them; null where there is no room for it. */
    int[] dropped(Mast from, BlockPos clamp, Direction side) {
        try (Ground ground = Ground.of(source)) {
            return dropped(from, clamp, side, ground);
        }
    }

    private int[] dropped(Mast from, BlockPos clamp, Direction side, Ground ground) {
        BlockPos first = clamp.relative(side);
        for (int cells = NEAR; cells <= FAR; cells += 2) {
            BlockPos end = first.relative(side, cells - 1);
            int high = clamp.getY() - ground.surface(end.getX(), end.getZ()) - 1;
            // It is flat where it meets the ground: half of one that hangs between two ends.
            int[] rope = high <= 0 ? null : Rope.curve(2 * cells, 0, high);
            if (rope == null) continue;
            int on = 1;
            for (BlockPos at = first; on <= cells && clamp.getY() * Rope.EIGHTHS + rope[on] >= (ground.surface(at.getX(), at.getZ()) + 1) * Rope.EIGHTHS; at = at.relative(side)) on++;
            BoundingBox box = BoundingBox.fromCorners(first, end);
            return on <= NEAR / 2 || !bare(box, from.slot.along) || !plan.sited().near(box, UNDER).isEmpty() || !plan.near(box, UNDER).isEmpty() || !Railway.of(plan).near(box, UNDER).isEmpty() ? null : Arrays.copyOf(rope, on);
        }
        return null;
    }

    /** Whether there is no highway, no other row and nobody's picture where ropes along that axis would be. Nor a town: masts keep so far off those that none has room between two. */
    private boolean bare(BoundingBox box, Direction.Axis along) {
        return !TownQuery.get().touchesRoad(source.generator(), box) && (along == Direction.Axis.X || !crossed(box)) && !seen(box);
    }

    /** How low the lowest rope hangs over {@code box}, some blocks round it too. */
    private static double lowest(Mast from, int[] rope, BoundingBox box) {
        boolean x = from.slot.along == Direction.Axis.X;
        int start = x ? from.foot.getX() + 1 : from.foot.getZ() + 1;
        return lowest(from, rope, (x ? box.minX() : box.minZ()) - UNDER - start, (x ? box.maxX() : box.maxZ()) + UNDER + 1 - start);
    }

    private static double lowest(Mast from, int[] rope, int begin, int end) {
        int low = Integer.MAX_VALUE;
        for (int i = Mth.clamp(begin, 0, rope.length - 1); i <= Mth.clamp(end, 0, rope.length - 1); i++) low = Math.min(low, rope[i]);
        return from.head() + low / (double) Rope.EIGHTHS;
    }

    /** The height of the first cell over the highest part of a place. */
    private int top(Plan.Placed placed) {
        int top = Integer.MIN_VALUE;
        int[] drawn = placed.drawn(), seats = placed.site().seats();
        for (int i = 0; i < drawn.length; i++) {
            Place.Part part = placed.place().parts().get(i);
            if (seats[i] == Sites.OUT || part.templates().isEmpty()) continue;
            top = Math.max(top, seats[i] + part.at().getY() - part.ground() + 1 + source.templates().get(part.templates().get(drawn[i]).id()).map(t -> t.getSize().getY()).orElse(0));
        }
        return top;
    }

    /** Whether a row along x has a mast on either side of {@code box}, in which one along z has its ropes: these would go through each other. */
    private boolean crossed(BoundingBox box) {
        for (int row = Math.floorDiv(box.minZ(), ROWS); row <= Math.floorDiv(box.maxZ(), ROWS); row++) {
            int line = line(Direction.Axis.X, row);
            Slot slot = new Slot(Direction.Axis.X, row, Math.floorDiv(box.minX() + 4 - 8, APART));
            if (line >= box.minZ() - 5 && line <= box.maxZ() + 5 && mast(slot).or(() -> mast(slot.on(1))).isPresent()) return true;
        }
        return false;
    }
}
