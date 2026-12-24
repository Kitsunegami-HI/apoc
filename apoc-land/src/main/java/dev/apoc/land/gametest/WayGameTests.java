package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.Trees;
import dev.apoc.land.place.Contour;
import dev.apoc.land.place.Fan;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.Track;
import dev.apoc.land.place.Way;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The ways that lead to the places of the wild and what one is to see of these, in chunks made as the world is ({@code place/Track}, {@code place/Fan}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class WayGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";

    private WayGameTests() {}

    private static ResourceLocation facility(String name) {
        return ResourceLocation.fromNamespaceAndPath("apoc_facility", name);
    }

    private static boolean is(BlockState state, String name) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(facility(name));
    }

    private static void make(ServerLevel level, BoundingBox box) {
        ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).forEach(c -> level.getChunk(c.x, c.z));
    }

    /** The slope of the tests nearest the middle whose lead has some length. */
    private static Plan.Placed slope(ServerLevel level) {
        Plan plan = Plan.of(level);
        return Stream.iterate(0, i -> i < 256, i -> i + 1).flatMap(i -> plan.in(Place.Size.MIDDLE, i / 16 - 8, i % 16 - 8).stream()).filter(p -> p.id().equals(TestPlaces.SLOPE) && p.ways().getFirst().length() >= 40)
                .min(Comparator.comparingDouble(p -> p.box().getCenter().distSqr(BlockPos.ZERO))).orElseThrow();
    }

    /** Each column in the boxes of a way, once. */
    private static Set<ChunkPos> columns(Track.Walked way) {
        Set<ChunkPos> all = new LinkedHashSet<>();
        for (BoundingBox box : way.boxes()) for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) all.add(new ChunkPos(x, z));
        return all;
    }

    /** Whatever a lead or a track names is there, for every place of the game. */
    @GameTest(template = EMPTY)
    public static void everyWayIsThere(GameTestHelper h) {
        var ways = h.getLevel().registryAccess().registryOrThrow(Way.KEY);
        for (String name : List.of("flagstone", "trodden")) h.assertTrue(ways.getOptional(ApocLand.id(name)).filter(w -> w.half() == 1).isPresent(), "there is no way " + name + " two wide");
        ways.entrySet().forEach(e -> e.getValue().beside().stream().flatMap(b -> b.things().stream()).forEach(t -> h.assertTrue(BuiltInRegistries.BLOCK.containsKey(t.block()), e.getKey().location() + " has beside it what nobody knows: " + t.block())));
        h.getLevel().registryAccess().registryOrThrow(Place.KEY).entrySet().forEach(e -> {
            Place place = e.getValue();
            Stream.concat(place.lead().stream().map(Place.Lead::way), place.tracks().stream().map(Place.Track::way)).forEach(w -> h.assertTrue(ways.getOptional(w).filter(it -> it.half() > 0).isPresent(), e.getKey().location() + " is led to by no way: " + w));
            place.lead().stream().flatMap(l -> l.beside().stream()).forEach(w -> h.assertTrue(ways.getOptional(w).filter(it -> !it.beside().isEmpty()).isPresent(), e.getKey().location() + " has nothing beside its lead: " + w));
        });
        h.succeed();
    }

    /**
     * A lead lies where the plan says: two wide, whole at the door and worn at its end, nothing on it, no stem beside it, the stones
     * that count beside it. Where it climbs, and nowhere else, there is a stair as people build one: straight, all across, set into
     * the step, so that the land beside it is as high as its top, with stone before it and behind.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aLeadLiesInTheLand(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Plan.Placed placed = slope(level);
        Track.Walked lead = placed.ways().getFirst();
        make(level, BoundingBox.encapsulatingBoxes(lead.boxes()).orElseThrow().inflatedBy(8));
        Contour contour = placed.contour();
        List<String> wrong = new ArrayList<>();
        int stone = 0, gone = 0, near = 0, climbs = 0;
        Map<String, List<BlockPos>> stairs = new TreeMap<>();
        List<String> stones = new ArrayList<>();
        for (ChunkPos column : columns(lead)) {
            int x = column.x, z = column.z;
            if (contour.rims().holds(x, z)) continue;
            boolean on = contour.near(x, z, 0);
            int at = Stream.iterate(0, i -> i <= lead.length(), i -> i + 1).min(Comparator.comparingDouble(i -> Math.hypot(lead.points().get(i).x - x - 0.5, lead.points().get(i).z - z - 0.5))).orElseThrow();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
            while (level.getBlockState(p).is(Trees.TREES) || !level.getBlockState(p).blocksMotion() || is(level.getBlockState(p), "choishi")) {
                BlockState there = level.getBlockState(p);
                if (there.is(BlockTags.LOGS) && contour.near(x, z, 1.4)) wrong.add("a stem or a log at " + p.toShortString());
                if (is(there, "choishi")) stones.add(there.getValues().entrySet().stream().filter(e -> e.getKey().getName().equals("says")).findFirst().orElseThrow().getValue().toString().toLowerCase(Locale.ROOT));
                p.move(Direction.DOWN);
            }
            BlockState ground = level.getBlockState(p), over = level.getBlockState(p.above());
            if (!on) continue;
            int high = (int) lead.points().get(at).y;
            if (Math.abs(p.getY() - high) > 1) wrong.add("it lies at " + p.toShortString() + ", not at " + high);
            if (over.blocksMotion()) wrong.add("on it stands " + over + " at " + p.above().toShortString());
            if (ground.getBlock() instanceof StairBlock) {
                Direction up = ground.getValue(BlockStateProperties.HORIZONTAL_FACING), aside = up.getClockWise();
                stairs.computeIfAbsent(up + " " + p.get(up.getAxis()), k -> new ArrayList<>()).add(p.immutable());
                if (ground.getValue(BlockStateProperties.STAIRS_SHAPE) != StairsShape.STRAIGHT) wrong.add("a corner of a stair at " + p.toShortString());
                // Behind one right before the door is the place's own ground.
                if (!contour.rims().holds(x + up.getStepX(), z + up.getStepZ()) && !is(level.getBlockState(p.relative(up)), "flagstone_path") && !(level.getBlockState(p.relative(up)).getBlock() instanceof StairBlock)) wrong.add("no stone behind the stair at " + p.toShortString());
                if (!is(level.getBlockState(p.relative(up.getOpposite()).below()), "flagstone_path") || level.getBlockState(p.relative(up.getOpposite())).blocksMotion()) wrong.add("no stone before the stair at " + p.toShortString());
                for (Direction side : List.of(aside, aside.getOpposite())) if (!level.getBlockState(p.relative(side)).blocksMotion()) wrong.add("the stair at " + p.toShortString() + " is not set into the land");
                continue;
            }
            if (is(ground, "flagstone_path")) stone++;
            else gone++;
            if (at > 0 && at < 8 && !is(ground, "flagstone_path")) near++;
        }
        for (int i = 1; i < lead.points().size(); i++) if (lead.points().get(i).y != lead.points().get(i - 1).y) climbs++;
        LOG.info("a lead {} long, {} columns of stone, {} gone, of them {} by the door; {} steps, {} stairs; it is counted {}; {} wrong", lead.length(), stone, gone, near, climbs, stairs.values(), stones, wrong.size());
        if (stone < lead.length() || gone == 0 || near > 3) wrong.add(stone + " columns are of stone, " + gone + " are not, " + near + " of them by the door");
        if (climbs == 0 || stairs.size() != climbs || stairs.values().stream().anyMatch(row -> row.size() != 2 || row.getFirst().distManhattan(row.getLast()) != 1)) wrong.add("it climbs " + climbs + " times and has stairs at " + stairs.values());
        if (!stones.contains("one") || stones.size() > 3 || stones.size() != stones.stream().distinct().count()) wrong.add("the stones beside it say " + stones);
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** Between the houses of a place it is trodden from door to door, of the way's own ground, where nobody stands on anything. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTrackIsTroddenFromDoorToDoor(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Plan.Placed placed = Plan.of(level).nearest(TestPlaces.OWN, BlockPos.ZERO, 4096).orElseThrow();
        make(level, placed.box().inflatedBy(4));
        List<Track.Walked> tracks = placed.tracks().stream().filter(t -> t.length() > 0).toList();
        h.assertFalse(tracks.isEmpty(), "no track is there: " + placed);
        Contour contour = placed.contour();
        int soil = 0, all = 0;
        for (Track.Walked track : tracks) for (ChunkPos column : columns(track)) {
            if (contour.rims().holds(column.x, column.z) || !contour.near(column.x, column.z, 0)) continue;
            BlockPos p = level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, new BlockPos(column.x, 0, column.z)).below();
            all++;
            if (is(level.getBlockState(p), "town_soil")) soil++;
            h.assertTrue(level.getBlockState(p).is(CoverFeature.GROUND), "on the track at " + p.toShortString() + " stands " + level.getBlockState(p));
        }
        h.assertTrue(all > 10 && soil * 2 >= all, "only " + soil + " of " + all + " columns of the tracks are of soil");
        h.succeed();
    }

    /** Of a place that stands under trees only the stems keep off, by a block: they stand right beside it, and nothing of them is in it; from another they stay as far as their crowns reach. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void crownsGoOverAPlaceUnderTrees(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Map<ResourceLocation, Integer> nearest = new TreeMap<>(), in = new TreeMap<>();
        for (ResourceLocation id : List.of(TestPlaces.SLOPE, TestPlaces.HUT)) for (Plan.Placed placed : Plan.of(level).near(new BoundingBox(-1600, 0, -1600, 1600, 0, 1600), 0).stream().filter(p -> p.id().equals(id)).limit(6).toList()) {
            BoundingBox box = placed.box();
            make(level, box.inflatedBy(8));
            int high = placed.site().y() + (id.equals(TestPlaces.SLOPE) ? 23 : 7);
            for (BlockPos p : BlockPos.betweenClosed(box.minX() - 8, placed.site().y() - 8, box.minZ() - 8, box.maxX() + 8, high, box.maxZ() + 8)) {
                BlockState state = level.getBlockState(p);
                if (!state.is(Trees.TREES)) continue;
                int off = Math.max(Math.max(box.minX() - p.getX(), p.getX() - box.maxX()), Math.max(box.minZ() - p.getZ(), p.getZ() - box.maxZ()));
                if (off <= 0) in.merge(id, 1, Integer::sum);
                // A stem goes down to the ground, and is no stump.
                else if (state.is(BlockTags.LOGS) && level.getBlockState(p.above(2)).is(BlockTags.LOGS) && level.getBlockState(p.below()).is(CoverFeature.GROUND) && state.getOptionalValue(BlockStateProperties.AXIS).filter(Direction.Axis::isVertical).isPresent()) nearest.merge(id, off, Math::min);
            }
        }
        LOG.info("the nearest stems stand off by {}; in the places' boxes is of trees {}", nearest, in);
        h.assertTrue(in.isEmpty(), "trees reach into " + in);
        int slope = nearest.getOrDefault(TestPlaces.SLOPE, 9);
        h.assertTrue(slope >= 2 && slope <= 3 && nearest.getOrDefault(TestPlaces.HUT, 9) > slope, "the nearest stems stand off by " + nearest);
        h.succeed();
    }

    /**
     * What one is to see of a place is not hidden by what grows: nothing of a tree and no plant stands over the line from the eye
     * to it, between the houses, before them and behind; beside that view, where nobody looks, there are such.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void nothingGrowsIntoAView(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Plan.Placed placed = slope(level);
        BoundingBox round = placed.box().inflatedBy(48);
        make(level, round);
        Map<String, Integer> in = new TreeMap<>();
        List<String> where = new ArrayList<>();
        int beside = 0, lower = 0;
        for (int x = round.minX(); x <= round.maxX(); x++) for (int z = round.minZ(); z <= round.maxZ(); z++) {
            double line = Double.NaN;
            for (Fan view : placed.views()) line = Double.isNaN(line) ? view.line(x, z, 64) : line;
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y > level.getMinBuildHeight(); y--) {
                BlockPos at = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(at);
                if (!state.is(Trees.TREES) && state.blocksMotion()) break;
                boolean grown = state.is(Trees.TREES) || !state.isAir() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("apoc_facility");
                if (!grown) continue;
                if (Double.isNaN(line)) beside += state.is(BlockTags.LOGS) ? 1 : 0;
                // It may reach as high as the line, not over it.
                else if (y + 1 > line + 1e-6) {
                    in.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), 1, Integer::sum);
                    where.add(at.toShortString());
                } else lower++;
            }
        }
        LOG.info("views of {}: {} blocks grow in them below the line, over it {}, {} of wood stand beside them", placed.box().getCenter().toShortString(), lower, in, beside);
        h.assertTrue(in.isEmpty(), "into the view grow " + in + " at " + where.stream().limit(8).toList());
        h.assertTrue(beside > 50, "only " + beside + " blocks of wood stand beside it");
        h.succeed();
    }
}
