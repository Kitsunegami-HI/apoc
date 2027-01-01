package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import dev.apoc.land.look.Trees;
import dev.apoc.land.place.Ground;
import dev.apoc.land.place.MastPart;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.PowerLines;
import dev.apoc.land.place.Rope;
import dev.apoc.land.place.Sited;
import dev.apoc.land.place.Source;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The power lines: where their masts stand, and how they and their ropes come out ({@link TestLand}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class LineGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** Where the ropes are on a mast: to the right of its middle, and over the foot of its head. */
    private static final int[][] ARMS = {{-4, 0}, {4, 0}, {-3, 2}, {3, 2}, {0, 5}};

    private LineGameTests() {}

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", name)).orElseThrow();
    }

    /** What the game would begin there, without a chunk. */
    private static StructureStart start(ServerLevel level, PowerLines.Mast mast) {
        Structure pylon = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ApocLand.id("pylon"));
        return pylon.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), new ChunkPos(mast.foot()), 0,
                LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()), b -> true);
    }

    private static List<BoundingBox> boxes(StructureStart start, Class<?> of) {
        return start.getPieces().stream().filter(of::isInstance).map(StructurePiece::getBoundingBox).toList();
    }

    private static int away(BoundingBox a, BoundingBox b) {
        return Math.max(Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()), Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ())) - 1;
    }

    private static BoundingBox of(ChunkPos chunk) {
        return new BoundingBox(chunk.getMinBlockX(), 0, chunk.getMinBlockZ(), chunk.getMaxBlockX(), 0, chunk.getMaxBlockZ());
    }

    /** Over 16 landings: masts stand on even ground, dry or nearly, off all that is there before them; and no rope comes near the ground, a building, a place or another row's. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void rowsGiveWayToAll(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES_OTHER);
        BoundingBox landings = new BoundingBox(-2048, 0, -2048, 2047, 0, 2047);
        Plan plan = Plan.test(level, TestPlaces.all(level));
        // The buildings are sited for the places too: that is not the rows' own time.
        plan.near(landings, 0);
        long from = System.nanoTime();
        PowerLines lines = PowerLines.of(level);
        List<PowerLines.Mast> masts = lines.near(landings, 0);
        double stood = (System.nanoTime() - from) / 1e6;
        from = System.nanoTime();
        masts.forEach(lines::next);
        double hung = (System.nanoTime() - from) / 1e6;
        Ground ground = Ground.of(Source.of(level));
        List<String> wrong = new ArrayList<>();
        Map<PowerLines.State, Integer> states = new EnumMap<>(PowerLines.State.class);
        Map<PowerLines.Mast, List<BoundingBox>> pieces = new java.util.LinkedHashMap<>();
        BlockPos spawn = level.getChunkSource().randomState().sampler().findSpawnPosition();
        int region = RegionPos.sizeBlocks(), next = 0, far = 0, both = 0, wet = 0;
        int[] bodies = new int[5];
        for (PowerLines.Mast m : masts) {
            states.merge(m.state(), 1, Integer::sum);
            bodies[m.bodies()]++;
            if (m.wet()) wet++;
            StructureStart start = start(level, m);
            BoundingBox box = boxes(start, MastPart.class).getFirst(), foot = new BoundingBox(m.foot()).inflatedBy(3, 0, 3);
            String its = m.state() + " at " + m.foot().toShortString();
            for (BoundingBox all : List.of(box, foot)) {
                if (away(all, new BoundingBox(spawn)) < 60) wrong.add(its + " stands at the spawn");
                // Off a building that heaps up earth beyond what the game fits to it by all of that.
                for (Sited.Building b : plan.sited().near(all, 40)) if (away(all, b.box()) < (b.bank() > 12 ? b.bank() + 4 : 3)) wrong.add(its + " stands " + away(all, b.box()) + " from " + b.id() + ", whose bank is " + b.bank());
                for (Plan.Placed p : plan.near(all, 64)) {
                    if (p.taken().stream().anyMatch(t -> away(all, t) < 3) || away(all, p.box()) < p.site().bank() + 4) wrong.add(its + " stands in " + p.id() + " or its bank");
                    if (p.views().stream().anyMatch(v -> v.meets(foot, 64))) wrong.add(its + " stands in the picture of " + p.id());
                }
            }
            int across = m.way().getAxis() == Direction.Axis.X ? m.foot().getZ() : m.foot().getX();
            if (Math.abs(Math.floorMod(across, region) - region / 2) < 60) wrong.add(its + " stands by the middle of a region");
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int x : new int[] {foot.minX(), m.foot().getX() + 1, foot.maxX()}) for (int z : new int[] {foot.minZ(), m.foot().getZ() + 1, foot.maxZ()}) {
                low = Math.min(low, ground.floor(x, z));
                high = Math.max(high, ground.floor(x, z));
                if (ground.surface(x, z) - ground.floor(x, z) > 1) wrong.add(its + " stands in deep water");
            }
            if (high - low > 4 || m.foot().getY() - 1 < low || m.foot().getY() - 1 > high) wrong.add(its + " stands on ground from " + low + " to " + high);
            Optional<PowerLines.Mast> to = lines.next(m);
            if (to.isPresent()) {
                next++;
                if (to.get().slot().i() - m.slot().i() == 2) far++;
                if (!lines.held(to.get())) wrong.add(its + " has ropes to one that knows of none");
            } else if (lines.held(m) && m.state() != PowerLines.State.WHOLE) wrong.add(its + " holds ropes");
            if (to.isPresent() && lines.held(m)) both++;
            // Broken ones are broken in pairs.
            if (Math.floorMod(m.slot().i(), 2) == 0) lines.mast(new PowerLines.Slot(m.slot().along(), m.slot().row(), m.slot().i() + 1)).filter(o -> o.state() == PowerLines.State.WHOLE != (m.state() == PowerLines.State.WHOLE)).ifPresent(o -> wrong.add(its + " is not as " + o));
            List<BoundingBox> hang = boxes(start, Rope.class);
            pieces.put(m, start.getPieces().stream().map(StructurePiece::getBoundingBox).toList());
            for (BoundingBox r : hang) {
                // What lies on the ground is on the other side.
                boolean on = to.isPresent() && r.getCenter().subtract(m.foot()).get(m.way().getAxis()) > 0;
                for (int x = r.minX(); on && x <= r.maxX(); x += Math.max(1, Math.min(3, r.maxX() - x))) for (int z = r.minZ(); z <= r.maxZ(); z += Math.max(1, Math.min(3, r.maxZ() - z))) if (ground.surface(x, z) + 1 > r.minY()) wrong.add("a rope from " + its + " goes into the ground at " + x + ", " + z);
                if (new ChunkPos(new BlockPos(r.maxX(), 0, r.maxZ())).getChessboardDistance(new ChunkPos(m.foot())) > 8) wrong.add("a rope from " + its + " goes further than its chunk is seen: " + r);
                for (Sited.Building b : plan.sited().near(r, 0)) if (r.minY() <= b.box().maxY() + 1) wrong.add("a rope from " + its + " hangs at " + r.minY() + " over " + b.id() + ", as high as " + b.box().maxY());
            }
        }
        // Two rows that cross do not go through each other.
        for (Map.Entry<PowerLines.Mast, List<BoundingBox>> a : pieces.entrySet()) for (Map.Entry<PowerLines.Mast, List<BoundingBox>> b : pieces.entrySet()) if (a.getKey().slot().along() == Direction.Axis.X && b.getKey().slot().along() == Direction.Axis.Z && a.getKey().foot().closerThan(b.getKey().foot(), 160))
            for (BoundingBox r : a.getValue()) if (b.getValue().stream().anyMatch(r::intersects)) wrong.add(a.getKey() + " and " + b.getKey() + " go through each other");
        int all = masts.size();
        LOG.info(String.format(Locale.ROOT, "%d masts in 16 landings, %.1f each: %s, by bodies %s, %d in water; ropes from %d, %d of them over a gap, %d with ropes both ways; %.2f ms a mast to find, %.2f for its ropes, %.4f ms a chunk", all, all / 16.0, states, java.util.Arrays.toString(bodies), wet, next, far, both,
                stood / all, hung / all, (stood + hung) / 65536));
        if (all < 16 * 4 || all > 16 * 28) wrong.add(all + " masts");
        if (states.get(PowerLines.State.WHOLE) < all * 0.6 || states.get(PowerLines.State.WHOLE) > all * 0.84 || states.size() < 4) wrong.add("they are " + states);
        if (next < all * 0.3) wrong.add("only " + next + " have ropes that hold");
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));

        // A town where some stand, and a highway under the ropes of others.
        List<PowerLines.Mast> held = masts.stream().filter(m -> lines.next(m).isPresent()).toList();
        Set<ChunkPos> town = held.stream().limit(6).map(m -> new ChunkPos(m.foot())).collect(Collectors.toSet());
        // Where the two are 48 apart it would drive one of them off.
        List<PowerLines.Mast> over = held.stream().filter(m -> Math.sqrt(lines.next(m).get().foot().atY(0).distSqr(m.foot().atY(0))) >= 64 && town.stream().allMatch(t -> away(of(t), new BoundingBox(m.foot())) > 200)).limit(6).toList();
        Set<ChunkPos> road = over.stream().map(m -> new ChunkPos(BlockPos.containing(m.foot().getCenter().lerp(lines.next(m).get().foot().getCenter(), 0.5)))).collect(Collectors.toSet());
        StandInTowns.in(level.getChunkSource().getGenerator(), town::contains, road::contains);
        try {
            Plan.test(level, TestPlaces.all(level));
            PowerLines other = PowerLines.of(level);
            for (PowerLines.Mast m : other.near(landings, 0)) for (ChunkPos t : town) if (away(of(t), new BoundingBox(m.foot()).inflatedBy(3, 0, 3)) < 48) wrong.add("one stands at " + m.foot().toShortString() + ", " + away(of(t), new BoundingBox(m.foot())) + " from a town");
            h.assertTrue(!over.isEmpty(), "no ropes to put a highway under");
            for (PowerLines.Mast m : over) if (!other.mast(m.slot()).equals(Optional.of(m))) wrong.add("a highway far enough off drives away " + m);
            else if (other.next(m).isPresent()) wrong.add("ropes from " + m.foot().toShortString() + " hang over a highway");
            StandInTowns.in(level.getChunkSource().getGenerator(), c -> false, c -> false);

            // Places one sees over far and wide: then some of those masts would stand in the picture.
            Map<ResourceLocation, Place> seen = TestPlaces.all(level);
            seen.replaceAll((id, p) -> new Place(p.size(), p.weights(), p.site(), p.parts(), p.trees(), p.lead(), p.heralds(), p.tracks(), List.of(new Place.View(new Vec3(p.wide() / 2.0, 1.6, p.deep()), new Vec3(p.wide() / 2.0, 1.6, 0), 40)), false, p.kin(), p.ropes(), p.air(), p.heard(), p.rooms()));
            Plan views = Plan.test(level, seen);
            Predicate<PowerLines.Mast> in = m -> views.near(new BoundingBox(m.foot()).inflatedBy(3, 0, 3), 60).stream().anyMatch(p -> p.views().stream().anyMatch(v -> v.meets(new BoundingBox(m.foot()).inflatedBy(3, 0, 3), 60)));
            h.assertTrue(masts.stream().anyMatch(in), "no mast would stand in a picture");
            Predicate<BoundingBox> through = r -> views.near(r, 60).stream().anyMatch(p -> p.views().stream().anyMatch(v -> v.meets(r, 60)));
            h.assertTrue(held.stream().anyMatch(m -> through.test(span(m, lines.next(m).get()))), "no ropes would hang through a picture");
            for (PowerLines.Mast m : PowerLines.of(level).near(landings, 0)) {
                if (in.test(m)) wrong.add("a mast stands in a picture at " + m.foot().toShortString());
                if (PowerLines.of(level).next(m).filter(to -> through.test(span(m, to))).isPresent()) wrong.add("ropes from " + m.foot().toShortString() + " hang through a picture");
                // Nor one that came down; what hangs from the arms alone is of the mast.
                for (BoundingBox r : boxes(start(level, m), Rope.class)) if (Math.max(r.getXSpan(), r.getZSpan()) > 4 && through.test(r)) wrong.add("a rope from " + m.foot().toShortString() + " lies in a picture");
            }
        } finally {
            StandInTowns.in(level.getChunkSource().getGenerator(), c -> false, c -> false);
            Plan.test(level, TestPlaces.all(level));
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** The land under the ropes from one to the next. */
    private static BoundingBox span(PowerLines.Mast from, PowerLines.Mast to) {
        return BoundingBox.fromCorners(from.foot().relative(from.way(), 4), to.foot().relative(from.way(), -4));
    }

    /** The nearest mast to the middle of the level of which that is true. */
    private static PowerLines.Mast nearest(ServerLevel level, String what, Predicate<PowerLines.Mast> such) {
        PowerLines lines = PowerLines.of(level);
        for (int far = 1024; far <= 8192; far += 1024) {
            Optional<PowerLines.Mast> its = lines.near(new BoundingBox(0, 0, 0, 0, 0, 0), far).stream().filter(such).min(Comparator.comparingDouble(m -> m.foot().distSqr(BlockPos.ZERO.atY(m.foot().getY()))));
            if (its.isPresent()) return its.get();
        }
        throw new IllegalStateException("there is no " + what + " anywhere");
    }

    private static void make(ServerLevel level, BoundingBox box) {
        ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).forEach(c -> level.getChunk(c.x, c.z));
    }

    /** The highest block of a finished column's ground: under trees, plants, water and masts. */
    private static int top(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
        while (level.getBlockState(at).is(Trees.TREES) || !level.getBlockState(at).blocksMotion() || BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).getPath().startsWith("pylon_")) at.move(Direction.DOWN);
        return at.getY();
    }

    /** Where the land is not what its noise says: ravines and caves under the foot of a mast, and cliffs beside it. */
    private static final int[][] CUT = {{2088, -1960}, {2024, 1080}, {-456, 1080}, {4632, 3432}, {5784, -2232}, {1208, 504}, {-5144, -2632}, {-168, 3128}};

    /**
     * One of each sort, and some dozens where the land is not simply land: in swamps, beside malls that heap up earth, over ravines
     * and on the edge of cliffs. Made as the world is each is whole, its feet on the ground, the land round it sloped off but no
     * earth heaped up from the foot of a cliff; and the ropes of the first are in one from arm to arm or hang from it, in a wood
     * with no tree in them.
     */
    @GameTest(template = EMPTY, timeoutTicks = 12000)
    public static void aRowIsBuiltWhole(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        PowerLines lines = PowerLines.of(level);
        Predicate<PowerLines.Mast> whole = m -> m.state() == PowerLines.State.WHOLE;
        List<PowerLines.Mast> all = new ArrayList<>();
        all.add(nearest(level, "mast with ropes both ways", whole.and(m -> lines.held(m) && lines.next(m).isPresent())));
        all.add(nearest(level, "mast by a broken one", whole.and(m -> !lines.held(m) && lines.next(m).isEmpty())));
        all.add(nearest(level, "rope over a gap", whole.and(m -> lines.next(m).filter(to -> to.slot().i() == m.slot().i() + 2).isPresent())));
        all.add(nearest(level, "rope through a wood", whole.and(m -> lines.next(m).isPresent() && TestLand.look(level, "mist_wood").biomes().contains(TestLand.biome(level, m.foot().getX(), m.foot().getZ())))));
        all.add(nearest(level, "mast along z", whole.and(m -> m.slot().along() == Direction.Axis.Z && lines.next(m).isPresent())));
        for (PowerLines.State state : List.of(PowerLines.State.HEADLESS, PowerLines.State.FALLEN, PowerLines.State.BASE)) all.add(nearest(level, state.name(), m -> m.state() == state && !m.wet()));
        all.add(nearest(level, "rope that came down", whole.and(m -> !m.wet() && boxes(start(level, m), Rope.class).stream().anyMatch(r -> r.minY() < m.foot().getY() + 2))));
        List<PowerLines.Mast> far = lines.near(new BoundingBox(0, 0, 0, 0, 0, 0), 6000);
        Look flats = TestLand.look(level, "cracked_flats");
        Set<PowerLines.Mast> roped = Set.copyOf(all);
        List<PowerLines.Mast> swamps = far.stream().filter(m -> flats.biomes().contains(TestLand.biome(level, m.foot().getX(), m.foot().getZ()))).limit(12).toList();
        ToIntFunction<PowerLines.Mast> mall = m -> Plan.of(level).sited().near(new BoundingBox(m.foot()).inflatedBy(3, 0, 3), 40).stream().filter(b -> b.bank() > 12).mapToInt(b -> away(new BoundingBox(m.foot()).inflatedBy(3, 0, 3), b.box())).min().orElse(99);
        List<PowerLines.Mast> malls = far.stream().filter(m -> mall.applyAsInt(m) < 40).sorted(Comparator.comparingInt(mall)).limit(5).toList();
        h.assertTrue(swamps.size() == 12 && malls.size() == 5, swamps.size() + " stand in swamps and " + malls.size() + " by malls");
        all.addAll(swamps);
        all.addAll(malls);
        for (int[] at : CUT) all.add(far.stream().min(Comparator.comparingDouble(m -> m.foot().distToCenterSqr(at[0], m.foot().getY(), at[1]))).orElseThrow());
        List<String> wrong = new ArrayList<>();
        TestLand.inTurn(h, all.stream().distinct().iterator(), m -> built(level, lines, m, roped.contains(m), wrong), () -> known(h, level, all.getFirst(), wrong));
    }

    /** What the game and the other mods know of a mast. */
    private static void known(GameTestHelper h, ServerLevel level, PowerLines.Mast first, List<String> wrong) {
        // By command it comes from some chunks off too, by the world from its own alone.
        Holder<Structure> pylon = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(ApocLand.id("pylon")).orElseThrow();
        ChunkPos off = new ChunkPos(new ChunkPos(first.foot()).x + 1, new ChunkPos(first.foot()).z + 1);
        if (!begins(level, off, level) || begins(level, off, LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()))) wrong.add("beside its chunk a mast begins " + begins(level, off, level) + " by command");
        for (String not : List.of("apoc_raid:renewed", "apoc_ark:unnamed")) if (pylon.is(TagKey.create(Registries.STRUCTURE, ResourceLocation.parse(not)))) wrong.add("masts are in " + not);
        if (!pylon.is(TagKey.create(Registries.STRUCTURE, ResourceLocation.parse("apoc_ark:unmarked")))) wrong.add("every mast has a mark on the chart");
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    private static boolean begins(ServerLevel level, ChunkPos at, LevelHeightAccessor by) {
        Structure pylon = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ApocLand.id("pylon"));
        return pylon.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0, by, b -> true).isValid();
    }

    /** @param roped whether its ropes are looked at too: that takes many more chunks */
    private static void built(ServerLevel level, PowerLines lines, PowerLines.Mast m, boolean roped, List<String> wrong) {
        String its = m.state() + " at " + m.foot().toShortString();
        ChunkPos chunk = new ChunkPos(m.foot());
        StructureStart start = level.getChunk(chunk.x, chunk.z).getStartForStructure(level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ApocLand.id("pylon")));
        if (start == null || !start.isValid()) {
            wrong.add(its + " does not begin in its chunk");
            return;
        }
        BoundingBox box = boxes(start, MastPart.class).getFirst();
        make(level, (roped ? start.getBoundingBox() : box).inflatedBy(8));
        StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);
        StructureStart read = StructureStart.loadStaticStart(context, start.createTag(context, chunk), level.getSeed());
        if (read == null || !read.createTag(context, chunk).equals(start.createTag(context, chunk)) || !read.getPieces().stream().map(StructurePiece::getBoundingBox).toList().equals(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList())) wrong.add(its + " is not itself when it is read again");

        Map<String, Long> cells = BlockPos.betweenClosedStream(box).map(p -> BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath()).filter(n -> n.startsWith("pylon_")).collect(Collectors.groupingBy(n -> n, Collectors.counting()));
        Map<String, Integer> of = m.state() == PowerLines.State.FALLEN ? Map.of("pylon_fallen_foot", 1, "pylon_fallen_head", 1)
                : m.state() == PowerLines.State.BASE ? Map.of("pylon_base", 1) : m.state() == PowerLines.State.HEADLESS ? Map.of("pylon_base", 1, "pylon_body", m.bodies()) : Map.of("pylon_base", 1, "pylon_body", m.bodies(), "pylon_head", 1);
        if (!cells.keySet().equals(of.keySet())) wrong.add(its + " is of " + cells.keySet());
        of.forEach((name, n) -> {
            long is = cells.getOrDefault(name, 0L), one = block(name).getStateDefinition().getProperty("part").getPossibleValues().size();
            // Of one in water that is not there which would be in the ground.
            if (m.wet() ? is > n * one || is < n * one - 24 : is != n * one) wrong.add(its + " has " + is + " cells of " + name + ", not " + n + " times " + one);
        });

        // Its foot, and the land round it.
        BoundingBox foot = m.state() == PowerLines.State.FALLEN ? half(m) : new BoundingBox(m.foot()).inflatedBy(3, 0, 3);
        int bank = m.wet() ? 0 : m.state() == PowerLines.State.FALLEN ? 3 : 4, ground = m.foot().getY() - 1, shaped = 0, cliff = 0, untouched = 0;
        // Near a building the game has fitted the land to that, and the noise says nothing.
        boolean alone = Plan.of(level).sited().near(foot, 16).isEmpty();
        Ground was = Ground.of(Source.of(level));
        Look.Here looks = new Look.Here(level);
        for (int x = foot.minX() - bank; x <= foot.maxX() + bank; x++) for (int z = foot.minZ() - bank; z <= foot.maxZ() + bank; z++) {
            int dx = Math.max(0, Math.max(foot.minX() - x, x - foot.maxX())), dz = Math.max(0, Math.max(foot.minZ() - z, z - foot.maxZ())), away = (int) Math.sqrt(dx * dx + dz * dz), top = top(level, x, z);
            // Whatever was there, puddle or ravine, under a mast in water there is ground for each of its feet, under another all over.
            BlockPos under = new BlockPos(x, ground, z);
            if (away == 0 && !level.getBlockState(under).blocksMotion() && (!m.wet() || BuiltInRegistries.BLOCK.getKey(level.getBlockState(under.above()).getBlock()).getPath().startsWith("pylon_"))) wrong.add(its + " stands on " + level.getBlockState(under) + " at " + under.toShortString() + ", the land is at " + top);
            if (m.wet() || away > bank || !level.getFluidState(new BlockPos(x, top + 1, z)).isEmpty()) continue;
            BlockState on = level.getBlockState(new BlockPos(x, top, z));
            if (Math.abs(top - ground) > away) {
                // Too steep to be met: then it has come nearer, by no more than the bank is wide there.
                if (away == 0) wrong.add(its + ": the land is at " + top + " under it, not at " + ground + ": " + x + ", " + z);
                if (top == was.floor(x, z)) untouched++;
                cliff++;
            }
            if (alone && away > 0 && on.is(CoverFeature.GROUND) && top - was.floor(x, z) > bank + 1 - away) wrong.add(its + ": " + away + " off earth is heaped up from " + was.floor(x, z) + " to " + top + ": " + x + ", " + z);
            if (top != was.floor(x, z)) shaped++;
            if (looks.at(x, top, z) != null && !on.is(CoverFeature.GROUND) && on.is(GroundFeature.EARTH)) wrong.add(its + " shows the game's " + on.getBlock() + " at " + x + ", " + z);
        }
        // Out of a ravine a column may have come up to where it was before that was cut.
        if (untouched > 3) wrong.add(its + ": " + untouched + " columns round it do not meet it, and nobody touched them");
        LOG.info("{} at {}, {} bodies, {}, in {}: {} columns shaped, {} of a cliff", m.state(), m.foot().toShortString(), m.bodies(), m.slot(), TestLand.biome(level, m.foot().getX(), m.foot().getZ()).unwrapKey().orElseThrow().location(), shaped, cliff);
        if (!roped) return;

        int trees = 0;
        for (BoundingBox r : boxes(start, Rope.class)) for (BlockPos p : BlockPos.betweenClosed(r.minX() - 1, r.minY() - 1, r.minZ() - 1, r.maxX() + 1, r.maxY() + 1, r.maxZ() + 1)) if (level.getBlockState(p).is(Trees.TREES)) trees++;
        if (trees > 0) wrong.add(trees + " blocks of trees touch the ropes of " + its);
        int hangs = 0, lies = 0, gone = 0;
        if (m.state() == PowerLines.State.WHOLE) for (int[] arm : ARMS) {
            Direction right = m.way().getOpposite().getClockWise();
            BlockPos at = m.foot().relative(right, arm[0]).atY(m.head() + arm[1]);
            Optional<PowerLines.Mast> to = lines.next(m);
            for (Direction side : new Direction[] {m.way(), m.way().getOpposite()}) {
                int most = side == m.way() && to.isPresent() ? Math.abs(to.get().foot().subtract(m.foot()).get(m.way().getAxis())) - 1 : 64;
                int[] rope = follow(level, at, side, most);
                String goes = "the rope of " + its + " from " + at.toShortString() + " to the " + side;
                if (side == m.way() ? to.isPresent() : lines.held(m)) {
                    if (side == m.way() && (rope[0] < most || rope[1] != 8 * (to.get().head() + arm[1]))) wrong.add(goes + " is broken after " + rope[0] + " of " + most + " blocks, at " + rope[1] / 8.0);
                    continue;
                }
                // Torn: it hangs down from where it ends, or comes down to the ground, or is gone.
                BlockPos end = at.relative(side, rope[0]);
                int down = hanging(level, end.relative(side).atY(Math.floorDiv(rope[1], 8)), side.getOpposite());
                if (down > 0) {
                    if (down > 9 || rope[1] % 8 != 0) wrong.add(goes + " hangs " + down + " long from " + rope[1] / 8.0);
                    hangs++;
                } else if (rope[0] > 3) {
                    if (Math.abs(rope[1] / 8.0 - top(level, end.getX(), end.getZ()) - 1) > 1.5) wrong.add(goes + " ends in the air at " + rope[1] / 8.0 + " over " + end.toShortString());
                    lies++;
                } else if (rope[0] > 0) wrong.add(goes + " ends after " + rope[0]);
                else gone++;
            }
        }
        if (gone > hangs + lies) wrong.add(its + " has lost " + gone + " ropes, " + hangs + " hang and " + lies + " lie");
        LOG.info("its ropes: {} hang torn, {} lie on the ground, {} are gone, the others go to {}", hangs, lies, gone, lines.next(m).map(PowerLines.Mast::foot).map(BlockPos::toShortString).orElse("nobody"));
    }

    /** A rope takes no block's place: it goes on behind what stands in its way, and what hangs down ends on it. */
    @GameTest(template = EMPTY)
    public static void aRopeGoesOnlyThroughTheAir(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos from = h.absolutePos(new BlockPos(1, 12, 1)), wall = from.east(2), floor = from.east(5).below(4);
        for (BlockPos p : List.of(wall, floor)) level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        Rope rope = new Rope(from, Direction.EAST, new int[6], 56);
        rope.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random, rope.getBoundingBox(), new ChunkPos(from), from);
        List<BlockPos> cable = BlockPos.betweenClosedStream(rope.getBoundingBox()).filter(p -> level.getBlockState(p).is(block("steel_cable"))).map(BlockPos::immutable).sorted().toList();
        List<BlockPos> is = java.util.stream.Stream.of(from, from.east(), from.east(3), from.east(4), floor.above(3), floor.above(2), floor.above()).sorted().toList();
        boolean stone = level.getBlockState(wall).is(Blocks.STONE) && level.getBlockState(floor).is(Blocks.STONE);
        BlockPos.betweenClosedStream(rope.getBoundingBox()).forEach(p -> level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
        h.assertTrue(stone, "it took a block's place");
        h.assertValueEqual(cable, is, "where the rope is");
        h.succeed();
    }

    /** What the lower half of one that fell lies on. */
    private static BoundingBox half(PowerLines.Mast m) {
        Direction lean = m.lean(), side = lean.getClockWise();
        return BoundingBox.fromCorners(m.foot().relative(lean, -3).relative(side, -4), m.foot().relative(lean, 8).relative(side, 4));
    }

    private static int is(BlockState state, String property) {
        return state.getValue((IntegerProperty) state.getBlock().getStateDefinition().getProperty(property));
    }

    /** Goes along a rope from its clamp as far as each block goes on where the last one ended, {@code most} blocks: how many, and how high it is there, in eighths. */
    private static int[] follow(ServerLevel level, BlockPos clamp, Direction way, int most) {
        int high = 8 * clamp.getY();
        for (int i = 1; i <= most; i++) {
            boolean on = false;
            for (int y = Math.floorDiv(high, 8) - 2; y <= Math.floorDiv(high, 8) + 1 && !on; y++) {
                BlockState its = level.getBlockState(clamp.relative(way, i).atY(y));
                if (!its.is(block("steel_cable")) || is(its, "rise") == 9 || its.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() != way.getAxis()) continue;
                int behind = 8 * y + is(its, "height"), before = behind + is(its, "rise");
                boolean up = its.getValue(BlockStateProperties.HORIZONTAL_FACING) == way;
                if ((up ? behind : before) != high) continue;
                high = up ? before : behind;
                on = true;
            }
            if (!on) return new int[] {i - 1, high};
        }
        return new int[] {most, high};
    }

    /** How many blocks of rope hang straight down under {@code from}, on the side that they face. */
    private static int hanging(ServerLevel level, BlockPos from, Direction facing) {
        int n = 0;
        for (BlockState its = level.getBlockState(from.below()); its.is(block("steel_cable")) && is(its, "rise") == 9 && its.getValue(BlockStateProperties.HORIZONTAL_FACING) == facing; its = level.getBlockState(from.below(n + 1))) n++;
        return n;
    }

    /** A span made from one end and from the other is the same, mast, ropes and ground; so is one that fell, over the edge of its chunk. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aRowIsTheSameWhicheverChunkIsFirst(GameTestHelper h) {
        ServerLevel one = TestLand.level(h.getLevel().getServer(), TestLand.ONE), other = TestLand.level(h.getLevel().getServer(), TestLand.OTHER);
        PowerLines lines = PowerLines.of(one);
        List<String> wrong = new ArrayList<>();
        for (PowerLines.Mast m : List.of(nearest(one, "rope", m -> lines.next(m).isPresent()), nearest(one, "fallen one", m -> m.state() == PowerLines.State.FALLEN))) {
            h.assertValueEqual(PowerLines.of(other).mast(m.slot()), Optional.of(m), "the same mast in the same land");
            StructureStart start = start(one, m);
            BoundingBox round = start.getBoundingBox().inflatedBy(5);
            List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(round.minX() >> 4, round.minZ() >> 4), new ChunkPos(round.maxX() >> 4, round.maxZ() >> 4)).toList();
            chunks.forEach(c -> one.getChunk(c.x, c.z));
            chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
            int same = 0;
            for (StructurePiece piece : start.getPieces()) for (BlockPos p : BlockPos.betweenClosed(piece.getBoundingBox().minX(), piece.getBoundingBox().minY(), piece.getBoundingBox().minZ(), piece.getBoundingBox().maxX(), piece.getBoundingBox().maxY(), piece.getBoundingBox().maxZ())) {
                if (one.getBlockState(p) == other.getBlockState(p)) same++;
                else wrong.add(m.state() + " has " + one.getBlockState(p) + " and " + other.getBlockState(p) + " at " + p.toShortString());
            }
            BoundingBox land = boxes(start, MastPart.class).getFirst().inflatedBy(4);
            for (int x = land.minX(); x <= land.maxX(); x++) for (int z = land.minZ(); z <= land.maxZ(); z++) {
                BlockPos a = new BlockPos(x, top(one, x, z), z), b = new BlockPos(x, top(other, x, z), z);
                if (a.equals(b) && (one.getBlockState(a) == other.getBlockState(b) || !one.getBlockState(a).is(CoverFeature.GROUND))) same++;
                else wrong.add("by " + m.state() + " the land is " + one.getBlockState(a) + " at " + a.toShortString() + " and " + other.getBlockState(b) + " at " + b.getY());
            }
            LOG.info("{} at {} made both ways round: {} blocks alike, {} not", m.state(), m.foot().toShortString(), same, wrong.size());
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }
}
