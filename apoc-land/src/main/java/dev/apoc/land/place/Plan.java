package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Patches;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Which place of the wild stands where, over all of a world: worked out from its seed and the noise of its land, cell by cell
 * ({@link Place.Size}), before a chunk of it is made and the same whoever asks first. Each cell is searched as a whole for
 * the ground its place wants; a chunk picked by dice has a shrine's slope near it in one of three tries.
 *
 * <p>Who gives way to whom: a town, a highway, the ark's camp and the spawn, the buildings of other mods ({@link Sited}), then a
 * large place, a long one, a middle one, a small one, a railway, a row of pylons. The lower asks for the higher, never the other way round.
 *
 * <p>Many threads ask at once, those that make the world and Distant Horizons'. So nothing is worked out inside a map: two
 * may work out the same, and it is the same.
 */
public final class Plan {
    /** Land one sees far over: no two small places near each other. */
    private static final TagKey<Biome> OPEN = TagKey.create(Registries.BIOME, ApocLand.id("open"));
    /** What is kept off, in blocks: the middle of a region each way, where the ark's camp goes; the spawn; a town; a highway; a larger place; a building's bank; for a quiet place a building, and one in sight; two small places in open land. */
    static final int CAMP = 48, SPAWN = 64, TOWN = 32, ROAD = Rims.BANK, LARGER = 24, BUILDING = 8, QUIET = 40, IN_SIGHT = 96, FAR_APART = 96;
    /** How many points of a cell are looked at for land, and how many of those on land for one that has a look. */
    private static final int POINTS = 96, DRY = 16;
    /** A lead shorter than this, or than it can be, makes a place give way to the next spot that will do, for so many spots; and so far off the border of its cell there is room for one. */
    private static final int LEAD = 32, SPOTS = 4, ROOM = 24;
    /** A structure is seen by the chunks this many round the one it starts in, and no others. */
    private static final int SEEN = 8;
    /** How many points of the net are worked out at a time, and which of them is asked on the true ground; and the sea so deep is not asked how deep. */
    private static final int TILE = 16, TRUE = 4, DEEP = 12;

    /** Of two spots whose leads do not all go as far as one is to go, the better one. */
    private static final Comparator<Placed> LED = Comparator.comparingInt(Placed::shortest).thenComparingInt(Placed::longest);
    private static final Map<RandomState, Plan> PLANS = new ConcurrentHashMap<>();

    /** One kind of place there is. */
    record Kind(ResourceLocation id, Place place) {}

    /** What a cell draws, before anybody looks for ground: its dice, and the kinds of its land in the order they are tried. */
    private record Draw(long dice, List<Kind> kinds) {}

    /** A small thing some way off a place that says it is there. */
    public record Beside(Place.Herald herald, BlockPos corner, Vec3i size, Rotation turn) {
        BoundingBox box() {
            return new BoundingBox(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + size.getX() - 1, corner.getY() + size.getY() - 1, corner.getZ() + size.getZ() - 1);
        }
    }

    /**
     * A place where it stands.
     *
     * @param ways    its leads
     * @param tracks  its ways from door to door
     * @param heralds its heralds
     * @param dice    what is left to chance in it goes by this
     */
    public record Placed(ResourceLocation id, Place place, Sites.Found site, List<Track.Walked> ways, List<Track.Walked> tracks, List<Beside> heralds, long dice) {
        public BoundingBox box() {
            return site.frame().box();
        }

        /** The chunk its structure starts in. */
        public ChunkPos start() {
            return Plan.start(box());
        }

        /** How long the longest of its leads is. */
        int longest() {
            return ways.stream().mapToInt(Track.Walked::length).max().orElse(0);
        }

        /** How long the shortest is: a road that goes on at one end alone ends at a wall of its own. */
        int shortest() {
            return ways.stream().mapToInt(Track.Walked::length).min().orElse(0);
        }

