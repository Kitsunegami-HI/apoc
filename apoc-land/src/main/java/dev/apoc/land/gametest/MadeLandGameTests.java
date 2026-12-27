package dev.apoc.land.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.LandAir;
import dev.apoc.land.look.Look;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.Rims;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The land as it is made: its ground, what stands on it, towns and buildings in it ({@link TestLand}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class MadeLandGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** Half the side, in chunks, of what is looked at; one more is made all round, for what reaches over. */
    private static final int LOOK = 2;
    /** So many blocks of the land may be others where another chunk was first. */
    private static final int OTHERWISE = 16;
    /** How far a look may go over into the next, in blocks. */
    private static final int BLEND = 12;
    /** What trees are of but for their leaves. */
    private static final Set<Block> WOOD = Stream.of("town_trunk", "town_branch", "bare_trunk", "bare_branch", "charred_trunk", "charred_branch", "birch_trunk", "birch_branch", "great_roots", "great_trunk", "great_trunk_top", "great_log").map(MadeLandGameTests::ours).collect(Collectors.toUnmodifiableSet());
    /** Plants of two blocks, one on the other. */
    private static final Set<Block> TALL = Set.of(ours("silver_grass"), ours("tall_dry_grass"), ours("dead_reeds"));
    private static final Set<Block> LEAVES = Set.of(ours("town_leaves"), ours("town_leaves_pine"), ours("town_leaves_withered"), ours("snowy_leaves"));
    private static final Set<Block> PLANTS = Stream.concat(TALL.stream(), Stream.of("weeds", "shrub", "leaf_litter", "moss_carpet_patch", "dry_grass", "dry_bush", "twigs", "ash_cover", "fern", "dwarf_bamboo").map(MadeLandGameTests::ours)).collect(Collectors.toUnmodifiableSet());
    /** What the game has on top of its own land. */
    private static final Set<Block> GAMES = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.SAND, Blocks.RED_SAND, Blocks.SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SNOW_BLOCK, Blocks.POWDER_SNOW);
    private static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, ApocLand.id("ground"));

    private static final List<String> LOOKS = List.of("wild_grass", "mist_wood", "cedar_hills", "cedar_grove", "dead_wood", "cracked_flats", "ash_waste", "snow_field", "snow_wood", "high_snow");

    private MadeLandGameTests() {}

    private static boolean wood(BlockState state) {
        return WOOD.contains(state.getBlock());
    }

    private static Block ours(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", name)).orElseThrow();
    }

    /** Each look of the land where there is enough of it: its own ground and none of the game's to be seen, trees that stand on it and are whole, and as much of it under plants and leaves as is meant. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theLandHasItsOwnGround(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<String> wrong = new ArrayList<>();
        for (String name : LOOKS) {
            Look look = TestLand.look(level, name);
            ChunkPos middle = TestLand.middle(level, name, 48);
            make(level, middle, LOOK + 1);
            Tally all = tally(level, look, middle, null);
            LOG.info("{} at chunk {}: {}", name, middle, all);
            if (!all.games.isEmpty()) wrong.add(name + " shows ground of the game's at " + few(all.games));
            if (all.own * 100 < all.columns * 95) wrong.add(name + " has its own ground on " + all.own + " of " + all.columns + " columns");
            if (all.loose != 0) wrong.add(name + " has " + all.loose + " trees in the air");
            if (!all.floating.isEmpty()) wrong.add(name + " has plants on nothing at " + few(all.floating));
            if (!look.trees().isEmpty() && all.trees == 0) wrong.add(name + " has no tree");
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** @param columns those looked at, off water */
    private static final class Tally {
        int columns, own, planted, shaded, trees, loose;
        final Map<Block, Integer> tops = new HashMap<>();
        final List<BlockPos> games = new ArrayList<>(), floating = new ArrayList<>();

        @Override
        public String toString() {
            return String.format(java.util.Locale.ROOT, "%d columns, %.1f%% of its own ground, %.1f%% under plants, %.1f%% under leaves, %d trees and logs (%d in the air), on top %s", columns, 100.0 * own / columns, 100.0 * planted / columns,
                    100.0 * shaded / columns, trees, loose, tops.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).map(e -> BuiltInRegistries.BLOCK.getKey(e.getKey()).getPath() + " " + e.getValue()).toList());
        }
    }

    private static List<String> few(List<BlockPos> at) {
        return Stream.concat(at.stream().limit(6).map(Vec3i::toShortString), Stream.of("in all " + at.size())).toList();
    }

    /** What the chunks round {@code middle} look like from above, where all round is of that look; but for what is in {@code but}. */
    private static Tally tally(ServerLevel level, Look look, ChunkPos middle, BoundingBox but) {
        Tally all = new Tally();
        Set<BlockPos> wood = new HashSet<>();
        List<BoundingBox> built = buildings(level, middle);
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - LOOK, middle.z - LOOK).getBlockAt(0, 0, 0), new ChunkPos(middle.x + LOOK, middle.z + LOOK).getBlockAt(15, 0, 15))) {
            if (but != null && p.getX() >= but.minX() && p.getX() <= but.maxX() && p.getZ() >= but.minZ() && p.getZ() <= but.maxZ()) continue;
            if (built.stream().anyMatch(b -> b.isInside(p.getX(), b.minY(), p.getZ())) || !within(level, look, p.getX(), p.getZ())) continue;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(p.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1, p.getZ());
            boolean shaded = false, planted = false;
            BlockState state;
            for (state = level.getBlockState(at); !state.blocksMotion() && state.getFluidState().isEmpty() || wood(state) || LEAVES.contains(state.getBlock()); state = level.getBlockState(at.move(0, -1, 0))) {
                shaded |= LEAVES.contains(state.getBlock());
                if (wood(state)) wood.add(at.immutable());
                if (!PLANTS.contains(state.getBlock())) continue;
                planted = true;
                BlockState under = level.getBlockState(at.below());
                if (!under.isFaceSturdy(level, at.below(), Direction.UP) && !(TALL.contains(state.getBlock()) && under.is(state.getBlock()))) all.floating.add(at.immutable());
            }
            BlockState its = state;
            if (!state.getFluidState().isEmpty() || look.shelf().filter(s -> its.is(s.block().getBlock())).isPresent()) continue;
            all.columns++;
            all.tops.merge(state.getBlock(), 1, Integer::sum);
            if (planted) all.planted++;
            if (shaded) all.shaded++;
            if (GAMES.contains(state.getBlock())) all.games.add(at.immutable());
            BlockState top = state;
            if (Stream.of(Stream.of(look.ground().top(), look.ground().under()), look.ground().patches().stream().map(Look.Patch::block), look.ground().paths().stream().map(Look.Paths::block), look.ground().rock().stream()).flatMap(b -> b).anyMatch(b -> top.is(b.getBlock()))) all.own++;
        }
        for (Set<BlockPos> tree : trees(level, wood)) {
            all.trees++;
            if (tree.stream().noneMatch(p -> !wood(level.getBlockState(p.below())) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && !LEAVES.contains(level.getBlockState(p.below()).getBlock()))) all.loose++;
        }
        return all;
    }

    /** The ground that buildings of apoc-facility take there, with the bank round each: which of them stands where changes with every new one. */
    private static List<BoundingBox> buildings(ServerLevel level, ChunkPos middle) {
        Registry<Structure> all = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return ChunkPos.rangeClosed(middle, LOOK + 1).flatMap(c -> level.structureManager().startsForStructure(c, s -> all.getKey(s).getNamespace().equals("apoc_facility")).stream()).distinct()
                .map(start -> start.getBoundingBox().inflatedBy(Rims.BANK)).toList();
    }

    /** Whether all round is of that look, and no place of the wild takes the ground there or has it shaped. */
    private static boolean within(ServerLevel level, Look look, int x, int z) {
        if (!Plan.of(level).near(new BoundingBox(x, 0, z, x, 0, z), Rims.BANK).isEmpty()) return false;
        for (int dx = -BLEND; dx <= BLEND; dx += 4) for (int dz = -BLEND; dz <= BLEND; dz += 4) if (!TestLand.is(level, look, x + dx, z + dz)) return false;
        return true;
    }

    /** The trees any of {@code wood} is of, each with all of its wood, corners touching. */
    private static List<Set<BlockPos>> trees(BlockGetter level, Set<BlockPos> wood) {
        List<Set<BlockPos>> all = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos from : wood) {
            if (!seen.add(from)) continue;
            Set<BlockPos> tree = new HashSet<>(Set.of(from));
            Deque<BlockPos> open = new ArrayDeque<>(tree);
            while (!open.isEmpty()) for (BlockPos n : BlockPos.betweenClosed(open.peek().offset(-1, -1, -1), open.poll().offset(1, 1, 1))) if (wood(level.getBlockState(n)) && seen.add(n.immutable())) {
                tree.add(n.immutable());
                open.add(n.immutable());
            }
            all.add(tree);
        }
        return all;
    }

    private static void make(ServerLevel level, ChunkPos middle, int round) {
        ChunkPos.rangeClosed(middle, round).forEach(c -> level.getChunk(c.x, c.z));
    }

    /**
     * A wood made from one end and from the other is the same wood, over the edges of its chunks too: no block of a tree is
     * another one. Of what lies and grows below them hardly any is, but where the game has put its mushrooms, its lumps of dirt and ore or
     * its lakes of lava, and what would grow on that: those it strews over the border of a chunk, before or after the next one's land is laid.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theSameLandWhicheverChunkIsFirst(GameTestHelper h) {
        ServerLevel one = TestLand.level(h.getLevel().getServer(), TestLand.ONE), other = TestLand.level(h.getLevel().getServer(), TestLand.OTHER);
        List<String> wrong = new ArrayList<>();
        for (String name : LOOKS) {
            ChunkPos middle = TestLand.middle(one, name, 48);
            List<ChunkPos> chunks = ChunkPos.rangeClosed(middle, LOOK + 1).toList();
            chunks.forEach(c -> one.getChunk(c.x, c.z));
            chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
            int same = 0, strewn = 0;
            Map<String, Integer> not = new TreeMap<>();
            List<BlockPos> where = new ArrayList<>(), trees = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - LOOK, middle.z - LOOK).getBlockAt(0, 0, 0), new ChunkPos(middle.x + LOOK, middle.z + LOOK).getBlockAt(15, 0, 15))) {
                int low = Math.min(one.getHeight(Heightmap.Types.OCEAN_FLOOR, p.getX(), p.getZ()), other.getHeight(Heightmap.Types.OCEAN_FLOOR, p.getX(), p.getZ())) - 25;
                for (int y = low; y < low + 64; y++) {
                    BlockState a = one.getBlockState(p.atY(y)), b = other.getBlockState(p.atY(y));
                    if (!our(a) && !our(b)) continue;
                    boolean tree = Stream.of(a, b).anyMatch(s -> wood(s) || LEAVES.contains(s.getBlock()));
                    if (a == b) same++;
                    else if (!tree && strewn(one, other, p.atY(y))) strewn++;
                    else {
                        not.merge(BuiltInRegistries.BLOCK.getKey(a.getBlock()).getPath() + "/" + BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath(), 1, Integer::sum);
                        where.add(p.atY(y));
                        if (tree) trees.add(p.atY(y));
                    }
                }
            }
            LOG.info("{} made both ways round: {} of our blocks alike, {} not where the game has strewn something, {} besides: {}, at {}", name, same, strewn, where.size(), not, few(where));
            if (same < 5000 || where.size() > OTHERWISE) wrong.add(name + ": " + where.size() + " of " + same + " blocks are not the same the other way round: " + not + " at " + few(where));
            if (!trees.isEmpty()) wrong.add(name + ": its trees are not the same the other way round: " + not + " at " + few(trees));
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Whether there or right below, in one of the two, is something of the game's own that is no water. */
    private static boolean strewn(ServerLevel one, ServerLevel other, BlockPos at) {
        for (int down = 0; down <= 2; down++) {
            BlockState a = one.getBlockState(at.below(down)), b = other.getBlockState(at.below(down));
            if (a != b && Stream.of(a, b).anyMatch(s -> !our(s) && !s.isAir() && !s.getFluidState().is(FluidTags.WATER))) return true;
            if (a.blocksMotion() && b.blocksMotion()) return false;
        }
        return false;
    }

    private static boolean our(BlockState state) {
        return wood(state) || LEAVES.contains(state.getBlock()) || PLANTS.contains(state.getBlock()) || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("apoc_facility");
    }

    /**
     * The land is whole blocks, and a hillside of them is no staircase: fern grows at the foot of its steps and nowhere else, more
     * lies there and on their edges than on the level; and where it is steep rock shows in one or two edges of ten, and moss hangs over others.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theStepsOfAHillsideAreOvergrown(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Look look = TestLand.look(level, "cedar_hills");
        ChunkPos middle = TestLand.nearest(level, look.biomes()::contains, 64).orElseThrow();
        make(level, middle, 4);
        Block fern = ours("fern"), rock = ours("rough_rock"), moss = ours("moss_ground");
        int ferns = 0, steep = 0, rocks = 0, mossy = 0;
        int[] foot = new int[2], edge = new int[2], flat = new int[2];
        List<BlockPos> wrong = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - 3, middle.z - 3).getBlockAt(0, 0, 0), new ChunkPos(middle.x + 3, middle.z + 3).getBlockAt(15, 0, 15))) {
            BlockPos at = top(level, p.getX(), p.getZ());
            BlockState ground = level.getBlockState(at), over = level.getBlockState(at.above());
            if (!within(level, look, p.getX(), p.getZ()) || !ground.is(GROUND) || !over.getFluidState().isEmpty()) continue;
            if (!ground.isCollisionShapeFullBlock(level, at)) wrong.add(at);
            int higher = 0, lower = 0;
            for (Direction way : Direction.Plane.HORIZONTAL) {
                int beside = top(level, at.getX() + way.getStepX(), at.getZ() + way.getStepZ()).getY();
                if (beside > at.getY()) higher++;
                if (beside < at.getY()) lower++;
            }
            if (over.is(fern)) {
                ferns++;
                if (higher == 0) wrong.add(at);
            }
            if (!wood(over)) count(higher > 0 ? foot : lower > 0 ? edge : flat, PLANTS.contains(over.getBlock()));
            boolean falls = Math.max(Math.abs(top(level, at.getX() + 3, at.getZ()).getY() - top(level, at.getX() - 3, at.getZ()).getY()), Math.abs(top(level, at.getX(), at.getZ() + 3).getY() - top(level, at.getX(), at.getZ() - 3).getY())) >= 3;
            if (lower > 0 && falls) {
                steep++;
                if (ground.is(rock)) rocks++;
                if (ground.is(moss)) mossy++;
            } else if (ground.is(rock) || ground.is(moss)) wrong.add(at);
        }
        LOG.info("steps of cedar_hills: {} ferns; plants on {}% of the feet, {}% of the edges, {}% of the level ground; of {} steep edges {} are rock and {} moss; wrong at {}", ferns, 100 * foot[1] / foot[0], 100 * edge[1] / edge[0], 100 * flat[1] / flat[0], steep, rocks, mossy, few(wrong));
        h.assertTrue(wrong.isEmpty(), "fern on the level, rock or moss in it, or ground that is no whole block at " + few(wrong));
        h.assertTrue(ferns > 40 && foot[1] * 1.2 / foot[0] > 1.5 * flat[1] / flat[0], ferns + " ferns, " + foot[1] + " of " + foot[0] + " feet of steps overgrown, of the level ground " + flat[1] + " of " + flat[0]);
        h.assertTrue(rocks * 20 > steep && rocks * 4 < steep && mossy * 20 > steep, "of " + steep + " steep edges " + rocks + " are rock and " + mossy + " moss");
        h.succeed();
    }

    /** The highest block of the ground, under trees and plants. */
    private static BlockPos top(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
        while (wood(level.getBlockState(at)) || LEAVES.contains(level.getBlockState(at).getBlock()) || !level.getBlockState(at).blocksMotion()) at.move(0, -1, 0);
        return at.immutable();
    }

    /** On the cracked flats reeds stand by water, there are some, and none on dry mud away from it. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void reedsStandByWater(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Look look = TestLand.look(level, "cracked_flats");
        ChunkPos middle = TestLand.nearest(level, look.biomes()::contains, 48).orElseThrow();
        // Far enough round for there to be both.
        make(level, middle, 7);
        Block reeds = ours("dead_reeds");
        int by = 0;
        List<BlockPos> dry = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - 6, middle.z - 6).getBlockAt(0, 0, 0), new ChunkPos(middle.x + 6, middle.z + 6).getBlockAt(15, 0, 15))) {
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
            if (!level.getBlockState(at).is(reeds)) continue;
            if (BlockPos.betweenClosedStream(at.offset(-5, -3, -5), at.offset(5, 0, 5)).anyMatch(w -> level.getFluidState(w).is(FluidTags.WATER))) by++;
            else dry.add(at);
        }
        LOG.info("{} reeds by water, {} away from it", by, dry.size());
        h.assertTrue(by > 20 && dry.isEmpty(), by + " reeds stand by water, and away from it " + few(dry));
        h.succeed();
    }

    /**
     * A river of the snow country is open water between shelves of ice: they stand out from its banks and no further than said, nothing of it freezes as the world is made or
     * later, though it is cold enough; and no thin layer of the game's snow lies on ours.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theRiversOfTheSnowCountryStayOpen(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        // One that runs through the snow, no mouth by the sea.
        Look field = TestLand.look(level, "snow_field"), wood = TestLand.look(level, "snow_wood");
        BiPredicate<Integer, Integer> snowy = (x, z) -> field.biomes().contains(TestLand.biome(level, x, z)) || wood.biomes().contains(TestLand.biome(level, x, z));
        ChunkPos middle = null;
        for (int ring = 0; ring < 250 && middle == null; ring++) for (int i = -ring; i <= ring && middle == null; i++) for (int k = -ring; k <= ring && middle == null; k += Math.abs(i) == ring ? 1 : Math.max(1, 2 * ring)) {
            int x = 48 * i + 8, z = 48 * k + 8;
            if (TestLand.biome(level, x, z).is(Biomes.FROZEN_RIVER) && (snowy.test(x - 32, z) && snowy.test(x + 32, z) || snowy.test(x, z - 32) && snowy.test(x, z + 32))) middle = new ChunkPos(new BlockPos(x, 0, z));
        }
        h.assertTrue(middle != null, "no river runs through the snow");
        make(level, middle, 5);
        Block shelf = ours("shore_ice"), snow = ours("snow_ground");
        int ice = 0, open = 0;
        List<BlockPos> frozen = new ArrayList<>(), adrift = new ArrayList<>(), covered = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - 4, middle.z - 4).getBlockAt(0, 0, 0), new ChunkPos(middle.x + 4, middle.z + 4).getBlockAt(15, 0, 15))) {
            BlockPos at = new BlockPos(p.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1, p.getZ());
            BlockState top = level.getBlockState(at);
            if (top.is(Blocks.SNOW) && (level.getBlockState(at.below()).is(snow) || level.getBlockState(at.below()).is(ours("town_soil")))) covered.add(at);
            // By the sea ice of its drifts in, which the game puts there with the land.
            if (!level.getBiome(at).is(Biomes.FROZEN_RIVER) || Direction.Plane.HORIZONTAL.stream().anyMatch(d -> level.getBiome(at.relative(d, 8)).is(BiomeTags.IS_OCEAN))) continue;
            if (top.is(Blocks.ICE)) frozen.add(at);
            else if (top.is(shelf)) {
                ice++;
                if (BlockPos.betweenClosedStream(at.offset(-7, 0, -7), at.offset(7, 0, 7)).noneMatch(b -> level.getBlockState(b).is(GROUND))) adrift.add(at);
            } else if (top.is(Blocks.WATER)) {
                open++;
                Biome biome = level.getBiome(at).value();
                if (!biome.coldEnoughToSnow(at) || biome.shouldFreeze(level, at) || biome.shouldFreeze(level, at, false)) frozen.add(at);
            }
        }
        LOG.info("a river in the snow at chunk {}: {} of ice, {} of open water", middle, ice, open);
        h.assertTrue(ice > 60 && open > 200, "of a river there are " + ice + " blocks of ice and " + open + " of water");
        h.assertTrue(frozen.isEmpty() && adrift.isEmpty() && covered.isEmpty(), "frozen " + few(frozen) + ", ice far from a bank " + few(adrift) + ", snow on snow " + few(covered));
        h.succeed();
    }

    /**
     * Each land has its own air, all of it where there is nothing else for some way round; the sea has none. Walking from one
     * into the next one is told of less of the one and more of the other, and standing still of nothing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void eachLandHasItsOwnAir(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        for (String name : List.of("wild_grass", "mist_wood", "cedar_hills", "dead_wood", "cracked_flats", "ash_waste", "snow_field", "snow_wood", "high_snow")) {
            Look look = TestLand.look(level, name);
            BlockPos at = (look.within().isEmpty() ? TestLand.middle(level, name, 64) : TestLand.whole(level, name, 64).orElseThrow()).getMiddleBlockPosition(100);
            Map<ResourceLocation, Float> airs = LandAir.airs(level, at);
            h.assertTrue(airs.keySet().equals(Set.of(look.air().orElseThrow())) && Math.abs(airs.get(look.air().get()) - 1) < 0.01f, "in the middle of " + name + " the air is " + airs);
        }
        h.assertTrue(LandAir.airs(level, TestLand.nearest(level, b -> b.is(BiomeTags.IS_OCEAN), 64).orElseThrow().getMiddleBlockPosition(100)).isEmpty(), "the sea has the air of some land");

        Look wood = TestLand.look(level, "mist_wood");
        ResourceLocation mist = wood.air().orElseThrow();
        BlockPos from = TestLand.nearest(level, wood.biomes()::contains, 64).orElseThrow().getMiddleBlockPosition(100);
        int far = 0;
        while (LandAir.airs(level, from.east(far)).containsKey(mist)) far += 8;
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Airwatcher]"));
        List<Float> told = new ArrayList<>();
        try {
            LandAir.setTestScreen((to, air, strength, ticks) -> {
                if (to == player && air.equals(mist)) told.add(strength);
            });
            for (int x = 0; x <= far; x += 8) {
                player.setPos(from.east(x).getCenter());
                LandAir.look(player);
                LandAir.look(player);
            }
            h.assertTrue(told.size() > 3 && Math.abs(told.getFirst() - 1) < 0.01f && told.getLast() == 0, "on the way out of the wood its mist is told of as " + told);
            for (int i = 1; i < told.size(); i++) h.assertFalse(told.get(i).equals(told.get(i - 1)), "told twice of the same mist: " + told);
            told.clear();
            player.setPos(from.getCenter());
            LandAir.look(player);
            LandAir.look(player);
            h.assertTrue(told.size() == 1 && Math.abs(told.getFirst() - 1) < 0.01f, "back in the wood at once its mist is told of as " + told);
        } finally {
            LandAir.setTestScreen(null);
        }
        h.succeed();
    }

    /** In the middle of a grove there is its air alone, a few steps out less of it and more of that round it, and further off none: both together are always as much as there was before. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aGroveHasItsOwnAir(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        ResourceLocation grove = TestLand.look(level, "cedar_grove").air().orElseThrow(), hills = TestLand.look(level, "cedar_hills").air().orElseThrow();
        BlockPos from = TestLand.middle(level, "cedar_grove", 24).getMiddleBlockPosition(100);
        Map<ResourceLocation, Float> airs = LandAir.airs(level, from);
        h.assertTrue(airs.getOrDefault(grove, 0f) > 0.6f && !airs.containsKey(hills), "in the middle of a grove the air is " + airs);
        List<Float> all = new ArrayList<>();
        for (int x = 0; x < 400 && (all.isEmpty() || all.getLast() > 0); x += 4) {
            airs = LandAir.airs(level, from.east(x));
            float its = airs.getOrDefault(grove, 0f), both = its + airs.getOrDefault(hills, 0f);
            h.assertTrue(both < 1.01f && (its == 0 || its > 0.01f), "on the way out the air is " + airs);
            all.add(its);
        }
        h.assertTrue(all.getLast() == 0 && all.stream().distinct().count() > 4, "on the way out of the grove there is so much of its air: " + all);
        h.succeed();
    }

    /**
     * What is wider than a column stands on its own ground, whole: under each old tree's roots and under each trunk and stone that lies there is firm ground, on every slope; and where a path of
     * the grove climbs its stair goes up from the lower ground to the higher.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void oldTreesStandOnTheirGround(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        // How many blocks each is of, or each length of it.
        Map<Block, Integer> whole = Map.of(ours("great_roots"), 51, ours("great_trunk"), 36, ours("great_trunk_top"), 32, ours("great_log"), 16, ours("boulder"), 8);
        Map<Block, Integer> count = new HashMap<>();
        List<String> wrong = new ArrayList<>();
        int stairs = 0;
        for (String name : LOOKS) {
            ChunkPos middle = TestLand.middle(level, name, 48);
            make(level, middle, LOOK + 2);
            Map<Block, Set<BlockPos>> found = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(new ChunkPos(middle.x - LOOK, middle.z - LOOK).getBlockAt(0, 0, 0), new ChunkPos(middle.x + LOOK, middle.z + LOOK).getBlockAt(15, 0, 15))) for (int y = 50; y < 200; y++) {
                BlockState state = level.getBlockState(p.atY(y));
                if (whole.containsKey(state.getBlock()) && Plan.of(level).near(new BoundingBox(p), 8).isEmpty()) found.computeIfAbsent(state.getBlock(), b -> new HashSet<>()).add(p.atY(y).immutable());
                if (!state.is(ours("shrine_stone_stairs")) || !Plan.of(level).near(new BoundingBox(p), 8).isEmpty()) continue;
                stairs++;
                Direction up = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                if (!level.getBlockState(p.atY(y).relative(up)).blocksMotion() || level.getBlockState(p.atY(y).relative(up.getOpposite())).isCollisionShapeFullBlock(level, p.atY(y).relative(up.getOpposite()))) wrong.add("a stair at " + p.atY(y).toShortString() + " leads nowhere");
            }
            found.forEach((block, cells) -> {
                String what = BuiltInRegistries.BLOCK.getKey(block).getPath();
                Set<BlockPos> seen = new HashSet<>();
                for (BlockPos from : cells) {
                    if (!seen.add(from)) continue;
                    Set<BlockPos> its = new HashSet<>(Set.of(from));
                    Deque<BlockPos> open = new ArrayDeque<>(its);
                    while (!open.isEmpty()) {
                        BlockPos at = open.remove();
                        for (Direction side : Direction.values()) if (level.getBlockState(at.relative(side)).is(block) && its.add(at.relative(side))) open.add(at.relative(side));
                    }
                    seen.addAll(its);
                    count.merge(block, 1, Integer::sum);
                    if (its.size() % whole.get(block) != 0) wrong.add(what + " at " + from.toShortString() + " is of " + its.size() + " blocks");
                    if (block == ours("great_trunk") || block == ours("great_trunk_top")) continue;
                    int low = its.stream().mapToInt(BlockPos::getY).min().orElseThrow();
                    its.stream().filter(at -> at.getY() == low).forEach(at -> {
                        BlockState under = level.getBlockState(at.below());
                        if (!under.is(GROUND)) wrong.add(name + ": " + what + " at " + at.toShortString() + " stands on " + under);
                    });
                }
            });
        }
        LOG.info("Wider than a column: {}, and {} stairs", count, stairs);
        h.assertTrue(count.getOrDefault(ours("great_roots"), 0) >= 3, "only these were found: " + count);
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.subList(0, Math.min(12, wrong.size()))));
        h.succeed();
    }

    /** Where a town is the land is left to whoever builds that, and no tree stands so near that it reaches in. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void townsAreLeftAlone(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.TOWNS);
        Look look = TestLand.look(level, "mist_wood");
        ChunkPos middle = TestLand.nearest(level, look.biomes()::contains, 48).orElseThrow();
        StandInTowns.land = c -> c.getChessboardDistance(middle) == 0;
        try {
            make(level, middle, 2);
        } finally {
            StandInTowns.land = c -> false;
        }
        int games = 0;
        List<BlockPos> in = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(middle.getBlockAt(0, 50, 0), middle.getBlockAt(15, 140, 15))) {
            BlockState state = level.getBlockState(p);
            if (state.is(Blocks.GRASS_BLOCK)) games++;
            else if (our(state)) in.add(p.immutable());
        }
        h.assertTrue(in.isEmpty(), "of ours in the town at " + few(in));
        h.assertTrue(games > 100, "only " + games + " blocks of the game's grass where the town is to be");
        Tally round = tally(level, look, middle, new BoundingBox(middle.getMinBlockX(), 0, middle.getMinBlockZ(), middle.getMaxBlockX(), 0, middle.getMaxBlockZ()));
        LOG.info("Round the town: {}", round);
        h.assertTrue(round.games.isEmpty() && round.trees > 0, "round the town: " + round + ", the game's ground at " + few(round.games));
        h.succeed();
    }

    /**
     * Buildings of apoc-facility in our land: no tree in them or their yards, nothing grown on what was laid there but what they brought, no rock or moss
     * of a steep slope in them, no ground of the game's to be seen in or round them, and right beside them it is as overgrown as further off.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void buildingsStandInTheLand(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<Look> looks = level.registryAccess().registryOrThrow(Look.KEY).stream().toList();
        Map<String, StructureStart> found = new LinkedHashMap<>();
        for (int ring = 0; ring < 60 && found.size() < 9; ring++) for (int i = -ring; i <= ring; i++) for (int k = -ring; k <= ring; k += Math.abs(i) == ring ? 1 : Math.max(1, 2 * ring)) {
            if (!level.getChunkSource().getGeneratorState().possibleStructureSets().stream().filter(s -> s.unwrapKey().orElseThrow().location().getNamespace().equals("apoc_facility"))
                    .anyMatch(at(level, i, k)::contains)) continue;
            ChunkAccess chunk = level.getChunk(i, k, ChunkStatus.STRUCTURE_STARTS);
            chunk.getAllStarts().forEach((structure, start) -> {
                ResourceLocation id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure);
                BlockPos mid = start.isValid() ? start.getBoundingBox().getCenter() : null;
                if (mid == null || !id.getNamespace().equals("apoc_facility") || looks.stream().noneMatch(l -> l.biomes().contains(TestLand.biome(level, mid.getX(), mid.getZ())))) return;
                found.putIfAbsent(id.getPath(), start);
            });
        }
        List<String> wrong = new ArrayList<>();
        Set<Block> slopes = TestLand.steep(level);
        found.forEach((id, start) -> {
            BoundingBox box = pieces(start), round = box.inflatedBy(40);
            Set<BlockPos> its = plantsOf(level, start);
            for (int x = round.minX() >> 4; x <= round.maxX() >> 4; x++) for (int z = round.minZ() >> 4; z <= round.maxZ() >> 4; z++) level.getChunk(x, z);
            int[] by = new int[2], far = new int[2];
            List<BlockPos> games = new ArrayList<>(), wood = new ArrayList<>(), plants = new ArrayList<>(), steep = new ArrayList<>();
            for (int x = round.minX(); x <= round.maxX(); x++) for (int z = round.minZ(); z <= round.maxZ(); z++) {
                int fx = x, fz = z;
                Look look = looks.stream().filter(l -> within(level, l, fx, fz)).findFirst().orElse(null);
                if (look == null) continue;
                int out = Math.max(0, Math.max(Math.max(box.minX() - x, x - box.maxX()), Math.max(box.minZ() - z, z - box.maxZ())));
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
                boolean planted = false;
                BlockState state;
                for (state = level.getBlockState(at); !state.blocksMotion() && state.getFluidState().isEmpty() || wood(state) || LEAVES.contains(state.getBlock()); state = level.getBlockState(at.move(0, -1, 0))) {
                    boolean inside = start.getPieces().stream().map(StructurePiece::getBoundingBox).anyMatch(b -> b.isInside(at));
                    if (inside && (wood(state) || LEAVES.contains(state.getBlock()))) wood.add(at.immutable());
                    if (!PLANTS.contains(state.getBlock())) continue;
                    planted = true;
                    if (inside && !level.getBlockState(at.below()).is(GROUND) && !level.getBlockState(at.below()).is(state.getBlock()) && !its.contains(at)) plants.add(at.immutable());
                }
                if (!state.getFluidState().isEmpty()) continue;
                if (GAMES.contains(state.getBlock()) && !(out == 0 && !state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.SAND))) games.add(at.immutable());
                if (slopes.contains(state.getBlock()) && start.getPieces().stream().anyMatch(p -> p.getBoundingBox().isInside(at))) steep.add(at.immutable());
                if (!state.is(GROUND)) continue;
                if (out > 0 && out <= 8) count(by, planted);
                if (out > 16) count(far, planted);
            }
            LOG.info("{} at {}: {} blocks of wood and leaves in it, plants on what was laid at {}, the game's ground at {}; within 8 blocks {}% of the ground is overgrown, further off {}%", id, box.getCenter().toShortString(), wood.size(), few(plants), few(games),
                    100 * by[1] / Math.max(1, by[0]), 100 * far[1] / Math.max(1, far[0]));
            if (!wood.isEmpty()) wrong.add(id + " has trees in it at " + few(wood));
            if (!plants.isEmpty()) wrong.add(id + " has plants on what was laid at " + few(plants));
            if (!steep.isEmpty()) wrong.add(id + " has in its yard what the land has on a steep slope at " + few(steep));
            if (!games.isEmpty()) wrong.add(id + " shows ground of the game's at " + few(games) + ", the first " + level.getBlockState(games.getFirst()) + " under " + level.getBlockState(games.getFirst().above()) + " in " + level.getBiome(games.getFirst()).unwrapKey().orElseThrow().location());
            if (by[0] > 200 && far[0] > 1000 && by[1] / (double) by[0] < 0.4 * far[1] / far[0]) wrong.add(id + " stands in a bare square: " + by[1] + " of " + by[0] + " columns beside it are overgrown, further off " + far[1] + " of " + far[0]);
        });
        h.assertTrue(found.size() >= 6, "only these were found: " + found.keySet());
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** Where a building's own templates have plants: weeds of its yard, that the land did not grow. */
    private static Set<BlockPos> plantsOf(ServerLevel level, StructureStart start) {
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        Set<BlockPos> its = new HashSet<>();
        for (StructurePiece piece : start.getPieces()) {
            if (!(piece instanceof PoolElementStructurePiece of)) continue;
            var location = StructurePoolElement.CODEC.encodeStart(ops, of.getElement()).getOrThrow().getAsJsonObject().get("location");
            if (location == null) continue;
            StructureTemplate template = level.getServer().getStructureManager().getOrCreate(ResourceLocation.parse(location.getAsString()));
            StructurePlaceSettings turned = new StructurePlaceSettings().setRotation(of.getRotation());
            for (Block plant : PLANTS) template.filterBlocks(of.getPosition(), turned, plant).forEach(b -> its.add(b.pos()));
        }
        return its;
    }

    private static void count(int[] of, boolean planted) {
        of[0]++;
        if (planted) of[1]++;
    }

    private static BoundingBox pieces(StructureStart start) {
        return BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).collect(Collectors.toList())).orElseThrow();
    }

    /** The structure sets that may have something begin in that chunk. */
    private static Set<Holder<?>> at(ServerLevel level, int x, int z) {
        return level.getChunkSource().getGeneratorState().possibleStructureSets().stream().filter(s -> s.value().placement().isStructureChunk(level.getChunkSource().getGeneratorState(), x, z)).collect(Collectors.toSet());
    }
}
