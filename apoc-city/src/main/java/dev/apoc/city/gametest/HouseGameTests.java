package dev.apoc.city.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Towns;
import dev.apoc.city.town.Houses;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.TownQuery;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The houses of a town as they are built: which one a place is in, what is in them, whether one gets in and up. */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class HouseGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";

    // ---- The refresh of the map.

    /** Each house of a town is a building of its own that is renewed, all of its lot; a street is none, nor is an open lot. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aHouseIsRenewedByItself(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        Map<Long, ResourceLocation> houses = new HashMap<>();
        int none = 0, several = 0;
        for (ChunkPos c : BuiltTownGameTests.look(level, TestTown.nearest(level))) {
            if (!TownQuery.get().isTown(level, c)) continue;
            LevelChunk chunk = level.getChunk(c.x, c.z);
            Optional<TownQuery.Building> built = TownQuery.get().building(level, c);
            IDimensionInfo of = Towns.of(level);
            int ground = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).getCityGroundLevel();
            BlockPos floor = c.getMiddleBlockPosition(ground + 2);
            Optional<BuildingQuery.Building> found = BuildingQuery.get().at(level, floor);
            h.assertValueEqual(BuildingQuery.get().renewedIn(level, chunk), built.isPresent(), "whether anything is renewed in chunk " + c);
            h.assertValueEqual(found.map(BuildingQuery.Building::type), built.map(TownQuery.Building::id), "the building at " + floor);
            if (built.isEmpty()) {
                none++;
                continue;
            }
            TownQuery.Building lot = built.get();
            if (lot.width() * lot.depth() > 1) several++;
            BuildingQuery.Building house = found.orElseThrow();
            h.assertTrue(house.renewed(), lot + " is not renewed");
            h.assertValueEqual(house.home(), new BlockPos(lot.corner().getMinBlockX() + 8 * lot.width(), 0, lot.corner().getMinBlockZ() + 8 * lot.depth()), "where the time of " + lot + " is told");
            h.assertValueEqual(house.key(), lot.corner().toLong(), "the key of " + lot);
            houses.merge(house.key(), house.type(), (a, b) -> a);
            h.assertTrue(BuildingQuery.get().at(level, floor.above(60)).isEmpty() && BuildingQuery.get().at(level, floor.below(20)).isEmpty(), "the sky over " + lot + ", or the rock under it, is of it");
        }
        h.assertTrue(houses.size() > 20 && several > 0 && none > 20, houses.size() + " houses, " + several + " chunks of bigger ones, " + none + " chunks without");
        h.succeed();
    }

    /**
     * With apoc-raid's refresh of the map a hole in a house's wall is closed and what was built in it is gone, by the time
     * at the middle of its lot; on the lot next to it all stays as it is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void aBrokenHouseIsPutBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Far from every other test and its players.
        ChunkPos lot = new ChunkPos(new ChunkPos(h.absolutePos(BlockPos.ZERO)).x + 700, 700), next = new ChunkPos(lot.x + 1, lot.z);
        ChunkPos.rangeClosed(lot, 2).forEach(c -> level.setChunkForced(c.x, c.z, true));
        LevelChunk chunk = level.getChunk(lot.x, lot.z);
        int y = level.getMaxBuildHeight() - 40;
        BlockPos wall = lot.getMiddleBlockPosition(y), room = wall.above(2), beside = next.getMiddleBlockPosition(y);
        level.setBlockAndUpdate(wall, Blocks.BRICKS.defaultBlockState());
        level.setBlockAndUpdate(beside, Blocks.BRICKS.defaultBlockState());
        Houses.House house = new Houses.House(new TownQuery.Building(ApocCity.id("gametest/house_south"), lot, 1, 1), y - 1, y + 6);
        chunk.setData(Houses.HOUSE, house);
        raid("renewal.Renewals", "look", new Class<?>[] {ServerLevel.class, LevelChunk.class}, level, chunk);
        h.startSequence().thenWaitUntil(() -> ChunkPos.rangeClosed(lot, 1).forEach(c -> h.assertTrue(level.areEntitiesLoaded(c.toLong()), "chunk " + c + " is not there"))).thenExecute(() -> {
            level.destroyBlock(wall, false);
            level.destroyBlock(beside, false);
            level.setBlockAndUpdate(room, Blocks.COBBLESTONE.defaultBlockState());
        }).thenExecuteAfter(45, () -> {
            h.assertTrue(level.getBlockState(wall).isAir() && level.getBlockState(room).is(Blocks.COBBLESTONE), "it is put back before the map is refreshed");
            raid("region.Regions", "refresh", new Class<?>[] {ServerLevel.class, RegionPos.class}, level, RegionPos.of(BuildingQuery.get().at(level, wall).orElseThrow().home()));
        }).thenWaitUntil(() -> h.assertTrue(level.getBlockState(wall).is(Blocks.BRICKS), "the hole in the wall is not closed")).thenExecute(() -> {
            h.assertTrue(level.getBlockState(room).isAir(), "what was built in it is there still");
            h.assertTrue(level.getBlockState(beside).isAir(), "the lot next to it was put back");
            chunk.removeData(Houses.HOUSE);
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            ChunkPos.rangeClosed(lot, 2).forEach(c -> level.setChunkForced(c.x, c.z, false));
        }).thenSucceed();
    }

    /** apoc-raid runs here but is none of what this mod is built with. */
    private static void raid(String type, String method, Class<?>[] of, Object... with) {
        try {
            Class.forName("dev.apoc.raid." + type).getMethod(method, of).invoke(null, with);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- What is in them.

    /**
     * Shops, homes, offices and works all have something to search: nearly every house, a handful of things on average and
     * never a hoard; and each of them is of a kind that has loot. No block is missing: the chunk would be bare.
     */
    @GameTest(template = EMPTY, timeoutTicks = 12000)
    public static void everyKindOfHouseHasThingsToSearch(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        List<Predicate<BlockState>> search = searched(level);
        Map<String, List<Integer>> finds = new TreeMap<>();
        List<String> bare = new ArrayList<>();
        int all = 0, lots = 0;
        for (Map.Entry<TownQuery.Building, Integer> e : houses(level).entrySet()) {
            TownQuery.Building b = e.getKey();
            int found = 0;
            for (BlockPos at : BlockPos.betweenClosed(b.corner().getMinBlockX(), e.getValue() - 1, b.corner().getMinBlockZ(), b.corner().getMinBlockX() + 16 * b.width() - 1, e.getValue() + 60, b.corner().getMinBlockZ() + 16 * b.depth() - 1)) {
                BlockState state = level.getBlockState(at);
                if (state.isAir()) continue;
                if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("apoc_raid:loot_container")) {
                    ResourceLocation type = ResourceLocation.parse(level.getBlockEntity(at).saveWithoutMetadata(level.registryAccess()).getString("type"));
                    h.assertTrue(level.getServer().getResourceManager().getResource(type.withPath(p -> "apoc_raid/container_type/" + p + ".json")).isPresent(), "a container of the unknown kind " + type + " at " + at);
                    found++;
                } else if (search.stream().anyMatch(s -> s.test(state))) found++;
            }
            finds.computeIfAbsent(b.id().getPath().replaceFirst("_.*", ""), k -> new ArrayList<>()).add(found);
            all += found;
            lots += b.width() * b.depth();
            if (found == 0) bare.add(b.id().getPath());
            h.assertTrue(found <= 13 * b.width() * b.depth(), found + " things to search in " + b);
        }
        LOG.info("Things to search in {} houses on {} lots: {}, {} a lot; by kind {}; none in {}", finds.values().stream().mapToInt(List::size).sum(), lots, all, String.format("%.1f", (double) all / lots), finds, bare);
        for (String kind : List.of("shops", "homes", "offices", "outskirts")) h.assertTrue(finds.getOrDefault(kind, List.of()).size() >= 3, "too few of " + kind + ": " + finds);
        h.assertTrue(bare.size() * 20 < finds.values().stream().mapToInt(List::size).sum(), "nothing in " + bare);
        h.assertTrue(all >= 4 * lots && all <= 8 * lots, all + " things to search on " + lots + " lots");
        h.succeed();
    }

    /** The houses of the test towns, whole and made, with the height of their ground floors: as many towns as it takes for some of every kind. */
    private static Map<TownQuery.Building, Integer> houses(ServerLevel level) {
        Map<TownQuery.Building, Integer> houses = new HashMap<>();
        IDimensionInfo of = Towns.of(level);
        List<ChunkPos> chunks = new ArrayList<>();
        BuiltTownGameTests.look(level, TestTown.nearest(level)).forEach(chunks::add);
        BuiltTownGameTests.look(level, TestTown.large(level, 2)).forEach(chunks::add);
        Set<ChunkPos> made = new HashSet<>(chunks);
        for (ChunkPos c : chunks) {
            TownQuery.Building b = TownQuery.get().building(level, c).orElse(null);
            if (b == null || !b.corner().equals(c) || !made.contains(new ChunkPos(c.x + b.width() - 1, c.z + b.depth() - 1))) continue;
            houses.put(b, BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).getCityGroundLevel() + 1);
        }
        return houses;
    }

    /** The blocks apoc-raid lets one search, by the data of all mods. */
    private static List<Predicate<BlockState>> searched(ServerLevel level) {
        List<Predicate<BlockState>> found = new ArrayList<>();
        ResourceManager data = level.getServer().getResourceManager();
        for (Resource file : FileToIdConverter.json("apoc_raid/searchable_block").listMatchingResources(data).values()) {
            try (Reader reader = file.openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                for (JsonElement block : json.getAsJsonArray("blocks")) {
                    if (block.getAsString().startsWith("#")) continue;
                    BlockStateParser.BlockResult of = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), block.getAsString(), false);
                    found.add(state -> state.is(of.blockState().getBlock()) && of.properties().entrySet().stream().allMatch(p -> state.getValue(p.getKey()).equals(p.getValue())));
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            } catch (CommandSyntaxException e) {
                // One that apoc-raid's own tests have, to see it left out.
            }
        }
        return found;
    }

    // ---- Whether one gets in and up.

    /** From the street one gets into every house and onto every storey of it, in a player's jumps and by its stairs. */
    @GameTest(template = EMPTY, timeoutTicks = 12000)
    public static void oneGetsToEveryStorey(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        int storeys = 0, upper = 0;
        List<String> shut = new ArrayList<>();
        for (Map.Entry<TownQuery.Building, Integer> e : houses(level).entrySet()) {
            Walk walk = new Walk(level, e.getKey(), e.getValue());
            for (int storey = 0; storey < 9; storey++) {
                Collection<Spot> rooms = walk.rooms(storey);
                if (rooms.size() < 12) continue;
                storeys++;
                if (storey > 0) upper++;
                long reached = rooms.stream().filter(walk.reached::contains).count();
                if (reached * 3 < rooms.size()) shut.add(e.getKey().id().getPath() + " at chunk " + e.getKey().corner() + ", storey " + storey + ": " + reached + " of " + rooms.size());
            }
        }
        LOG.info("One gets to {} of {} storeys, {} of them not on the ground; not to {}", storeys - shut.size(), storeys, upper, shut);
        h.assertTrue(upper > 20, "only " + upper + " storeys over the ground");
        h.assertTrue(shut.size() * 33 < storeys, "no way to " + shut);
        h.succeed();
    }

    /** Where one's feet may be: a column, and the height in sixteenths. */
    private record Spot(int x, int z, int feet) {}

    /** All of a lot one gets to from the pavement and yards round it. */
    private static final class Walk {
        private static final double HALF = 0.3, HIGH = 1.8, JUMP = 1.25;
        private static final int FALL = 7 * 16;

        private final ServerLevel level;
        private final int ground;
        private final AABB lot;
        private final Map<Long, List<Spot>> spots = new HashMap<>();
        final Set<Spot> reached = new HashSet<>();

        Walk(ServerLevel level, TownQuery.Building of, int ground) {
            this.level = level;
            this.ground = ground;
            int x0 = of.corner().getMinBlockX(), z0 = of.corner().getMinBlockZ(), x1 = x0 + 16 * of.width() - 1, z1 = z0 + 16 * of.depth() - 1;
            this.lot = new AABB(x0, ground, z0, x1, ground, z1);
            Deque<Spot> next = new ArrayDeque<>();
            for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
                List<Spot> here = column(x, z);
                spots.put(key(x, z), here);
                if (!inside(x, z)) here.stream().filter(s -> Math.abs(s.feet - 16 * ground) <= 16).forEach(next::add);
            }
            reached.addAll(next);
            while (!next.isEmpty()) {
                Spot from = next.poll();
                for (Direction way : Direction.Plane.HORIZONTAL) for (Spot to : spots.getOrDefault(key(from.x + way.getStepX(), from.z + way.getStepZ()), List.of())) {
                    if (to.feet - from.feet > 16 * JUMP && !climbs(from, to) || from.feet - to.feet > FALL || reached.contains(to) || !open(from, to)) continue;
                    reached.add(to);
                    next.add(to);
                }
                for (Spot to : spots.get(key(from.x, from.z))) if (!reached.contains(to) && climbs(from, to)) {
                    reached.add(to);
                    next.add(to);
                }
            }
        }

        private static long key(int x, int z) {
            return ChunkPos.asLong(x, z);
        }

        private boolean inside(int x, int z) {
            return x >= lot.minX && x <= lot.maxX && z >= lot.minZ && z <= lot.maxZ;
        }

        /** Every height in a column at which one can stand, or hold on to a ladder. */
        private List<Spot> column(int x, int z) {
            List<Spot> found = new ArrayList<>();
            for (int y = ground - 2; y < ground + 58; y++) {
                BlockPos at = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(at);
                if (state.is(BlockTags.CLIMBABLE)) {
                    found.add(new Spot(x, z, 16 * y));
                    continue;
                }
                if (state.isAir() || door(state)) continue;
                VoxelShape shape = state.getCollisionShape(level, at);
                double top = shape.toAabbs().stream().filter(b -> b.maxX > 0.5 - HALF && b.minX < 0.5 + HALF && b.maxZ > 0.5 - HALF && b.minZ < 0.5 + HALF).mapToDouble(b -> b.maxY).max().orElse(-1);
                if (top <= 0) continue;
                Spot spot = new Spot(x, z, (int) Math.round(16 * (y + top)));
                if (free(x + 0.5, z + 0.5, y + top)) found.add(spot);
            }
            return found;
        }

        private static boolean door(BlockState state) {
            return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock;
        }

        /** Whether one fits there: doors open. */
        private boolean free(double x, double z, double feet) {
            AABB box = new AABB(x - HALF, feet + 0.01, z - HALF, x + HALF, feet + HIGH, z + HALF);
            for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.5, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
                BlockState state = level.getBlockState(at);
                if (state.isAir() || door(state) || state.is(BlockTags.CLIMBABLE)) continue;
                for (AABB part : state.getCollisionShape(level, at).toAabbs()) if (part.move(at).intersects(box)) return false;
            }
            return true;
        }

        /** Whether nothing is between two columns, at the height of the higher. */
        private boolean open(Spot from, Spot to) {
            return free((from.x + to.x + 1) / 2.0, (from.z + to.z + 1) / 2.0, Math.max(from.feet, to.feet) / 16.0);
        }

        /** Whether a ladder leads from one to the other: it is in both, or in the lower with its top at the higher. */
        private boolean climbs(Spot from, Spot to) {
            if (Math.abs(from.feet - to.feet) > 16) return to.feet > from.feet && to.feet - from.feet <= 2 * 16 && ladder(from);
            return ladder(from) || ladder(to);
        }

        private boolean ladder(Spot at) {
            return level.getBlockState(new BlockPos(at.x, at.feet >> 4, at.z)).is(BlockTags.CLIMBABLE);
        }

        /** The floor of a storey, where there is something overhead. */
        Collection<Spot> rooms(int storey) {
            List<Spot> found = new ArrayList<>();
            for (List<Spot> column : spots.values()) for (Spot s : column) {
                if (s.feet == 16 * (ground + 6 * storey) && inside(s.x, s.z) && level.getHeight(Heightmap.Types.MOTION_BLOCKING, s.x, s.z) > ground + 6 * storey + 2) found.add(s);
            }
            return found;
        }
    }
}