        /** Whether each of its leads goes as far as one is to go. */
        boolean led() {
            return IntStream.range(0, ways.size()).allMatch(i -> ways.get(i).length() >= Math.min(LEAD, place.lead().get(i).length().getLast()));
        }

        /** All it takes, across: its frame, its leads and its heralds. */
        public List<BoundingBox> taken() {
            List<BoundingBox> all = new ArrayList<>(List.of(box()));
            ways.forEach(w -> all.addAll(w.boxes()));
            heralds.forEach(h -> all.add(h.box()));
            return all;
        }

        /** What is to be seen of it, and from where. */
        public List<Fan> views() {
            return Plan.views(place, site);
        }

        /** The edges of its buildings. */
        public Rims rims() {
            return new Rims(place, site.frame(), site.seats(), drawn());
        }

        /** The land as it is once it stands. */
        public Contour contour() {
            return new Contour(rims(), site.bank(), allWays(), heralds.stream().map(Beside::box).toList(), dice);
        }

        /** Its leads, and after them those from door to door. */
        List<Track.Walked> allWays() {
            return Stream.concat(ways.stream(), tracks.stream()).toList();
        }

        /** Which template each of its parts has. */
        public int[] drawn() {
            return Plan.drawn(place, dice);
        }
    }

    private static int[] drawn(Place place, long dice) {
        int[] drawn = new int[place.parts().size()];
        for (int i = 0; i < drawn.length; i++) {
            List<Place.Template> of = place.parts().get(i).templates();
            int roll = of.isEmpty() ? 0 : (int) (Patches.roll(Patches.dice(dice, i, 67, 0), 0) * of.stream().mapToInt(Place.Template::weight).sum());
            while (!of.isEmpty() && (roll -= of.get(drawn[i]).weight()) >= 0) drawn[i]++;
        }
        return drawn;
    }

    private final Source source;
    private final List<Kind> kinds;
    private final List<Look> looks;
    private final Sited sited;
    private final Map<Place.Size, Map<Long, Optional<Placed>>> cells = new EnumMap<>(Place.Size.class);
    private final Map<Place.Size, Map<Long, Draw>> draws = new EnumMap<>(Place.Size.class);
    private final Map<Long, short[]> net = new ConcurrentHashMap<>();
    private volatile BlockPos spawn;
    /** What leads are of, and where the land has paths of its own. */
    private final Track.Land trodden = new Track.Land() {
        @Override
        public Way way(ResourceLocation id) {
            return source.access().registryOrThrow(Way.KEY).get(id);
        }

        private Optional<Look> look(Holder<Biome> biome) {
            return looks.stream().filter(l -> l.biomes().contains(biome)).findFirst();
        }

        @Override
        public float path(int x, int z) {
            return look(source.biome(x, z)).flatMap(l -> l.ground().paths()).map(p -> GroundFeature.path(p, source.seed(), x, z)).orElse(Float.NaN);
        }

        @Override
        public boolean ours(int x, int z) {
            BlockPos asked = Look.Here.asked(source.seed(), x, z);
            Holder<Biome> biome = source.biome(asked.getX(), asked.getZ());
            // The banks of a river have the ground of the land it runs through.
            return look(biome).isPresent() || biome.is(BiomeTags.IS_RIVER);
        }
    };

    Plan(Source source, Map<ResourceLocation, Place> places, List<ResourceLocation> keepOff) {
        this.source = source;
        kinds = new TreeMap<>(places).entrySet().stream().map(e -> new Kind(e.getKey(), e.getValue())).toList();
        looks = Look.lands(source.access().registryOrThrow(Look.KEY)).toList();
        sited = new Sited(source, keepOff);
        for (Place.Size size : Place.Size.values()) {
            cells.put(size, new ConcurrentHashMap<>());
            draws.put(size, new ConcurrentHashMap<>());
        }
    }

    public static Plan of(ServerLevel level) {
        Plan its = PLANS.get(level.getChunkSource().randomState());
        return its != null ? its : of(Source.of(level));
    }

