package dev.apoc.city.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.dressing.Dressing;
import dev.apoc.city.dressing.Growth;
import dev.apoc.city.dressing.Loudspeakers;
import dev.apoc.city.dressing.TownBanks;
import dev.apoc.city.lost.Lot;
import dev.apoc.city.lost.TownProfile;
import dev.apoc.city.lost.Towns;
import dev.apoc.city.town.TownSigns;
import dev.apoc.city.town.TownSky;
import dev.apoc.lib.service.TownQuery;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import mcjty.lostcities.data.LostData;
import mcjty.lostcities.setup.Config;
import mcjty.lostcities.setup.Registration;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.LostCityFeature;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.cityassets.BuildingPart;
import mcjty.lostcities.worldgen.lost.cityassets.CompiledPalette;
import mcjty.lostcities.worldgen.lost.cityassets.Palette;
import mcjty.lostcities.worldgen.street.PlannedRoadType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** A town as it is built ({@link TestTown}): what the service says of it, which way its houses face, what grows on it. */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class BuiltTownGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** Half the side, in chunks, of what is generated of the town. */
    private static final int LOOK = 5;
    /** Where a town lies under snow; and half the side of what is made of such a one. */
    private static final TagKey<Biome> SNOW_LAND = TagKey.create(Registries.BIOME, ApocCity.id("snowed"));
    private static final int SNOWED = 2;
    /** How many chunks beside a town are looked at for what the engine dug and filled there. */
    private static final int BANKS = 40;
    /** How near to a town, in blocks, all of the ground is the town's own. */
    private static final int NEXT = 5;
    /** How far from the edge of a chunk what grows may have to do with the next, in blocks. */
    private static final int FAR = 3;
    /** The middle of a road, in blocks each way, and how much may stand in the five lowest layers there: no more than a van and a heap. */
    private static final int WAY = 6, STREET = 70;
    /** The heights at which two towns are held against each other. */
    private static final int LOW = 60, HIGH = 130;
    private static final TagKey<Block> NO_WALL = TagKey.create(Registries.BLOCK, ApocCity.id("no_wall"));
    /** What the towns are dressed with; some of it is drawn into the houses and streets as well. */
    private static final Block IVY = plant("ivy"), RUBBLE = plant("concrete_rubble");
    private static final Set<Block> LITTER = Set.of(plant("weeds"), plant("leaf_litter"), plant("moss_carpet_patch"), plant("shrub"), plant("silver_grass"));
    private static final Set<Block> GROWN = Stream.concat(LITTER.stream(), Stream.of(IVY, RUBBLE, plant("ivy_hanging"))).collect(Collectors.toUnmodifiableSet());

    /** Where the service says a building stands there is one, where it says town land and a road is there is a road, and out of town is neither. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownIsWhereTheServiceSays(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery towns = TownQuery.get();
        TownQuery.Town town = TestTown.nearest(level);
        IDimensionInfo of = Towns.of(level);
        int buildings = 0, roads = 0, wild = 0;
        for (ChunkPos c : look(level, town)) {
            Optional<TownQuery.Building> building = towns.building(level, c);
            boolean land = towns.isTown(level, c);
            h.assertValueEqual(towns.isTown(level.getChunkSource().getGenerator(), c), land, "what world generation is told of chunk " + c);
            BuildingInfo built = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            int over = built.getCityGroundLevel() + 1;
            if (building.isPresent()) {
                buildings++;
                h.assertTrue(land, "a building out of town at chunk " + c);
                int solid = solid(level, c, over, 20);
                h.assertTrue(solid > 16 * 8, "the " + building.get().id() + " at chunk " + c + " has " + solid + " blocks over the ground");
                h.assertTrue(c.x >= building.get().corner().x && c.x < building.get().corner().x + building.get().width() && c.z >= building.get().corner().z
                        && c.z < building.get().corner().z + building.get().depth(), "chunk " + c + " is not of the lot of " + building.get());
                for (int dx = 0; dx < building.get().width(); dx++) for (int dz = 0; dz < building.get().depth(); dz++)
                    h.assertValueEqual(towns.building(level, new ChunkPos(building.get().corner().x + dx, building.get().corner().z + dz)), building, "the building on another chunk of its lot");
            } else if (road(of, c.x, c.z)) {
                if (built.getMaxHighwayLevel() >= 0) continue; // it passes over the road, or is the road
                roads++;
                boolean steps = Direction.Plane.HORIZONTAL.stream().anyMatch(side -> BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x + side.getStepX(), c.z + side.getStepZ()), of).getCityGroundLevel() >= over);
                int solid = 0;
                for (BlockPos at : BlockPos.betweenClosed(c.getBlockAt(8 - WAY / 2, over, 8 - WAY / 2), c.getBlockAt(7 + WAY / 2, over + 4, 7 + WAY / 2))) if (level.getBlockState(at).isSolid()) solid++;
                h.assertTrue(steps || solid <= STREET, "a road at chunk " + c + " with " + solid + " blocks in its middle");
                h.assertTrue(level.getBlockState(new BlockPos(c.getMiddleBlockX(), built.getCityGroundLevel(), c.getMiddleBlockZ())).isSolid(), "no road at chunk " + c);
            } else if (!land) {
                wild++;
                h.assertTrue(towns.town(level, c).isEmpty(), "a town out of town at chunk " + c);
            }
            if (land) h.assertTrue(towns.town(level, c).isPresent(), "town land of no town at chunk " + c);
        }
        LOG.info("Of {} chunks: {} with a building, {} of road, {} out of town", (2 * LOOK + 1) * (2 * LOOK + 1), buildings, roads, wild);
        h.assertTrue(buildings > 20 && roads > 20, buildings + " chunks of buildings and " + roads + " of roads");
        h.succeed();
    }

    /** The blocks one would run into in {@code high} layers. */
    private static int solid(BlockGetter level, ChunkPos c, int from, int high) {
        int solid = 0;
        for (BlockPos at : BlockPos.betweenClosed(c.getMinBlockX(), from, c.getMinBlockZ(), c.getMaxBlockX(), from + high - 1, c.getMaxBlockZ())) if (level.getBlockState(at).isSolid()) solid++;
        return solid;
    }

    /** The middle of the town is listed once, and its land bears its name. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownIsOneTown(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery towns = TownQuery.get();
        TownQuery.Town town = TestTown.nearest(level);
        h.assertValueEqual(towns.towns(level, town.centre(), 0).stream().map(TownQuery.Town::id).toList(), List.of(town.id()), "the towns with their centre at its centre");
        int its = 0;
        Set<String> names = new HashSet<>();
        for (int dx = -town.radius() / 16; dx <= town.radius() / 16; dx++) {
            for (int dz = -town.radius() / 16; dz <= town.radius() / 16; dz++) {
                Optional<TownQuery.Town> here = towns.town(level, new ChunkPos(town.centre().x + dx, town.centre().z + dz));
                if (here.isEmpty() || !here.get().id().equals(town.id())) continue;
                its++;
                names.add(here.get().name().getString());
                h.assertTrue(Math.hypot(dx, dz) * 16 < town.radius(), "its land reaches further than it does");
            }
        }
        h.assertTrue(its > 30, "it has " + its + " chunks");
        h.assertValueEqual(names, Set.of(town.name().getString()), "what its land is called");
        h.succeed();
    }

    private static Block plant(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", name)).orElseThrow();
    }

    /** Ivy is on walls that hold it, but for a little where a wall has come down since, and what lies about is never in the air. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownIsOvergrown(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery.Town town = TestTown.nearest(level);
        int ivy = 0, loose = 0, litter = 0, rubble = 0;
        List<String> floating = new ArrayList<>();
        for (ChunkPos c : look(level, town)) {
            if (!TownQuery.get().isTown(level, c)) continue; // the banks round a town, and what is wild
            for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) {
                for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
                    int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    for (int y = 60; y <= top; y++) {
                        BlockPos at = new BlockPos(x, y, z);
                        BlockState state = level.getBlockState(at);
                        if (state.is(IVY)) {
                            ivy++;
                            boolean held = false;
                            for (Direction side : Direction.Plane.HORIZONTAL) held |= state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)) && level.getBlockState(at.relative(side)).isFaceSturdy(level, at.relative(side), side.getOpposite());
                            if (!held) loose++;
                        } else if (state.is(RUBBLE)) {
                            rubble++;
                        } else if (LITTER.contains(state.getBlock())) {
                            litter++;
                            if (level.getBlockState(at.below()).isAir()) floating.add(state + " at " + at.toShortString() + (TownQuery.get().building(level, c).isPresent() ? " on a lot" : " on a road"));
                        }
                    }
                }
            }
        }
        LOG.info("Growth: {} of ivy, {} of it on no wall, {} of litter, {} of rubble; in the air {}", ivy, loose, litter, rubble, floating);
        h.assertTrue(floating.isEmpty(), "in the air: " + floating);
        h.assertTrue(ivy > 200 && loose * 50 < ivy, ivy + " of ivy, " + loose + " of it on no wall");
        h.assertTrue(litter > 200, litter + " pieces of litter");
        h.assertTrue(rubble > 5, rubble + " heaps of rubble");
        h.succeed();
    }

    /**
     * In the snow nothing green is left of a town: its roofs and streets are white, deeper beside a wall than in the middle of a street, and ice hangs from its eaves, not in its rooms. One gets
     * in at every door and every low passage over the snow before it, and on a good part of the streets it is so thin that something can come up there.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownInTheSnowLiesUnderIt(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        List<ChunkPos> town = TownQuery.get().towns(level, ChunkPos.ZERO, 400).stream().map(t -> t.centre())
                .map(c -> ChunkPos.rangeClosed(c, SNOWED).filter(o -> TownQuery.get().isTown(level, o)).toList()).filter(its -> its.size() * 2 > (2 * SNOWED + 1) * (2 * SNOWED + 1) && its.stream().allMatch(c -> snowy(level, c))).findFirst().orElse(null);
        if (town == null) throw new GameTestAssertException("no town lies in the snow");
        Set<Block> summer = Stream.concat(LITTER.stream(), Stream.of(IVY, plant("ivy_hanging"), plant("town_leaves"), plant("town_leaves_withered"), plant("town_leaves_pine"), plant("garden_hedge"), plant("town_turf"), plant("roof_tile_grey"), plant("roof_tile_grey_stairs"), plant("roof_tin_red"),
                plant("roof_tin_red_stairs"))).collect(Collectors.toUnmodifiableSet());
        Block drift = plant("snow_drift"), ice = plant("icicles");
        List<String> green = new ArrayList<>(), shut = new ArrayList<>(), indoors = new ArrayList<>();
        int open = 0, white = 0, icicles = 0, streets = 0, thin = 0;
        double[] deep = new double[2];
        int[] of = new int[2];
        for (ChunkPos c : town) ChunkPos.rangeClosed(c, 1).forEach(n -> level.getChunk(n.x, n.z));
        for (ChunkPos c : town) for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            for (int y = LOW; y <= top; y++) {
                BlockState state = level.getBlockState(new BlockPos(x, y, z));
                if (summer.contains(state.getBlock())) green.add(state.getBlock() + " at " + x + ", " + y + ", " + z);
                if (!state.is(ice)) continue;
                icicles++;
                BlockPos hangs = new BlockPos(x, y, z);
                if (Direction.Plane.HORIZONTAL.stream().noneMatch(side -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, hangs.getX() + side.getStepX(), hangs.getZ() + side.getStepZ()) <= hangs.getY())) indoors.add(hangs.toShortString());
            }
            BlockPos at = new BlockPos(x, top - 1, z);
            BlockState lies = level.getBlockState(at);
            boolean snow = lies.is(drift);
            // One layer of the game's own is snow that we did not lay.
            if (!snow && !lies.is(Blocks.SNOW) && !lies.isFaceSturdy(level, at, Direction.UP)) continue;
            open++;
            if (!snow) continue;
            white++;
            int layers = lies.getValue(BlockStateProperties.LAYERS);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos in = at.relative(side);
                boolean low = !level.getBlockState(in).blocksMotion() && !level.getBlockState(in.above()).blocksMotion() && level.getBlockState(in.above(2)).blocksMotion();
                if (layers > 2 && (low || level.getBlockState(in).is(BlockTags.DOORS))) shut.add(layers + " layers at " + at.toShortString());
            }
            Lot lot = Lot.of(level, Towns.of(level), c);
            if (lot.building() || top > lot.ground() + 3) continue;
            streets++;
            if (layers == 1) thin++;
            int wall = Direction.Plane.HORIZONTAL.stream().anyMatch(side -> level.getBlockState(at.relative(side)).isFaceSturdy(level, at.relative(side), side.getOpposite())) ? 1 : 0;
            // In the middle of a street nothing stands within two blocks.
            if (wall == 0 && BlockPos.betweenClosedStream(at.offset(-2, 0, -2), at.offset(2, 0, 2)).anyMatch(p -> !level.getBlockState(p).is(drift))) continue;
            of[wall]++;
            deep[wall] += layers;
        }
        LOG.info("In the snow: {} chunks round {}, {} of {} columns under it, {} layers beside a wall and {} elsewhere on its streets, {} icicles, {} of them indoors {}; {} of {} columns of the streets under one layer; {} doorsteps too deep {}; of the summer {}: {}", town.size(), town.getFirst(), white, open, deep[1] / of[1], deep[0] / of[0], icicles, indoors.size(), indoors.stream().limit(5).toList(), thin, streets, shut.size(), shut.stream().limit(5).toList(), green.size(), green.stream().limit(12).toList());
        h.assertTrue(green.isEmpty(), green.size() + " blocks of the summer: " + green.stream().limit(12).toList());
        h.assertTrue(white * 10 > open * 8, "snow on " + white + " of " + open + " columns");
        h.assertTrue(deep[1] / of[1] > deep[0] / of[0] + 1, "as deep beside a wall as elsewhere");
        h.assertTrue(icicles > 60, icicles + " icicles");
        h.assertTrue(indoors.isEmpty(), indoors.size() + " icicles indoors: " + indoors.stream().limit(12).toList());
        h.assertTrue(shut.isEmpty(), "one does not get in over " + shut.size() + " doorsteps: " + shut.stream().limit(12).toList());
        h.assertTrue(thin * 10 > streets * 3, "the snow is thin on " + thin + " of " + streets + " columns of the streets");
        h.succeed();
    }

    /** The snow of a town lies on its roofs and streets, and on snow; through a grating it falls. */
    @GameTest(template = EMPTY)
    public static void theSnowFallsThroughGratings(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Dressing dressing = (Dressing) level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, ApocCity.id("town_dressing"))).config();
        Block drift = plant("snow_drift");
        BlockPos at = new BlockPos(1, 2, 1);
        for (Block under : List.of(plant("snowed_road"), plant("roof_snow"), plant("asphalt_road"), plant("metal_catwalk"))) {
            boolean grating = under == plant("metal_catwalk");
            h.setBlock(at.above(), Blocks.AIR);
            h.setBlock(at, under);
            boolean laid = dressing.snow().orElseThrow().lay(level, h.absolutePos(at.above()), 3);
            h.assertTrue(laid != grating && h.getBlockState(at.above()).is(drift) != grating, "over " + under + " there is " + h.getBlockState(at.above()));
        }
        h.succeed();
    }

    private static boolean snowy(ServerLevel level, ChunkPos chunk) {
        return Stream.of(chunk.getBlockAt(0, 0, 0), chunk.getBlockAt(15, 0, 15)).allMatch(p -> level.getUncachedNoiseBiome(p.getX() >> 2, level.getSeaLevel() + 16 >> 2, p.getZ() >> 2).is(SNOW_LAND));
    }

    /** What ivy a building is drawn with is there, wherever the wall it is on still stands. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theIvyDrawnOnAHouseIsThere(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        int there = 0;
        List<String> lost = new ArrayList<>();
        for (ChunkPos c : look(level, TestTown.nearest(level))) {
            if (TownQuery.get().building(level, c).isEmpty()) continue;
            BuildingInfo house = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of);
            for (int storey = 0; storey < house.getNumFloors(); storey++) {
                BuildingPart part = house.getFloor(storey);
                if (part == null) continue;
                Palette own = part.getLocalPalette(level);
                CompiledPalette palette = own == null ? house.getCompiledPalette() : new CompiledPalette(house.getCompiledPalette(), own);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < part.getSliceCount(); y++) {
                    BlockState drawn = palette.get(part.getPaletteChar(x, y, z));
                    if (drawn == null || !drawn.is(IVY)) continue;
                    BlockPos at = c.getBlockAt(x, house.getCityGroundLevel() + 6 * storey + y, z);
                    if (level.getBlockState(at).is(IVY)) there++;
                    else if (level.getBlockState(at).isAir() && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> drawn.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)) && level.getBlockState(at.relative(side)).isFaceSturdy(level, at.relative(side), side.getOpposite())))
                        lost.add(at.toShortString());
                }
            }
        }
        LOG.info("Ivy drawn on the houses: {} there, {} gone from walls that stand: {}", there, lost.size(), lost.stream().limit(5).toList());
        h.assertTrue(there > 100 && lost.size() * 50 < there, there + " of ivy, " + lost.size() + " gone: " + lost.stream().limit(5).toList());
        h.succeed();
    }

    /** What is of several blocks not one over the other has each where it belongs for the way it faces: across to the right of who looks out of it, up, and back. */
    @GameTest(template = EMPTY)
    public static void whatLiesByTheShoreIsWhole(GameTestHelper h) {
        TownBanks.Banks banks = (TownBanks.Banks) h.getLevel().registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, ApocCity.id("town_banks"))).config();
        Set<Direction> ways = new HashSet<>();
        for (Growth thing : banks.shore().on()) {
            Direction front = Direction.byName(thing.with().get("facing"));
            ways.add(front);
            h.assertTrue(thing.at().size() == 8 && thing.cells().size() == 8, "not eight blocks: " + thing);
            for (int i = 0; i < 8; i++) {
                int part = Integer.parseInt(thing.cells().get(i).get("part"));
                BlockPos place = BlockPos.ZERO.relative(front.getClockWise(), part & 1).above(part >> 1 & 1).relative(front.getOpposite(), part >> 2);
                h.assertTrue(thing.at().get(i).subtract(thing.at().getFirst()).equals(place), front + ": part " + part + " is at " + thing.at().get(i));
            }
        }
        h.assertTrue(ways.size() == 4, "it faces " + ways);
        h.succeed();
    }

    /** The wires over a street go on over the next, whatever way the two join, or end on a pole. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theWiresGoOnFromStreetToStreet(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        Set<Block> poles = Set.of(plant("utility_pole"), plant("utility_pole_arms"), plant("utility_pole_transformer"));
        Block wires = plant("overhead_wires");
        int on = 0;
        List<String> loose = new ArrayList<>();
        for (ChunkPos c : look(level, TestTown.nearest(level))) for (Direction side : List.of(Direction.EAST, Direction.SOUTH)) {
            ChunkPos n = new ChunkPos(c.x + side.getStepX(), c.z + side.getStepZ());
            BuildingInfo here = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of), next = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), n.x, n.z), of);
            if (here.cityLevel != next.cityLevel || !BuildingInfo.hasRoadConnection(here, next) || here.getHighwayXLevel() >= 0 || here.getHighwayZLevel() >= 0 || next.getHighwayXLevel() >= 0 || next.getHighwayZLevel() >= 0) continue;
            for (int i = 0; i < 16; i++) for (int y = 8; y <= 10; y += 2) {
                BlockPos at = side == Direction.EAST ? c.getBlockAt(15, here.getCityGroundLevel() + y, i) : c.getBlockAt(i, here.getCityGroundLevel() + y, 15);
                BlockState one = level.getBlockState(at), other = level.getBlockState(at.relative(side));
                if (!one.is(wires) && !other.is(wires)) continue;
                if ((one.is(wires) || poles.contains(one.getBlock())) && (other.is(wires) || poles.contains(other.getBlock()))) on++;
                else if (one.is(wires) && along(one, side) || other.is(wires) && along(other, side)) loose.add(at.toShortString() + ": " + one + " and " + other);
            }
        }
        LOG.info("Wires go on over {} edges, and end at {}", on, loose);
        h.assertTrue(on > 60, "wires go on over " + on + " edges");
        h.assertTrue(loose.isEmpty(), "wires end in the air at " + loose);
        h.succeed();
    }

    private static boolean along(BlockState wires, Direction side) {
        return wires.getValue(HorizontalDirectionalBlock.FACING).getAxis() == side.getAxis();
    }

    /**
     * Where The Lost Cities has dug and filled round a town the ground is covered: no bare earth to stand on, next to the
     * town no drop of it that is not walled and none of the land's bright grass, and the heights the game keeps are those of
     * the ground there is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theBanksRoundATownAreHeld(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        int ground = 0, bare = 0, drops = 0, wrong = 0, walls = 0, green = 0, turf = 0, bright = 0;
        List<String> loose = new ArrayList<>();
        Block wall = plant("weathered_concrete");
        List<ChunkPos> edge = TestTown.land(level, TestTown.nearest(level)).stream().flatMap(c -> ChunkPos.rangeClosed(c, 1))
                .filter(c -> !TownQuery.get().isTown(level, c)).distinct().limit(BANKS).toList();
        for (ChunkPos c : edge) {
            // What is on the edge is walled when its neighbour is made.
            ChunkPos.rangeClosed(c, 1).forEach(n -> level.getChunk(n.x, n.z));
            for (int x = c.getMinBlockX() + 1; x < c.getMaxBlockX(); x++) for (int z = c.getMinBlockZ() + 1; z < c.getMaxBlockZ(); z++) {
                BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
                ground++;
                if (!level.getBlockState(top).blocksMotion()) wrong++;
                if (level.getBlockState(top).is(Blocks.DIRT) && level.getBlockState(top.above()).isAir()) bare++;
                if (level.getBlockState(top).is(plant("town_turf"))) turf++;
                if (level.getBlockState(top).is(Blocks.GRASS_BLOCK) && level.getFluidState(top.above()).isEmpty() && ChunkPos.rangeClosed(new ChunkPos(top.offset(-NEXT, 0, -NEXT)), new ChunkPos(top.offset(NEXT, 0, NEXT))).anyMatch(n -> TownQuery.get().isTown(level, n))) bright++;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    int low = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x + side.getStepX(), z + side.getStepZ()) - 1;
                    if (top.getY() - low < 3 || !level.getBlockState(top).is(BlockTags.DIRT)) continue;
                    drops++;
                    for (int y = top.getY() - 1; y > low; y--) {
                        BlockState at = level.getBlockState(top.atY(y));
                        if (at.is(wall)) walls++;
                        else if (at.is(BlockTags.DIRT) || at.is(BlockTags.BASE_STONE_OVERWORLD)) loose.add(top.atY(y).toShortString());
                        if (level.getBlockState(top.atY(y).relative(side)).is(IVY)) green++;
                    }
                }
            }
        }
        IDimensionInfo of = Towns.of(level);
        int held = 0;
        for (ChunkPos c : look(level, TestTown.nearest(level))) for (Direction side : Direction.Plane.HORIZONTAL) {
            ChunkPos n = new ChunkPos(c.x + side.getStepX(), c.z + side.getStepZ());
            if (!TownQuery.get().isTown(level, c) || !TownQuery.get().isTown(level, n)) continue;
            int high = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).getCityGroundLevel(), low = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), n.x, n.z), of).getCityGroundLevel();
            for (int i = 0; i < 16; i++) for (int y = low + 1; y <= high; y++) {
                BlockPos at = c.getBlockAt(side.getStepX() == 0 ? i : side.getStepX() > 0 ? 15 : 0, y, side.getStepZ() == 0 ? i : side.getStepZ() > 0 ? 15 : 0);
                BlockState state = level.getBlockState(at);
                if (state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD)) loose.add(at.toShortString() + " in town");
                else if (state.is(wall)) held++;
            }
        }
        LOG.info("Between the levels of the town: {} blocks of wall", held);
        h.assertTrue(held > 100, "between the levels of the town are " + held + " blocks of wall");
        LOG.info("Next to the town: {} columns of its turf, {} of grass", turf, bright);
        h.assertTrue(turf > 500 && bright * 100 < turf, turf + " columns of the town's turf, " + bright + " of grass next to it");
        LOG.info("Round the town: {} columns, {} of bare earth, {} of a wrong height; {} drops with {} blocks of wall, {} of ivy, and loose at {}", ground, bare, wrong, drops, walls, green, loose);
        h.assertTrue(ground > 2000 && walls > 0 && green > 0, ground + " columns by the town, " + walls + " blocks of wall, " + green + " of ivy");
        h.assertTrue(bare * 500 < ground && wrong == 0, bare + " columns of bare earth, " + wrong + " of a wrong height");
        h.assertTrue(loose.isEmpty(), "drops of loose earth at " + loose);
        h.succeed();
    }

    /**
     * Loudspeakers stand over the roofs of a town, about one to every nine chunks of it: each on its pole, which is on the ground
     * by a street, where two meet if they do, not before a door, and has nothing beside it, another pole least of all. Put up once more it changes
     * nothing but its own column.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownHasItsLoudspeakers(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        Dressing dressing = (Dressing) level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, ApocCity.id("town_dressing"))).config();
        Loudspeakers speakers = dressing.loudspeakers().orElseThrow();
        Block horns = plant("village_speaker"), pole = plant("utility_pole"), base = plant("utility_pole_base");
        int poles = 0, squares = 0, town = 0;
        List<String> without = new ArrayList<>(), where = new ArrayList<>();
        List<BlockPos> feet = new ArrayList<>();
        for (int n = 0; n < 3; n++) for (ChunkPos c : look(level, TestTown.large(level, n))) {
            List<BlockPos> found = new ArrayList<>();
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = LOW; y <= HIGH; y++) {
                BlockPos at = c.getBlockAt(x, y, z);
                if (level.getBlockState(at).is(horns) && !level.getBlockState(at.below()).is(horns)) found.add(at);
            }
            if (TownQuery.get().isTown(level, c)) town++;
            if (!c.equals(speakers.chunk(of, c))) {
                h.assertTrue(found.isEmpty(), "loudspeakers at " + found + ", where none are to be");
                continue;
            }
            squares++;
            if (found.isEmpty()) {
                without.add(c.toString());
                continue;
            }
            h.assertValueEqual(found.size(), 1, "the loudspeakers of chunk " + c);
            BlockPos head = found.getFirst(), foot = head.below(speakers.high() + 1);
            poles++;
            where.add(foot.toShortString());
            for (BlockPos other : feet) h.assertTrue(Math.hypot(other.getX() - foot.getX(), other.getZ() - foot.getZ()) >= 12, "one pole at " + other.toShortString() + ", the next at " + foot.toShortString());
            feet.add(foot);
            h.assertTrue(level.getBlockState(head.above()).is(horns), "half a loudspeaker at " + head.toShortString());
            for (int i = 1; i <= speakers.high(); i++) h.assertTrue(level.getBlockState(head.below(i)).is(pole), "no pole " + i + " under " + head.toShortString());
            h.assertTrue(level.getBlockState(foot).is(base) && level.getBlockState(foot.below()).isSolid(), "nothing under the pole at " + foot.toShortString());
            for (Direction way : Direction.Plane.HORIZONTAL) for (int d = 1; d <= 5; d++) for (int side = -1; side <= 1; side++) for (int y = 0; y < 3; y++) {
                BlockPos by = foot.relative(way, d).relative(way.getClockWise(), side).above(y);
                h.assertTrue(!(level.getBlockState(by).getBlock() instanceof DoorBlock), "a pole at " + foot.toShortString() + " before the door at " + by.toShortString());
            }
            // Taken away and put up again: it finds its place once more, and all else is as it was.
            List<BlockState> was = states(level, c);
            for (int i = 0; i <= speakers.high() + 2; i++) level.setBlock(foot.above(i), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            h.assertTrue(speakers.raise(level, of, c), "no room for the pole at " + foot.toShortString() + " the second time");
            h.assertTrue(states(level, c).equals(was), "the pole at " + foot.toShortString() + " changes more than its own column");
        }
        LOG.info("Loudspeakers: {} poles in {} squares of nine chunks with a street, in {} chunks of town; at {}; none in {}", poles, squares, town, where, without);
        h.assertTrue(poles >= 24 && poles * 10 >= squares * 7 && poles * 15 >= town, poles + " loudspeakers for " + squares + " places");
        h.succeed();
    }

    private static List<BlockState> states(BlockGetter level, ChunkPos c) {
        return BlockPos.betweenClosedStream(c.getBlockAt(0, LOW, 0), c.getBlockAt(15, HIGH, 15)).map(level::getBlockState).toList();
    }

    /**
     * What grows by the edge of a chunk is the same whichever of the two is made first, and is not built over. The Lost
     * Cities itself throws for a crack here and a pane there as it goes, and an ore or a tree of the next chunk is under
     * a house or in front of it, so only where the two came out alike; and a few may still have to do with what is further off.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theSameGrowsWhicheverChunkIsFirst(GameTestHelper h) {
        ServerLevel one = TestTown.level(h.getLevel().getServer()), other = TestTown.again(h.getLevel().getServer());
        // Another town than the rest look at, so that this order is the one it is made in.
        TownQuery.Town town = TestTown.large(one, 1);
        List<ChunkPos> chunks = ChunkPos.rangeClosed(town.centre(), LOOK).toList();
        chunks.forEach(c -> one.getChunk(c.x, c.z));
        chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
        chunks.forEach(c -> h.assertValueEqual(TownQuery.get().building(other, c), TownQuery.get().building(one, c), "the building at chunk " + c));
        Map<BlockPos, Boolean> alike = new HashMap<>();
        int columns = 0, same = 0;
        List<String> not = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(new ChunkPos(town.centre().x - LOOK + 1, town.centre().z - LOOK + 1).getBlockAt(0, 0, 0), new ChunkPos(town.centre().x + LOOK - 1, town.centre().z + LOOK - 1).getBlockAt(15, 0, 15))) {
            if ((at.getX() + FAR & 15) >= 2 * FAR && (at.getZ() + FAR & 15) >= 2 * FAR) continue;
            if (!BlockPos.betweenClosedStream(at.offset(-1, 0, -1), at.offset(1, 0, 1)).allMatch(p -> alike.computeIfAbsent(p.immutable(), c -> bare(one, c).equals(bare(other, c))))) continue;
            columns++;
            for (int y = LOW; y <= HIGH; y++) {
                BlockState here = one.getBlockState(at.atY(y)), there = other.getBlockState(at.atY(y));
                if (GROWN.contains(here.getBlock()) != GROWN.contains(there.getBlock())) not.add(at.atY(y).toShortString() + ": " + here.getBlock() + ", the other way round " + there.getBlock());
                else if (GROWN.contains(here.getBlock())) same++;
            }
        }
        LOG.info("Made both ways round: {} columns by the edge of a chunk came out alike; {} things are grown there, and {} only the one way: {}", columns, same, not.size(), not);
        h.assertTrue(columns > 1500 && same > 200 && not.size() * 100 < same, columns + " columns alike, " + same + " things grown there, " + not.size() + " only the one way: " + not);
        h.succeed();
    }

    /** What a column is made of, but for what we grew, and one sort of whole block for another in the walls. */
    private static List<Block> bare(BlockGetter level, BlockPos column) {
        return IntStream.rangeClosed(LOW, HIGH).mapToObj(column::atY).map(at -> {
            BlockState state = level.getBlockState(at);
            return GROWN.contains(state.getBlock()) ? Blocks.AIR : state.isCollisionShapeFullBlock(level, at) && !state.is(NO_WALL) ? Blocks.BRICKS : state.getBlock();
        }).toList();
    }

    /** A house with brothers that face other ways faces a road where one runs by; so does one of several chunks. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void housesFaceTheStreet(GameTestHelper h) {
        ServerLevel level = TestTown.styled(h.getLevel().getServer(), "fronts");
        IDimensionInfo of = Towns.of(level);
        int single = 0, several = 0, off = 0;
        Set<String> fronts = new HashSet<>();
        for (TownQuery.Town town : TownQuery.get().towns(level, ChunkPos.ZERO, 200).subList(0, 4)) {
            for (int dx = -10; dx <= 10; dx++) {
                for (int dz = -10; dz <= 10; dz++) {
                    ChunkPos c = new ChunkPos(town.centre().x + dx, town.centre().z + dz);
                    Optional<TownQuery.Building> found = TownQuery.get().building(level, c);
                    if (found.isEmpty()) continue;
                    TownQuery.Building b = found.get();
                    String side = b.id().getPath().substring(b.id().getPath().lastIndexOf('_') + 1);
                    boolean any = false;
                    for (Direction d : Direction.Plane.HORIZONTAL) any |= road(of, b, d);
                    if (!any) {
                        off++;
                        h.assertValueEqual(side, "south", "the front of a building on no road, as it was picked");
                        continue;
                    }
                    fronts.add(side);
                    h.assertTrue(road(of, b, Direction.byName(side)), b + " does not face the road");
                    if (b.width() == 1) single++;
                    else {
                        several++;
                        String part = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).getBuildingId().getPath();
                        h.assertTrue(part.startsWith("gametest/house_" + side), "a part of " + b + " is " + part);
                    }
                }
            }
        }
        LOG.info("Facing a road: {} houses, {} chunks of bigger ones; {} on no road", single, several, off);
        h.assertTrue(single > 20 && several > 0, single + " houses and " + several + " chunks of bigger ones");
        h.assertValueEqual(fronts, Set.of("north", "east", "south", "west"), "the fronts seen");
        h.succeed();
    }

    /**
     * A player leaves while a chunk of a town is being made: The Lost Cities is to throw away what it has of the levels, for
     * which it waits until no chunk is being made, and that one must not wait for it in turn.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aPlayerMayLeaveWhileATownIsMade(GameTestHelper h) throws Exception {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        ChunkPos lot = lot(level);
        LostCityFeature feature = Registration.LOSTCITY_FEATURE.get();
        BuildingInfo.cleanCache();
        CompletableFuture<Boolean> made = new CompletableFuture<>();
        Thread maker = new Thread(() -> feature.runWithDimensionInfo(level, of -> {
            LostCityFeature.globalDimensionInfoDirtyCounter++; // as the player is gone
            return made.complete(Lot.of(level, of, lot).building());
        }), "A chunk of a town being made");
        maker.setDaemon(true);
        maker.start();
        try {
            h.assertTrue(made.get(20, TimeUnit.SECONDS), "no building at chunk " + lot);
        } catch (TimeoutException e) {
            // It waits for good, with what the other tests need in its hands: they get a new one.
            Field lock = LostCityFeature.class.getDeclaredField("lifecycleLock");
            lock.setAccessible(true);
            lock.set(feature, new ReentrantReadWriteLock());
            BuildingInfo.cleanCache();
            h.fail("chunk " + lot + " is not made: it waits to be done itself");
        }
        h.succeed();
    }

    /** What a building's data asks of the world is asked where the lot is, wherever another thread is at work. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aLotIsLookedUpInItsOwnWorld(GameTestHelper h) {
        ServerLevel level = TestTown.styled(h.getLevel().getServer(), "fronts");
        ChunkPos lot = lot(level);
        IDimensionInfo of = Towns.of(level);
        BuildingInfo.cleanCache();
        // Its houses have a storey for the plains (house_south.json); a region can tell the biome of its own chunks only.
        of.setWorld(new WorldGenRegion(level, null, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), level.getChunk(lot.x + 100, lot.z, ChunkStatus.EMPTY)));
        h.assertTrue(Lot.of(level, of, lot).building(), "no building at chunk " + lot);
        h.succeed();
    }

    /** A chunk of a town with a building on it. */
    private static ChunkPos lot(ServerLevel level) {
        TownQuery.Town town = TownQuery.get().towns(level, ChunkPos.ZERO, 200).getFirst();
        return ChunkPos.rangeClosed(town.centre(), town.radius() / 16).filter(c -> TownQuery.get().building(level, c).isPresent()).findFirst().orElseThrow();
    }

    /** The Lost Cities builds nothing in a village or next to one: the service names no building there, long after it was made as well. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void noBuildingStandsInAVillage(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery towns = TownQuery.get();
        ChunkPos lot = null;
        for (ChunkPos c : look(level, TestTown.nearest(level))) if (towns.building(level, c).filter(b -> b.width() == 1).isPresent()) lot = c;
        ChunkAccess next = level.getChunk(lot.x + 1, lot.z + 1);
        Map<Structure, LongSet> there = new HashMap<>(next.getAllReferences());
        next.addReferenceForStructure(level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS), lot.toLong());
        boolean named = towns.building(level, lot).isPresent(), land = towns.isTown(level, lot);
        next.setAllReferences(there);
        h.assertTrue(!named, "a building next to the village at chunk " + next.getPos());
        h.assertTrue(land, "the village's chunks are not of the town any more");
        h.assertTrue(towns.building(level, lot).isPresent(), "no building without the village");
        h.succeed();
    }

    /** Of several chunks made in one region, as Distant Horizons makes them, each gets what is its own: the one the feature is placed in, not the region's middle. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aChunkIsBuiltWhereTheFeatureIsPlaced(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        // Of another town than the other tests look at: nothing of it is made yet.
        TownQuery.Town town = TestTown.large(level, 3);
        ChunkPos lot = ChunkPos.rangeClosed(town.centre(), town.radius() / 16).filter(c -> TownQuery.get().building(level, c).isPresent()).findFirst().orElseThrow();
        ChunkPos middle = new ChunkPos(lot.x + 2, lot.z - 2);
        WorldGenRegion region = new WorldGenRegion(level, null, ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES), level.getChunk(middle.x, middle.z, ChunkStatus.CARVERS)) {
            @Override
            public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean must) {
                return level.getChunk(x, z, ChunkStatus.CARVERS, must);
            }

            @Override
            public boolean hasChunk(int x, int z) {
                return true;
            }

            @Override
            public boolean ensureCanWrite(BlockPos pos) {
                return true;
            }
        };
        int over = BuildingInfo.getBuildingInfo(new ChunkCoord(level.dimension(), lot.x, lot.z), Towns.of(level)).getCityGroundLevel() + 1;
        BoundingBox box = new BoundingBox(lot.getMinBlockX(), over, lot.getMinBlockZ(), lot.getMaxBlockX(), over + 19, lot.getMaxBlockZ());
        List<BlockState> before = BlockPos.betweenClosedStream(box).map(region::getBlockState).toList();
        int inTheMiddle = solid(region, middle, 40, 120);
        Registration.LOSTCITY_FEATURE.get().place(NoneFeatureConfiguration.INSTANCE, region, level.getChunkSource().getGenerator(), RandomSource.create(1), lot.getWorldPosition());
        List<BlockState> after = BlockPos.betweenClosedStream(box).map(region::getBlockState).toList();
        long changed = IntStream.range(0, before.size()).filter(i -> before.get(i) != after.get(i)).count();
        h.assertTrue(changed > 512, "only " + changed + " blocks over the ground of the lot are others than before");
        h.assertValueEqual(solid(region, middle, 40, 120), inTheMiddle, "the blocks in the chunk in the region's middle");
        h.succeed();
    }

    /**
     * One gets into a town on foot, and about it: from the land next to it, up no more than a block at a time or a ladder
     * and down no more than three, to nearly all of the streets there are.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void oneGetsIntoATownOnFoot(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        IDimensionInfo of = Towns.of(level);
        List<ChunkPos> land = TestTown.land(level, TestTown.nearest(level));
        Set<ChunkPos> area = land.stream().flatMap(c -> ChunkPos.rangeClosed(c, 1)).collect(Collectors.toSet());
        // The banks at the edge are done as the next chunk is made.
        area.stream().flatMap(c -> ChunkPos.rangeClosed(c, 1)).distinct().forEach(c -> level.getChunk(c.x, c.z));
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        Set<BlockPos> been = new HashSet<>();
        for (ChunkPos c : area) {
            if (TownQuery.get().isTown(level, c)) continue;
            BlockPos at = new BlockPos(c.getMiddleBlockX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getMiddleBlockX(), c.getMiddleBlockZ()), c.getMiddleBlockZ());
            if (level.getFluidState(at.below()).isEmpty() && stands(level, at) && been.add(at)) next.add(at);
        }
        int starts = next.size();
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) for (int up = climbs(level, at) ? 1 : room(level, at.above(2)) ? 1 : 0; up >= -3; up--) {
                BlockPos to = at.relative(side).above(up);
                if (!room(level, to) || !room(level, to.above())) continue;
                if (!stands(level, to)) continue;
                if (area.contains(new ChunkPos(to)) && been.add(to)) next.add(to);
                break;
            }
            if (climbs(level, at) && room(level, at.above(2)) && been.add(at.above())) next.add(at.above());
        }
        int streets = 0;
        List<String> cut = new ArrayList<>();
        for (ChunkPos c : land) {
            if (!road(of, c.x, c.z)) continue;
            streets++;
            int ground = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), c.x, c.z), of).getCityGroundLevel();
            // One that climbs is a level higher at its other end.
            if (BlockPos.betweenClosedStream(c.getBlockAt(4, ground + 1, 4), c.getBlockAt(11, ground + 7, 11)).noneMatch(been::contains)) cut.add(c.toString());
        }
        LOG.info("From {} places round it one gets to all but {} of {} streets: {}", starts, cut.size(), streets, cut);
        h.assertTrue(streets > 60 && starts > 20, streets + " streets, and " + starts + " places round the town to walk from");
        h.assertTrue(cut.size() * 20 < streets, "of " + streets + " streets one does not get on foot to those at " + cut);
        h.succeed();
    }

    private static boolean room(BlockGetter level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        VoxelShape body = state.getCollisionShape(level, at);
        return body.isEmpty() || body.max(Direction.Axis.Y) <= 0.5 || state.getBlock() instanceof DoorBlock || climbs(level, at);
    }

    private static boolean stands(BlockGetter level, BlockPos at) {
        VoxelShape under = level.getBlockState(at.below()).getCollisionShape(level, at.below());
        return room(level, at) && (climbs(level, at) || !level.getFluidState(at).isEmpty() || !level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !under.isEmpty() && under.max(Direction.Axis.Y) > 0.5);
    }

    private static boolean climbs(BlockGetter level, BlockPos at) {
        return level.getBlockState(at).is(BlockTags.CLIMBABLE);
    }

    /** Coming to a town one comes under its sky, a little of it from some way off and all of it at its edge; far off there is none. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aTownHasItsOwnSky(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery.Town town = TestTown.nearest(level);
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Skywatcher]"));
        List<Float> told = new ArrayList<>();
        ChunkPos in = town.centre(), out = in;
        while (TownSky.strength(Towns.of(level), out) > 0) out = new ChunkPos(out.x - 1, out.z);
        try {
            TownSky.setTestScreen((to, strength, ticks) -> {
                if (to == player) told.add(strength);
            });
            for (int x = out.x - 2; x <= in.x; x++) {
                player.setPos(new ChunkPos(x, in.z).getMiddleBlockPosition(80).getCenter());
                TownSky.look(player);
                TownSky.look(player); // standing still one is told nothing more
            }
            h.assertTrue(told.size() > 2 && told.getFirst() < 0.5f && told.getLast() == 1, "on the way into town the sky is told of as " + told);
            for (int i = 1; i < told.size(); i++) h.assertFalse(told.get(i).equals(told.get(i - 1)), "told twice of the same sky: " + told);
            told.clear();
            player.setPos(new ChunkPos(out.x - 2, in.z).getMiddleBlockPosition(80).getCenter());
            TownSky.look(player);
            TownSky.look(player);
            h.assertValueEqual(told, List.of(0f), "what is told on leaving the town at once");
        } finally {
            TownSky.setTestScreen(null);
        }
        h.succeed();
    }

    /** One is told of a town as one walks into it, once, and again after having been far away. */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aTownsNameIsToldOnTheWayIn(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        TownQuery.Town town = TestTown.nearest(level);
        ChunkPos in = ChunkPos.rangeClosed(town.centre(), 6).filter(c -> TownQuery.get().town(level, c).filter(t -> t.id().equals(town.id())).isPresent()).findFirst().orElseThrow();
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Townsfolk]"));
        player.setPos(in.getMiddleBlockPosition(80).getCenter());
        h.assertValueEqual(TownSigns.look(player).map(Component::getString), Optional.of(town.name().getString()), "what one is told in town");
        h.assertTrue(TownSigns.look(player).isEmpty(), "told of again though one never left");
        player.setPos(new Vec3((town.centre().x - town.radius() / 16 - 3) * 16, 80, in.getMinBlockZ()));
        TownSigns.look(player);
        player.setPos(in.getMiddleBlockPosition(80).getCenter());
        h.assertTrue(TownSigns.look(player).isPresent(), "not told of on coming back");
        h.succeed();
    }

    /** Nobody chose The Lost Cities' profile for this server's world: it has ours, and is built by it. */
    @GameTest(template = EMPTY)
    public static void theOverworldGetsOurProfile(GameTestHelper h) {
        ServerLevel overworld = h.getLevel().getServer().overworld();
        h.assertValueEqual(LostData.getData(overworld).getSelectedProfile(), TownProfile.NAME, "the profile kept with the world");
        h.assertValueEqual(Towns.of(overworld).getProfile().getName(), TownProfile.NAME, "the profile it is built by");
        h.succeed();
    }

    /** A player who made a world and left The Lost Cities' screen on none has no towns in it, the next time either; in a world that was there before it says nothing. */
    @GameTest(template = EMPTY)
    public static void whoWantsNoTownsGetsNone(GameTestHelper h) {
        ServerLevel overworld = h.getLevel().getServer().overworld();
        ServerLevelData world = h.getLevel().getServer().getWorldData().overworldData();
        LostData kept = LostData.getData(overworld);
        List<String> found = new ArrayList<>();
        try {
            TownProfile.none(true);
            for (boolean there : new boolean[] {true, false}) {
                world.setInitialized(there);
                kept.setProfile("", "");
                TownProfile.choose(overworld);
                found.add(profile(overworld));
            }
            // The world is opened again, by a game that knows nothing of how it was made.
            TownProfile.none(false);
            world.setInitialized(true);
            TownProfile.choose(overworld);
            found.add(profile(overworld));
        } finally {
            TownProfile.none(false);
            world.setInitialized(true);
            kept.setProfile(TownProfile.NAME, "");
            Config.resetProfileCache();
        }
        h.assertValueEqual(found, List.of(TownProfile.NAME, "none", "none"), "the profile of a world there was, of the one made, and of that one opened again");
        h.succeed();
    }

    private static String profile(ServerLevel level) {
        Config.resetProfileCache();
        String profile = Config.getProfileForDimension(level, level.dimension());
        return profile == null ? "none" : profile;
    }

    /** The Lost Cities still has the overworld of the world played before, with its seed: as the next is opened it is thrown away. */
    @GameTest(template = EMPTY)
    public static void nothingOfTheLastWorldIsKept(GameTestHelper h) {
        ServerLevel overworld = h.getLevel().getServer().overworld();
        long last = overworld.getSeed() + 1;
        WorldGenLevel before = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
                (level, method, args) -> method.getName().equals("getSeed") ? last : method.invoke(overworld, args));
        Registration.LOSTCITY_FEATURE.get().cleanUp();
        h.assertValueEqual(Registration.LOSTCITY_FEATURE.get().getDimensionInfo(before).getSeed(), last, "the seed of the last world");
        h.assertValueEqual(Towns.of(overworld).getSeed(), last, "the seed it goes on with by itself");
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(overworld));
        h.assertValueEqual(Towns.of(overworld).getSeed(), overworld.getSeed(), "the seed the towns of this world follow");
        h.succeed();
    }

    private static boolean road(IDimensionInfo of, TownQuery.Building b, Direction side) {
        for (int i = 0; i < b.width(); i++) {
            int x = b.corner().x + (side.getAxis() == Direction.Axis.Z ? i : side == Direction.WEST ? -1 : b.width());
            int z = b.corner().z + (side.getAxis() == Direction.Axis.X ? i : side == Direction.NORTH ? -1 : b.depth());
            if (road(of, x, z)) return true;
        }
        return false;
    }

    /** Whether The Lost Cities builds a road there, whatever it planned. */
    private static boolean road(IDimensionInfo of, int x, int z) {
        return BuildingInfo.getChunkCharacteristics(new ChunkCoord(of.getType(), x, z), of).plannedRoadType != PlannedRoadType.NONE;
    }

    /** The chunks looked at, round a place between the town's centre and its edge, off the camp in the middle of its region; made if they are not. */
    static Iterable<ChunkPos> look(ServerLevel level, TownQuery.Town town) {
        ChunkPos best = town.centre();
        int most = -1;
        for (int dx = -8; dx <= 8; dx += 4) {
            for (int dz = -8; dz <= 8; dz += 4) {
                ChunkPos c = new ChunkPos(town.centre().x + dx, town.centre().z + dz);
                int land = (int) ChunkPos.rangeClosed(c, LOOK).filter(n -> TownQuery.get().isTown(level, n)).count();
                if (land > most) {
                    most = land;
                    best = c;
                }
            }
        }
        // One more all round: what is on the edge is dressed when its neighbour is made.
        ChunkPos.rangeClosed(best, LOOK + 1).forEach(c -> level.getChunk(c.x, c.z));
        return ChunkPos.rangeClosed(best, LOOK).toList();
    }
}
