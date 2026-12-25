package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Patches;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The railways of the snow country: single tracks straight from west to east, one in every strip {@link #ROWS} blocks wide, as
 * far as the snow lies even enough; where it does not they run into a drift and are gone. For each {@link #STRETCH} sections of
 * {@link #SECTION} blocks the way through the strip is chosen where the land is evenest; one of them has a halt, one a road that
 * crosses, and in one the last train stands. Each section is a structure of its own ({@link RailwayStructure}) and works out
 * from the seed and the noise of the land what the others are; so it does not matter which is made first.
 *
 * <p>They give way to all that is in the {@link Plan}; the {@link PowerLines} do to them. Many threads ask at once: nothing is
 * worked out inside a map.
 */
public final class Railway {
    /** The land they run through. */
    public static final TagKey<Biome> THROUGH = TagKey.create(Registries.BIOME, ApocLand.id("railway"));
    /** How long a section is and how wide the strip of land that has one track, in blocks; and how many sections run in one line and share a halt, a crossing and a train. */
    public static final int SECTION = 64, ROWS = 640, STRETCH = 16;
    /** So far apart are the ways through a strip that are looked at, and so far off its borders: two lines are never side by side. */
    private static final int TRIED = 32, MARGIN = 64;
    /** How far the land beside it is made to meet it; how wide all is to each side of the middle of the track, and how far from there the level ground of a halt goes; and how long a road that crosses is to each side. */
    static final int BANK = 7, WIDE = 10, HALT = 9, ROAD = 24;
    /** How deep it is cut into the land and how high it goes over that, or over water, at most; what is lower than that much under it is bridged. */
    private static final int CUT = 7, OVER = 14, FILLED = 3;
    /** By how much it climbs or falls in a section, at most: a block at a time, and under a drift each time. */
    private static final int CLIMB = 4;
    /** How far to each side its height goes by the land, and how high it lies over the sea at least. */
    private static final int EVENED = 48, DRY = 2;
    /** What it keeps off, in blocks: the middle of a region, by the whole row; a town; a building, and one that says more; the picture of a place. */
    private static final int CAMP = 60, TOWN = 40, BUILDING = 4, FITTED = 12, IN_SIGHT = 64;
    /** How long the train is, and a platform; and how much level track each of them and a crossing want, and the poles beside it leave free. */
    static final int TRAIN = 20, PLATFORM = 14;
    private static final int FOR_TRAIN = 24, FOR_HALT = 26, FOR_ROAD = 12;
    /** How often the train stands at the halt. */
    private static final float AT_HALT = 0.4f;

    private static final Map<RandomState, Railway> RAILWAYS = new ConcurrentHashMap<>();

    public enum Kind { PLAIN, HALT, CROSSING }

    /** Where a section may be: the {@code i}th of a row. */
    public record Slot(int row, int i) {
        Slot on(int by) {
            return new Slot(row, i + by);
        }

        /** The one beside it, or further along: none beyond the end of their line. */
        Optional<Slot> along(int by) {
            return Math.floorDiv(i + by, STRETCH) == stretch() ? Optional.of(on(by)) : Optional.empty();
        }

        int stretch() {
            return Math.floorDiv(i, STRETCH);
        }

        /** Its first block, from the west. */
        int start() {
            return SECTION * i;
        }
    }

    /**
     * What the land alone makes of a section.
     *
     * @param line   where across the land the middle of the track runs, and {@code side} on which side of it a platform would be
     * @param high   how high the ground under it is at each of its blocks: it climbs and falls a block at a time, and never on a bridge
     * @param bridge at which of its blocks there is a bridge
     * @param low    how low the land is under its bridges, or its own ground if it has none
     * @param level  the longest stretch of it that is level and on the ground: its first block, counted from its start, and the one after its last
     */
    record Bed(Slot slot, int line, Direction side, int[] high, boolean[] bridge, int low, int[] level) {
        /** How high the ground under the track is there. */
        int height(int x) {
            return high[x - slot.start()];
        }

        boolean bridged(int x) {
            return bridge[x - slot.start()];
        }
    }

    /**
     * One as it is built.
     *
     * @param first  the first of its blocks where there is track, and {@code last} the last: no line ends on a bridge
     * @param middle where the platform or the road is, if it has one
     * @param train  the middle of the train; {@link Integer#MIN_VALUE} if none stands there
     * @param road   how high the road is, from {@link #ROAD} blocks north of the track to as many south of it; {@link Contour#NONE} where it is not
     */
    public record Section(Bed bed, int first, int last, Kind kind, int middle, int train, int[] road) {
        static final int NONE = Integer.MIN_VALUE;

        public Slot slot() {
            return bed.slot;
        }

        public int line() {
            return bed.line;
        }

        /** Whether the track goes through there. */
        public boolean laid(int x) {
            return x >= first && x <= last;
        }

        public boolean hasTrain() {
            return train != NONE;
        }

        public int height(int x) {
            return bed.height(x);
        }

        public boolean bridged(int x) {
            return bed.bridged(x);
        }

        /** How high its wires hang. */
        int wires() {
            return Math.max(bed.high[0], bed.high[SECTION - 1]) + POLE;
        }

        /** All that it takes of the land, from the foot of its bridges to the wires; without what the road that crosses it takes. */
        public BoundingBox box() {
            BoundingBox box = new BoundingBox(slot().start(), bed.low - 1, bed.line - WIDE, slot().start() + SECTION - 1, wires() + 1, bed.line + WIDE);
            return kind == Kind.HALT ? wider(box, bed.side) : box;
        }
    }

    /** With the land behind a halt that is made to meet it. */
    private static BoundingBox wider(BoundingBox box, Direction side) {
        int more = HALT + BANK - WIDE;
        return new BoundingBox(box.minX(), box.minY(), box.minZ() - (side == Direction.NORTH ? more : 0), box.maxX(), box.maxY(), box.maxZ() + (side == Direction.SOUTH ? more : 0));
    }

    /** How high over the ground of the track the wires hang from their poles. */
    static final int POLE = 6;

    private final Plan plan;
    private final Source source;
    private final Map<Slot, Optional<Bed>> beds = new ConcurrentHashMap<>();
    /** By where across and where along the land. */
    private final Map<Long, Integer> heights = new ConcurrentHashMap<>();
    /** By strip and stretch. */
    private final Map<Long, Integer> lines = new ConcurrentHashMap<>();
    private final Map<Slot, Optional<Section>> sections = new ConcurrentHashMap<>();

    private Railway(Plan plan) {
        this.plan = plan;
        this.source = plan.source();
    }

    public static Railway of(ServerLevel level) {
        return of(Plan.of(level));
    }

    static Railway of(Structure.GenerationContext context) {
        return of(Plan.of(context));
    }

    static Railway of(Plan plan) {
        Railway its = RAILWAYS.get(plan.source().noise());
        // A test may have changed the plan.
        if (its == null || its.plan != plan) RAILWAYS.put(plan.source().noise(), its = new Railway(plan));
        return its;
    }

    /** As a level goes. */
    public static void drop(ServerLevel level) {
        RAILWAYS.remove(level.getChunkSource().randomState());
    }

    /** As a server stops. */
    public static void dropAll() {
        RAILWAYS.clear();
    }

    private long dice(int row, int of, int i) {
        return Patches.dice(source.seed() ^ 0x5A17L, row, of, i);
    }

    /** Where across the land the track of a strip runs there: in the middle of a chunk, off the middles of all regions, where the most of it lies together through even snow. */
    int line(Slot slot) {
        long key = ChunkPos.asLong(slot.row, slot.stretch());
        Integer its = lines.get(key);
        return its != null ? its : keep(lines, key, choose(slot.row, slot.stretch()));
    }

    private int choose(int row, int stretch) {
        int region = RegionPos.sizeBlocks(), off = Math.min(CAMP, region / 2 - 16), best = 0, most = -1;
        long dice = dice(row, 89, stretch);
        try (Ground ground = Ground.of(source)) {
            for (int n = MARGIN / TRIED; n < (ROWS - MARGIN) / TRIED; n++) {
                int line = ROWS * row + TRIED * n + 16 * (int) (Patches.roll(dice, n % 4) * (TRIED / 16)) + 8;
                if (Math.abs(Math.floorMod(line, region) - region / 2) < off) continue;
                int all = 0, together = 0, before = ground.about(SECTION * STRETCH * stretch, line);
                for (int i = 0; i < STRETCH; i++) {
                    int start = SECTION * (STRETCH * stretch + i), end = ground.about(start + SECTION, line);
                    boolean even = Math.abs(end - before) <= CLIMB && Math.min(before, end) > ground.sea() && source.biome(start, line).is(THROUGH) && source.biome(start + SECTION / 2, line).is(THROUGH)
                            && clear(new BoundingBox(start, 0, line - WIDE, start + SECTION - 1, 0, line + WIDE));
                    together = even ? together + 1 : 0;
                    all += together;
                    before = end;
                }
                if (all <= most) continue;
                most = all;
                best = line;
            }
        }
        return best;
    }

    /** On which side of the track its platforms are, all along a row; the poles are on the other. */
    public Direction side(int row) {
        return Patches.roll(dice(row, 97, 0), 0) < 0.5f ? Direction.NORTH : Direction.SOUTH;
    }

    /** The section that begins in that chunk, if there is one: that is its middle one. */
    public Optional<Section> at(ChunkPos chunk) {
        int z = chunk.getMinBlockZ() + 8;
        Slot slot = new Slot(Math.floorDiv(z, ROWS), Math.floorDiv(chunk.x, SECTION / 16));
        return Math.floorMod(chunk.x, SECTION / 16) != SECTION / 32 || line(slot) != z ? Optional.empty() : section(slot);
    }

    /** All that take anything within {@code apart} blocks of {@code box}, across. */
    public List<Section> near(BoundingBox box, int apart) {
        List<Section> all = new ArrayList<>();
        BoundingBox wide = Plan.around(box, apart);
        for (int row = Math.floorDiv(wide.minZ() - ROAD, ROWS); row <= Math.floorDiv(wide.maxZ() + ROAD, ROWS); row++) {
            for (int i = Math.floorDiv(wide.minX() - BANK - 1, SECTION); i <= Math.floorDiv(wide.maxX() + BANK + 1, SECTION); i++) {
                Slot slot = new Slot(row, i);
                if (line(slot) + ROAD >= wide.minZ() && line(slot) - ROAD <= wide.maxZ()) section(slot).ifPresent(all::add);
            }
        }
        return all;
    }

    public Optional<Section> section(Slot slot) {
        Optional<Section> its = sections.get(slot);
        return its != null ? its : keep(sections, slot, bed(slot).filter(b -> beside(slot, -1).or(() -> beside(slot, 1)).isPresent()).map(this::build));
    }

    /** The section that this one goes on in, so many further to the east; none where the line ends. */
    public Optional<Section> next(Slot slot, int by) {
        return slot.along(by).flatMap(this::section);
    }

    /** One alone is none: that would be a piece of track that comes from nowhere and goes nowhere. */
    private Optional<Bed> beside(Slot slot, int by) {
        return slot.along(by).flatMap(this::bed);
    }

    private Optional<Bed> bed(Slot slot) {
        Optional<Bed> its = beds.get(slot);
        return its != null ? its : keep(beds, slot, lie(slot));
    }

    private static <K, T> T keep(Map<K, T> in, K slot, T its) {
        T first = in.putIfAbsent(slot, its);
        return first == null ? its : first;
    }

    /** How high the ground of a track is there, where a section begins or ends: as high as the land about. */
    private int height(int at, int line, Ground ground) {
        long key = ChunkPos.asLong(at, line);
        Integer its = heights.get(key);
        if (its != null) return its;
        float even = 0;
        int n = 0;
        for (int x = -EVENED; x <= EVENED; x += 8, n++) even += ground.surface(at + x, line);
        return keep(heights, key, Math.max(Math.round(even / n), ground.sea() + DRY));
    }

    private Optional<Bed> lie(Slot slot) {
        int line = line(slot), start = slot.start();
        for (int x = 0; x <= SECTION; x += 16) if (!source.biome(start + x, line).is(THROUGH)) return Optional.empty();
        BoundingBox box = new BoundingBox(start, 0, line - WIDE, start + SECTION - 1, 0, line + WIDE);
        try (Ground ground = Ground.of(source)) {
            int from = height(start, line, ground), climbs = height(start + SECTION, line, ground) - from;
            if (Math.abs(climbs) > CLIMB) return Optional.empty();
            int low = Math.min(from, from + climbs);
            Bed bed = new Bed(slot, line, side(slot.row), new int[SECTION], new boolean[SECTION], low, new int[2]);
            for (int i = 0; i < SECTION; i++) bed.high[i] = from + (int) Math.floor(climbs * (i + 0.5) / SECTION + 0.5);
            for (int i = 0; i < SECTION; i += 2) {
                int lowest = Integer.MAX_VALUE, y = bed.height(start + i);
                boolean wet = false;
                for (int side = -4; side <= 4; side += 4) {
                    int floor = ground.floor(start + i, line + side);
                    if (floor > y + CUT || ground.surface(start + i, line + side) < y - OVER) return Optional.empty();
                    lowest = Math.min(lowest, floor);
                    wet |= side == 0 && ground.surface(start + i, line) > floor;
                }
                if (wet || lowest < y - FILLED) low = Math.min(low, lowest);
                if (wet || lowest < y - FILLED) for (int k = Math.max(0, i - 1); k <= Math.min(SECTION - 1, i + 2); k++) bed.bridge[k] = true;
            }
            if (!steps(bed, from, climbs) || !free(box)) return Optional.empty();
            for (int i = 0, first = 0; i <= SECTION; i++) {
                if (i < SECTION && !bed.bridge[i] && bed.high[i] == bed.high[first]) continue;
                if (i - first > bed.level[1] - bed.level[0]) {
                    bed.level[0] = first;
                    bed.level[1] = i;
                }
                // The next one begins after a bridge, or at the step.
                first = i < SECTION && bed.bridge[i] ? Math.min(SECTION - 1, i + 1) : i;
            }
            return Optional.of(new Bed(slot, line, bed.side, bed.high, bed.bridge, low, bed.level));
        }
    }

    /** Puts the steps of a section evenly along it, each off a bridge and its ends; false if there is no room for that. */
    private static boolean steps(Bed bed, int from, int climbs) {
        int n = Math.abs(climbs);
        boolean[] at = new boolean[SECTION];
        for (int k = 0; k < n; k++) {
            int wants = (int) ((k + 0.5) * SECTION / n), found = -1;
            for (int off = 0; off < SECTION && found < 0; off++) for (int i : new int[] {wants - off, wants + off}) {
                boolean room = i >= 4 && i < SECTION - 4;
                for (int by = -6; by <= 5 && room; by++) if (i + by >= 0 && i + by < SECTION) room = !at[i + by] && (Math.abs(by) > 3 || !bed.bridge[i + by]);
                if (room) found = i;
            }
            if (found < 0) return false;
            at[found] = true;
        }
        for (int i = 0, y = from; i < SECTION; i++) bed.high[i] = y += at[i] ? Integer.signum(climbs) : 0;
        return true;
    }

    /** Whether nobody else is there or near, nor the land he heaps up or cuts away, and it does not run through the picture of a place. */
    private boolean free(BoundingBox box) {
        return plan.free(box, TOWN) && clear(box)
                && plan.near(box, IN_SIGHT).stream().noneMatch(p -> Plan.across(Plan.around(p.box(), p.site().bank() + BUILDING), box)
                || p.taken().stream().anyMatch(b -> Plan.across(Plan.around(b, BUILDING), box)) || p.views().stream().anyMatch(v -> v.meets(box, IN_SIGHT)));
    }

    /** Whether no building of others is there or near. */
    private boolean clear(BoundingBox box) {
        return !plan.sited().nearer(box, b -> b.bank() > FITTED ? b.bank() + BUILDING : BUILDING);
    }

    /** Where on a level stretch of a section something so long has its middle; {@link Section#NONE} if there is no room. */
    private static int room(Bed bed, int wants) {
        return bed.level[1] - bed.level[0] < wants ? Section.NONE : bed.slot.start() + (bed.level[0] + bed.level[1]) / 2;
    }

    /** Between two poles, for a road goes through under the wires; and where the land is so even on both sides that one sees it come. */
    private int crossing(Bed bed) {
        for (int at : new int[] {16, 48}) if (at - FOR_ROAD / 2 >= bed.level[0] && at + FOR_ROAD / 2 < bed.level[1] && even(bed, bed.slot.start() + at) && free(road(bed.line, bed.slot.start() + at))) return bed.slot.start() + at;
        return Section.NONE;
    }

    private boolean even(Bed bed, int middle) {
        int y = bed.height(middle);
        try (Ground ground = Ground.of(source)) {
            for (int off = -20; off <= 20; off += 4) for (int x = middle - 8; x <= middle + 8; x += 8) {
                int floor = ground.floor(x, bed.line + off), more = Math.max(0, Math.abs(off) - 8) / 4;
                if (floor > y + 2 + more || floor < y - 4 - more || ground.surface(x, bed.line + off) > floor) return false;
            }
        }
        return true;
    }

    /** What a section has: all of its line are asked, in an order by the dice, and the first that has the room gets it. */
    private Section build(Bed bed) {
        long dice = dice(bed.slot.row, 101, bed.slot.stretch());
        int first = (int) (Patches.roll(dice, 0) * STRETCH);
        Slot halt = null, crossing = null, train = null;
        List<Slot> slots = new ArrayList<>();
        for (int n = 0; n < STRETCH; n++) slots.add(new Slot(bed.slot.row, STRETCH * bed.slot.stretch() + (first + 5 * n) % STRETCH));
        slots.removeIf(s -> beside(s, -1).or(() -> beside(s, 1)).isEmpty());
        for (Slot s : slots) if (halt == null && bed(s).filter(b -> room(b, FOR_HALT) != Section.NONE && dry(b, room(b, FOR_HALT)) && free(wider(new BoundingBox(s.start(), 0, b.line - WIDE, s.start() + SECTION - 1, 0, b.line + WIDE), b.side))).isPresent()) halt = s;
        if (halt != null && Patches.roll(dice, 1) < AT_HALT) train = halt;
        for (Slot s : slots) if (train == null && !s.equals(halt) && bed(s).filter(b -> room(b, FOR_TRAIN) != Section.NONE).isPresent()) train = s;
        // Where there is but one place for both.
        if (train == null) train = halt;
        for (Slot s : slots) if (crossing == null && !s.equals(halt) && !s.equals(train) && bed(s).filter(b -> crossing(b) != Section.NONE).isPresent()) crossing = s;
        Slot its = bed.slot;
        int stands = its.equals(train) ? room(bed, FOR_TRAIN) : Section.NONE;
        int from = end(bed, -1), to = end(bed, 1);
        if (its.equals(halt)) return new Section(bed, from, to, Kind.HALT, room(bed, FOR_HALT), stands, new int[0]);
        if (its.equals(crossing)) return new Section(bed, from, to, Kind.CROSSING, crossing(bed), Section.NONE, road(bed, crossing(bed)));
        return new Section(bed, from, to, Kind.PLAIN, Section.NONE, stands, new int[0]);
    }

    /** The last block of a section with track on it, to the east (1) or west (-1): all of it if the line goes on to ground again, else the last on the ground. */
    private int end(Bed bed, int way) {
        int edge = way > 0 ? bed.slot.start() + SECTION - 1 : bed.slot.start();
        for (int on = way; ; on += way) {
            Optional<Bed> further = beside(bed.slot, on);
            if (further.isEmpty()) break;
            for (boolean b : further.get().bridge) if (!b) return edge;
        }
        while (edge >= bed.slot.start() && edge < bed.slot.start() + SECTION && bed.bridged(edge)) edge -= way;
        return edge;
    }

    /** Whether the land on the side of the platform is dry there, and not so low that all of the halt would stand on a mound. */
    private boolean dry(Bed bed, int middle) {
        int y = bed.height(middle), side = bed.side.getStepZ();
        try (Ground ground = Ground.of(source)) {
            for (int off = 2; off <= WIDE; off += 2) for (int x = middle - PLATFORM / 2 - 1; x <= middle + PLATFORM / 2; x += 3) {
                int floor = ground.floor(x, bed.line + side * off);
                if (floor < y - 5 || ground.surface(x, bed.line + side * off) > floor) return false;
            }
        }
        return true;
    }

    private static BoundingBox road(int line, int middle) {
        return new BoundingBox(middle - 6, 0, line - ROAD, middle + 6, 0, line + ROAD);
    }

    /** How high the road is that crosses there: level by the track, then with the land, no steeper than a block in two. It ends before water. */
    private int[] road(Bed bed, int middle) {
        int[] road = new int[2 * ROAD + 1];
        java.util.Arrays.fill(road, Contour.NONE);
        try (Ground ground = Ground.of(source)) {
            for (int way = -1; way <= 1; way += 2) {
                int y = bed.height(middle), since = 0;
                for (int off = 0; off <= ROAD; off++) {
                    int floor = ground.floor(middle, bed.line + way * off);
                    if (off > 4) {
                        if (ground.surface(middle, bed.line + way * off) > floor) break;
                        if (floor != y && ++since >= 2) {
                            y += Integer.signum(floor - y);
                            since = 0;
                        }
                    }
                    road[ROAD + way * off] = y;
                }
            }
        }
        return road;
    }

    /** The nearest to a place that {@code is} so, within so many blocks each way. */
    public Optional<Section> nearest(BlockPos at, int far, java.util.function.Predicate<Section> is) {
        return near(new BoundingBox(at), far).stream().filter(is).min(java.util.Comparator.comparingDouble(s -> at.distSqr(new BlockPos(s.slot().start() + SECTION / 2, at.getY(), s.line()))));
    }

    /** What biomes are asked for, so that a test may look for them. */
    static boolean through(Holder<Biome> biome) {
        return biome.is(THROUGH);
    }
}