    public static Plan of(Structure.GenerationContext context) {
        Plan its = PLANS.get(context.randomState());
        return its != null ? its : of(Source.of(context));
    }

    private static Plan of(Source source) {
        Map<ResourceLocation, Place> places = new TreeMap<>();
        source.access().registryOrThrow(Place.KEY).entrySet().forEach(e -> places.put(e.getKey().location(), e.getValue()));
        Plan made = new Plan(source, places, KeepOff.sets()), first = PLANS.putIfAbsent(source.noise(), made);
        return first == null ? made : first;
    }

    /** As a level goes, or by a test that wants another. */
    public static void drop(ServerLevel level) {
        PLANS.remove(level.getChunkSource().randomState());
    }

    /** For a test: the plan of {@code level} with other places in it, or those there are with other weights. */
    public static Plan test(ServerLevel level, Map<ResourceLocation, Place> places) {
        Plan its = new Plan(Source.of(level), places, KeepOff.sets());
        PLANS.put(level.getChunkSource().randomState(), its);
        return its;
    }

    /** As a server stops. */
    public static void dropAll() {
        PLANS.clear();
    }

    Source source() {
        return source;
    }

    /** The place of a cell, if it has one. */
    public Optional<Placed> in(Place.Size size, int x, int z) {
        Map<Long, Optional<Placed>> known = cells.get(size);
        Optional<Placed> its = known.get(ChunkPos.asLong(x, z));
        if (its != null) return its;
        its = find(size, x, z);
        Optional<Placed> first = known.putIfAbsent(ChunkPos.asLong(x, z), its);
        return first == null ? its : first;
    }

    /** Whether crowns keep off a kind of place; they do off one there is not. */
    public Place.Trees trees(ResourceLocation id) {
        return kinds.stream().filter(k -> k.id.equals(id)).map(k -> k.place.trees()).findFirst().orElse(Place.Trees.OFF);
    }

    /** The kind a cell tries first, whatever comes of it; none if it is to stay empty. */
    public Optional<ResourceLocation> first(Place.Size size, int x, int z) {
        return draw(size, x, z).kinds.stream().findFirst().map(Kind::id);
    }

    /** The places whose structure starts in that chunk: one of each size at most. */
    List<Placed> at(ChunkPos chunk) {
        List<Placed> all = new ArrayList<>();
        for (Place.Size size : Place.Size.values()) in(size, Math.floorDiv(chunk.getMinBlockX(), size.cell), Math.floorDiv(chunk.getMinBlockZ(), size.cell)).filter(p -> p.start().equals(chunk)).ifPresent(all::add);
        return all;
    }

    /** All that take anything within {@code apart} blocks of {@code box}, across. */
    public List<Placed> near(BoundingBox box, int apart) {
        List<Placed> all = new ArrayList<>();
        BoundingBox wide = around(box, apart);
        for (Place.Size size : Place.Size.values()) for (int x = Math.floorDiv(wide.minX(), size.cell); x <= Math.floorDiv(wide.maxX(), size.cell); x++)
            for (int z = Math.floorDiv(wide.minZ(), size.cell); z <= Math.floorDiv(wide.maxZ(), size.cell); z++) in(size, x, z).filter(p -> p.taken().stream().anyMatch(b -> across(b, wide))).ifPresent(all::add);
        return all;
    }

    /** The nearest of a kind, cell by cell outward; none if there is no such kind, or none within {@code far} blocks each way. */
    public Optional<Placed> nearest(ResourceLocation id, BlockPos at, int far) {
        Place.Size size = kinds.stream().filter(k -> k.id.equals(id)).map(k -> k.place.size()).findFirst().orElse(null);
        if (size == null) return Optional.empty();
        int cx = Math.floorDiv(at.getX(), size.cell), cz = Math.floorDiv(at.getZ(), size.cell);
        Placed best = null;
        // One in the next ring may still be nearer than one in the corner of this.
        for (int ring = 0, last = far / size.cell; ring <= last; ring++) for (int x = -ring; x <= ring; x++) for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
            // Which kinds a cell tries costs next to nothing, whether one of them finds its ground a good deal.
            if (draw(size, cx + x, cz + z).kinds.stream().noneMatch(k -> k.id.equals(id))) continue;
            Placed its = in(size, cx + x, cz + z).filter(p -> p.id.equals(id)).orElse(null);
            if (its == null) continue;
            if (best == null) last = Math.min(last, ring + 1);
            if (best == null || its.box().getCenter().distSqr(at.atY(0)) < best.box().getCenter().distSqr(at.atY(0))) best = its;
        }
        return Optional.ofNullable(best);
    }

    /** The buildings of other mods, where they stand. */
    public Sited sited() {
        return sited;
    }

    /** Whether nothing stands there that all that is built in the wild keeps off: no town within {@code town} blocks, no highway, no camp, not the spawn. */
    public boolean free(BoundingBox box, int town) {
        int region = RegionPos.sizeBlocks(), x = Math.floorDiv(box.minX() + box.maxX(), 2), z = Math.floorDiv(box.minZ() + box.maxZ(), 2);
        int middleX = Math.floorDiv(x, region) * region + region / 2, middleZ = Math.floorDiv(z, region) * region + region / 2;
        if (across(box, new BoundingBox(middleX - CAMP, 0, middleZ - CAMP, middleX + CAMP, 0, middleZ + CAMP))) return false;
        BlockPos spawn = spawn();
        if (across(box, new BoundingBox(spawn.getX() - SPAWN, 0, spawn.getZ() - SPAWN, spawn.getX() + SPAWN, 0, spawn.getZ() + SPAWN))) return false;
        return !TownQuery.get().touches(source.generator(), around(box, town)) && !TownQuery.get().touchesRoad(source.generator(), around(box, ROAD));
    }

    private BlockPos spawn() {
        BlockPos its = spawn;
        return its != null ? its : (spawn = source.noise().sampler().findSpawnPosition());
    }

    static boolean across(BoundingBox a, BoundingBox b) {
        return a.intersects(b.minX(), b.minZ(), b.maxX(), b.maxZ());
    }

    static BoundingBox around(BoundingBox box, int by) {
        return new BoundingBox(box.minX() - by, box.minY(), box.minZ() - by, box.maxX() + by, box.maxY(), box.maxZ() + by);
    }

    /** That in the middle of a box: so the most can be built round it. */
    private static ChunkPos start(BoundingBox box) {
        return new ChunkPos(Math.floorDiv(box.minX() + box.maxX() + 1, 32), Math.floorDiv(box.minZ() + box.maxZ() + 1, 32));
    }

    private static List<Fan> views(Place place, Sites.Found site) {
        return place.views().stream().map(v -> new Fan(site.frame().at(v.from(), site.y()), site.frame().at(v.to(), site.y()), v.wide())).toList();
    }

    private Optional<Placed> find(Place.Size size, int cx, int cz) {
        Draw draw = draw(size, cx, cz);
        if (draw.kinds.isEmpty()) return Optional.empty();
        List<Kind> left = new ArrayList<>(draw.kinds);
        // Not the kind a neighbour begins with, of two such the one with the smaller dice keeps it; nor one near its own larger relative.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0) continue;
            Draw other = draw(size, cx + x, cz + z);
            if (!other.kinds.isEmpty() && other.dice < draw.dice) left.remove(other.kinds.getFirst());
        }
        left.removeIf(k -> k.place.kin().isPresent() && hasKin(k.place, size, cx, cz));
        if (left.isEmpty()) return Optional.empty();
        try (Ground ground = Ground.of(source)) {
            return find(size, cx, cz, draw, left, ground);
        }
    }

    private Optional<Placed> find(Place.Size size, int cx, int cz, Draw draw, List<Kind> left, Ground ground) {
        Ground rough = new Rough();
        for (Kind kind : left) {
            Placed best = null;
            int spots = 0;
            List<Sites.Found> all = new ArrayList<>(Sites.sweep(kind.place, cx * size.cell, cz * size.cell, rough, draw.dice));
            // First those with room for their leads before the border of the cell.
            all.sort(Comparator.comparing(good -> !roomy(kind.place, good.frame(), size, cx, cz)));
            for (Sites.Found good : all) {
                BoundingBox about = good.frame().box();
                if (!home(kind.place, about) || !clear(about, size, cx, cz) || !neighbourly(kind.place, about)) continue;
                Placed found = here(kind, good.frame(), size, cx, cz, ground, draw.dice);
                if (found == null) continue;
                if (found.led()) return Optional.of(found);
                if (best == null || LED.compare(found, best) > 0) best = found;
                if (++spots >= SPOTS && best.longest() > 0) break;
            }
            // Where no way leads to it, it is not.
            if (best != null && best.longest() > 0) return Optional.of(best);
        }
        return Optional.empty();
    }

    /** Whether the land in its middle is its own; of a large or a long one at all four corners too, or a street deep in snow would end in green yards. */
    private boolean home(Place place, BoundingBox box) {
        if (place.weight(source.biome(Math.floorDiv(box.minX() + box.maxX(), 2), Math.floorDiv(box.minZ() + box.maxZ(), 2))) == 0) return false;
        return !place.size().before(Place.Size.MIDDLE) || place.weight(source.biome(box.minX(), box.minZ())) > 0 && place.weight(source.biome(box.maxX(), box.minZ())) > 0
                && place.weight(source.biome(box.minX(), box.maxZ())) > 0 && place.weight(source.biome(box.maxX(), box.maxZ())) > 0;
    }

    /** Whether the town is near that it is to be at the edge of, if it is. */
    private boolean neighbourly(Place place, BoundingBox box) {
        return place.site().town().map(far -> TownQuery.get().touches(source.generator(), around(box, far))).orElse(true);
    }

    /** Whether its leads have room, each on the side it leaves by, before they come to the border of the cell. */
    private static boolean roomy(Place place, Frame frame, Place.Size size, int cx, int cz) {
        return place.lead().stream().map(lead -> frame.turn().rotate(lead.side())).allMatch(out -> within(frame.box().moved(ROOM * out.getStepX(), 0, ROOM * out.getStepZ()), size, cx, cz, Place.Size.SMALL.margin));
    }

    /** The spot itself or one of the eight round it, whichever will do first on the true ground. */
    private Placed here(Kind kind, Frame spot, Place.Size size, int cx, int cz, Ground ground, long dice) {
        for (int far = 0; far <= 2; far++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (Math.abs(x) + Math.abs(z) != far) continue;
            Frame frame = spot.moved(x * Sites.NET, z * Sites.NET);
            if (far > 0 && !clear(frame.box(), size, cx, cz)) continue;
            Optional<Sites.Found> site = Sites.look(kind.place, frame, ground);
            if (site.isEmpty()) continue;
            // Somebody who stands too near the spot stands too near those beside it.
            if (!alone(kind.place, site.get(), size, cx, cz)) return null;
            int[] drawn = drawn(kind.place, dice);
            List<Track.Walked> ways = Track.leads(kind.place, site.get(), drawn, ground, trodden, dice, box -> open(box, site.get().frame().box(), size, cx, cz, BUILDING));
            return new Placed(kind.id, kind.place, site.get(), ways, Track.between(kind.place, site.get(), drawn, ground, trodden, dice), heralds(kind.place, site.get(), ways, size, cx, cz, ground, dice), dice);
        }
        return null;
    }

    /** Whether a place of the cell may take that much, but for buildings and its like: well inside the cell, and off all that is asked for next to nothing. */
    private boolean clear(BoundingBox box, Place.Size size, int cx, int cz) {
        return within(box, size, cx, cz, size.margin) && free(box, TOWN) && larger(box, size, cx, cz).isEmpty();
    }

    private static boolean within(BoundingBox box, Place.Size size, int cx, int cz, int margin) {
        int west = cx * size.cell, north = cz * size.cell;
        return box.minX() >= west + margin && box.minZ() >= north + margin && box.maxX() < west + size.cell - margin && box.maxZ() < north + size.cell - margin;
    }

    /** The larger places too near. Only those of the cells it lies in: none leaves its own. */
    private List<Placed> larger(BoundingBox box, Place.Size size, int cx, int cz) {
        List<Placed> all = new ArrayList<>();
        for (Place.Size other : Place.Size.values()) {
            if (!other.before(size)) continue;
            in(other, Math.floorDiv(cx * size.cell, other.cell), Math.floorDiv(cz * size.cell, other.cell)).filter(p -> p.taken().stream().anyMatch(b -> across(around(b, LARGER), box))).ifPresent(all::add);
        }
        return all;
    }

    /** Whether no building stands too near a spot whose ground will do, nor in open land another small place. */
    private boolean alone(Place place, Sites.Found site, Place.Size size, int cx, int cz) {
        BoundingBox box = site.frame().box();
        List<Fan> views = views(place, site);
        for (Sited.Building b : sited.near(box, place.quiet() ? IN_SIGHT : Sited.BANK + BUILDING)) {
            if (across(around(b.box(), place.quiet() ? QUIET : b.bank() + BUILDING), box)) return false;
            if (place.quiet() && views.stream().anyMatch(v -> v.meets(b.box(), IN_SIGHT))) return false;
        }
        if (size != Place.Size.SMALL || !source.biome(Math.floorDiv(box.minX() + box.maxX(), 2), Math.floorDiv(box.minZ() + box.maxZ(), 2)).is(OPEN)) return true;
        // It gives way to those of smaller dice, and they to those of smaller ones still: so the asking ends.
        long dice = draw(size, cx, cz).dice;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0 || draw(size, cx + x, cz + z).kinds.isEmpty() || draw(size, cx + x, cz + z).dice >= dice) continue;
            if (in(size, cx + x, cz + z).filter(p -> across(around(p.box(), FAR_APART), box)).isPresent()) return false;
        }
        return true;
    }

    /** Whether something small of a place standing in {@code its} may be there, {@code apart} blocks off all else, and off the land that a building shapes: nobody knows yet how high that will be. */
    private boolean open(BoundingBox box, BoundingBox its, Place.Size size, int cx, int cz, int apart) {
        ChunkPos start = start(its);
        BoundingBox seen = new BoundingBox(start.getMinBlockX() - SEEN * 16, 0, start.getMinBlockZ() - SEEN * 16, start.getMaxBlockX() + SEEN * 16, 0, start.getMaxBlockZ() + SEEN * 16);
        return within(box, size, cx, cz, Place.Size.SMALL.margin) && box.minX() >= seen.minX() && box.maxX() <= seen.maxX() && box.minZ() >= seen.minZ() && box.maxZ() <= seen.maxZ()
                && free(box, apart) && larger(box, size, cx, cz).isEmpty() && !sited.nearer(box, b -> b.bank() + apart);
    }

    private List<Beside> heralds(Place place, Sites.Found site, List<Track.Walked> ways, Place.Size size, int cx, int cz, Ground ground, long dice) {
        List<Beside> all = new ArrayList<>();
        BoundingBox box = site.frame().box();
        for (int i = 0; i < place.heralds().size(); i++) {
            Place.Herald herald = place.heralds().get(i);
            Vec3i of = source.templates().get(herald.piece()).map(t -> t.getSize()).orElse(Vec3i.ZERO);
            if (of.getX() == 0) continue;
            for (int k = 0; k < 6; k++) {
                long roll = Patches.dice(dice, i, 71, k);
                Rotation turn = Rotation.values()[(int) (Patches.roll(roll, 0) * 4)];
                Vec3i its = turn == Rotation.NONE || turn == Rotation.CLOCKWISE_180 ? of : new Vec3i(of.getZ(), of.getY(), of.getX());
                int off = herald.off().getFirst() + (int) (Patches.roll(roll, 1) * (herald.off().getLast() - herald.off().getFirst() + 1));
                Direction side = site.frame().turn().rotate(herald.side());
                boolean along = side.getAxis() == Direction.Axis.Z;
                int x = along ? box.minX() + (int) (Patches.roll(roll, 2) * box.getXSpan()) : side == Direction.EAST ? box.maxX() + off : box.minX() - off - its.getX() + 1;
                int z = !along ? box.minZ() + (int) (Patches.roll(roll, 2) * box.getZSpan()) : side == Direction.SOUTH ? box.maxZ() + off : box.minZ() - off - its.getZ() + 1;
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                boolean wet = false;
                for (int cornerX : new int[] {x, x + its.getX() - 1}) for (int cornerZ : new int[] {z, z + its.getZ() - 1}) {
                    low = Math.min(low, ground.floor(cornerX, cornerZ));
                    high = Math.max(high, ground.floor(cornerX, cornerZ));
                    wet |= ground.wet(cornerX, cornerZ);
                }
                Beside beside = new Beside(herald, new BlockPos(x, low - herald.ground() + 1, z), its, turn);
                if (wet || high - low > 2 || Contour.across(ways, beside.box()) || !open(beside.box(), box, size, cx, cz, BUILDING)) continue;
                all.add(beside);
                break;
            }
        }
        return all;
    }

    private boolean hasKin(Place place, Place.Size size, int cx, int cz) {
        Kind kin = kinds.stream().filter(k -> k.id.equals(place.kin().orElseThrow())).findFirst().orElse(null);
        if (kin == null || !kin.place.size().before(size)) return false;
        int x = Math.floorDiv(cx * size.cell, kin.place.size().cell), z = Math.floorDiv(cz * size.cell, kin.place.size().cell);
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) if (in(kin.place.size(), x + i, z + k).filter(p -> p.id.equals(kin.id)).isPresent()) return true;
        return false;
    }

    private Draw draw(Place.Size size, int cx, int cz) {
        Map<Long, Draw> known = draws.get(size);
        Draw its = known.get(ChunkPos.asLong(cx, cz));
        if (its != null) return its;
        its = drawn(size, cx, cz);
        Draw first = known.putIfAbsent(ChunkPos.asLong(cx, cz), its);
        return first == null ? its : first;
    }

    private Draw drawn(Place.Size size, int cx, int cz) {
        long dice = Patches.dice(source.seed() ^ size.own() * 0x2545F4914F6CDD1DL, cx, 61, cz);
        List<Kind> order = new ArrayList<>();
        Holder<Biome> land = Patches.roll(dice, 0) < size.chance && kinds.stream().anyMatch(k -> k.place.size() == size) ? land(size, cx, cz, dice) : null;
        if (land == null) return new Draw(dice, order);
        List<Kind> left = new ArrayList<>(kinds.stream().filter(k -> k.place.size() == size && k.place.weight(land) > 0).toList());
        int all = left.stream().mapToInt(k -> k.place.weight(land)).sum();
        // The first out of ten, or nobody; the rest of them in case it finds no ground.
        double roll = Patches.roll(dice, 1) * Math.max(10, all);
        if (roll >= all) return new Draw(dice, order);
        for (int n = 0; !left.isEmpty() && n < size.tries; n++) {
            if (n > 0) roll = Patches.roll(Patches.dice(dice, n, 73, 0), 0) * all;
            int i = 0;
            while (i < left.size() - 1 && (roll -= left.get(i).place.weight(land)) >= 0) i++;
            all -= left.get(i).place.weight(land);
            order.add(left.remove(i));
        }
        return new Draw(dice, order);
    }

    /** What land a cell is of: the biome of one of its dry points, the first the dice name that has a look. Its middle would not do: that is dry in half of the cells, though nearly all have land. */
    private Holder<Biome> land(Place.Size size, int cx, int cz, long dice) {
        int points = size.cell / Sites.NET;
        for (int i = 0, dry = 0; i < POINTS && dry < DRY; i++) {
            long roll = Patches.dice(dice, i, 79, 0);
            int x = cx * size.cell + (int) (Patches.roll(roll, 0) * points) * Sites.NET, z = cz * size.cell + (int) (Patches.roll(roll, 1) * points) * Sites.NET;
            if (Heights.about(source.noise().router(), x, z) < source.generator().getSeaLevel()) continue;
            dry++;
            Holder<Biome> biome = source.biome(x, z);
            if (looks.stream().anyMatch(l -> l.biomes().contains(biome))) return biome;
        }
        return null;
    }

    /** The land near enough for a first look round: one net of points for all sizes, evenly between them. */
    private final class Rough implements Ground {
        private short[] tile;
        private int tileX = Integer.MIN_VALUE, tileZ;

        private int point(int i, int k) {
            int x = Math.floorDiv(i, TILE), z = Math.floorDiv(k, TILE);
            if (tile == null || x != tileX || z != tileZ) {
                tile = tile(x, z);
                tileX = x;
                tileZ = z;
            }
            return tile[Math.floorMod(i, TILE) * TILE + Math.floorMod(k, TILE)];
        }

        @Override
        public int about(int x, int z) {
            int i = Math.floorDiv(x, Sites.NET), k = Math.floorDiv(z, Sites.NET), dx = Math.floorMod(x, Sites.NET), dz = Math.floorMod(z, Sites.NET);
            if (dx == 0 && dz == 0) return point(i, k);
            int west = point(i, k) * (Sites.NET - dz) + (dz == 0 ? 0 : point(i, k + 1) * dz), east = dx == 0 ? 0 : point(i + 1, k) * (Sites.NET - dz) + (dz == 0 ? 0 : point(i + 1, k + 1) * dz);
            return Math.floorDiv(west * (Sites.NET - dx) + east * dx + Sites.NET * Sites.NET / 2, Sites.NET * Sites.NET);
        }

        @Override
        public int floor(int x, int z) {
            return about(x, z);
        }

        @Override
        public int surface(int x, int z) {
            return Math.max(about(x, z), sea());
        }

        @Override
        public Holder<Biome> biome(int x, int z) {
            return source.biome(x, z);
        }

        @Override
        public int sea() {
            return source.generator().getSeaLevel() - 1;
        }
    }

    private short[] tile(int x, int z) {
        short[] its = net.get(ChunkPos.asLong(x, z));
        if (its != null) return its;
        its = new short[TILE * TILE];
        // The climate alone is off by some blocks; how much is asked at every fourth point, and goes evenly between those.
        float[][] off = new float[TILE / TRUE + 1][TILE / TRUE + 1];
        try (Ground ground = Ground.of(source)) {
            for (int i = 0; i <= TILE / TRUE; i++) for (int k = 0; k <= TILE / TRUE; k++) {
                int bx = (x * TILE + TRUE * i) * Sites.NET, bz = (z * TILE + TRUE * k) * Sites.NET, about = ground.about(bx, bz);
                if (about >= ground.sea() - DEEP) off[i][k] = ground.floor(bx, bz) - about;
            }
            for (int i = 0; i < TILE; i++) for (int k = 0; k < TILE; k++) {
                float u = i % TRUE / (float) TRUE, v = k % TRUE / (float) TRUE;
                int a = i / TRUE, b = k / TRUE;
                its[i * TILE + k] = (short) (ground.about((x * TILE + i) * Sites.NET, (z * TILE + k) * Sites.NET) + Math.round((off[a][b] * (1 - u) + off[a + 1][b] * u) * (1 - v) + (off[a][b + 1] * (1 - u) + off[a + 1][b + 1] * u) * v));
            }
        }
        net.putIfAbsent(ChunkPos.asLong(x, z), its);
        return its;
    }
}
