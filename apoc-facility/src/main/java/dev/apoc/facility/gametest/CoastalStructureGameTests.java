package dev.apoc.facility.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.coastal.FishingSkiffWreckBlock;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.CoastalStructure;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.PlaceCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@link CoastalStructure} shoreline worldgen and the four intact-only coastal facilities:
 * {@code fishing_pier} (T1), {@code coastal_lighthouse} (T2), {@code cargo_wharf} (T3), and {@code container_port} (T4).
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class CoastalStructureGameTests {
    private static final String EMPTY = "gametest/empty", AREA = "gametest/empty_48", BATCH = "coastal";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int SHORE_STEP = 8;
    private static final long WORLD_SEED = 20261212L;
    private static final List<String> COASTAL_STRUCTURES = List.of(
            "fishing_pier", "coastal_lighthouse", "cargo_wharf", "container_port");

    private CoastalStructureGameTests() {}

    /** All four coastal structures live in {@code apoc_facility:military} with the other buildings (one a cell), have no desert twins, reject flat dry land, and stand on Overworld shores facing the sea. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void coastalStructuresStandOnOverworldShoresFacingTheSea(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        var structures = registries.registryOrThrow(Registries.STRUCTURE);
        for (String name : COASTAL_STRUCTURES) {
            StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(name), ApocFacility.id("military"));
            Structure s = structures.get(ApocFacility.id(name));
            h.assertTrue(s instanceof CoastalStructure, name + " is not a CoastalStructure");
            h.assertFalse(structures.containsKey(ApocFacility.id(name + "_desert")),
                    name + " must not have a desert variant");
        }

        // Superflat GameTest world has no ocean water: natural worldgen must refuse dry flat land.
        ServerLevel testLevel = h.getLevel();
        ChunkGenerator flatGen = testLevel.getChunkSource().getGenerator();
        Structure pier = structures.get(ApocFacility.id("fishing_pier"));
        LevelHeightAccessor flatHeights = LevelHeightAccessor.create(testLevel.getMinBuildHeight(), testLevel.getHeight());
        StructureStart flatNatural = pier.generate(
                registries, flatGen, flatGen.getBiomeSource(), testLevel.getChunkSource().randomState(),
                testLevel.getStructureManager(), WORLD_SEED, new ChunkPos(10, 10), 0, flatHeights, pier.biomes()::contains);
        h.assertFalse(flatNatural.isValid(), "fishing_pier must not naturally generate on dry flat land (biome predicate)");
        StructureStart flatNaturalAnyBiome = pier.generate(
                registries, flatGen, flatGen.getBiomeSource(), testLevel.getChunkSource().randomState(),
                testLevel.getStructureManager(), WORLD_SEED, new ChunkPos(10, 10), 0, flatHeights, b -> !b.is(Biomes.THE_VOID));
        h.assertFalse(flatNaturalAnyBiome.isValid(), "fishing_pier must not naturally generate on dry flat land (non-void predicate)");

        // Explicit /place structure (ServerLevel + all-biomes predicate) must succeed even in odd cells on Superflat.
        ChunkPos previewChunk = new ChunkPos(-5, -11);
        for (String name : COASTAL_STRUCTURES) {
            Structure s = structures.get(ApocFacility.id(name));
            StructureStart manualStart = s.generate(
                    registries, flatGen, flatGen.getBiomeSource(), testLevel.getChunkSource().randomState(),
                    testLevel.getStructureManager(), WORLD_SEED, previewChunk, 0, testLevel, biome -> true);
            h.assertTrue(manualStart.isValid(), name + " failed manual /place structure generation on Superflat at " + previewChunk);
        }
        BlockPos placeOrigin = new BlockPos(5740, -63, 5140);
        Vec3i placeBox = new Vec3i(121, 44, 121);
        preloadChunks(testLevel, placeOrigin, placeBox);
        try {
            int placed = PlaceCommand.placeStructure(
                    testLevel.getServer().createCommandSourceStack().withLevel(testLevel),
                    structures.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("fishing_pier"))),
                    new BlockPos(5800, -60, 5200));
            h.assertTrue(placed == 1, "PlaceCommand.placeStructure returned " + placed + " for fishing_pier");
            int checkedSkiffs = 0;
            for (BlockPos p : BlockPos.betweenClosed(placeOrigin, placeOrigin.offset(placeBox.getX() - 1, placeBox.getY() - 1, placeBox.getZ() - 1))) {
                BlockState st = testLevel.getBlockState(p);
                if (st.is(CoastalBlocks.FISHING_SKIFF_WRECK.get()) && (st.getValue(FishingSkiffWreckBlock.PART) / 2) % 2 == 0) {
                    checkedSkiffs++;
                    BlockState below = testLevel.getBlockState(p.below());
                    h.assertTrue(below.isAir() || below.is(Blocks.WATER),
                            "Boat must not have solid support block underneath at " + p.below() + ", found " + below);
                }
            }
            h.assertTrue(checkedSkiffs == 16, "Expected 16 lower skiff cells placed by PlaceCommand, got " + checkedSkiffs);
        } catch (CommandSyntaxException e) {
            throw new AssertionError("PlaceCommand.placeStructure failed for fishing_pier: " + e.getMessage(), e);
        } finally {
            clearArea(testLevel, placeOrigin, placeBox);
        }

        // Overworld shoreline placement check on fixed seed.
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        RandomState random = RandomState.create(
                ((NoiseBasedChunkGenerator) land).generatorSettings().value(),
                registries.lookupOrThrow(Registries.NOISE), WORLD_SEED);
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        int seaLevel = land.getSeaLevel();

        assertFindsValidShore(h, registries, land, random, heights, seaLevel, (CoastalStructure) pier, "fishing_pier", false);
        CoastalStructure wharf = (CoastalStructure) structures.get(ApocFacility.id("cargo_wharf"));
        assertFindsValidShore(h, registries, land, random, heights, seaLevel, wharf, "cargo_wharf", false);
        CoastalStructure port = (CoastalStructure) structures.get(ApocFacility.id("container_port"));
        assertFindsValidShore(h, registries, land, random, heights, seaLevel, port, "container_port", true);
        h.succeed();
    }

    /** A pier whose shore is town land stands on another, or nowhere. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void coastalStructuresKeepOutOfTowns(GameTestHelper h) {
        keepsOff(h, "a town", StandInTowns::with);
    }

    /** The same where a highway runs over the shore. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void coastalStructuresKeepOffHighways(GameTestHelper h) {
        keepsOff(h, "a highway", StandInTowns::withRoad);
    }

    private static void keepsOff(GameTestHelper h, String what, StandInTowns.Taking taking) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        Structure pier = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("fishing_pier"));
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), WORLD_SEED);
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        // The first chunk of the search above that has one.
        ChunkPos at = new ChunkPos(-36, 6);
        Supplier<StructureStart> site = () -> pier.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), WORLD_SEED, at, 0, heights, biome -> true);
        StructureStart start = site.get();
        h.assertTrue(start.isValid(), "no pier stands at " + at + ", with or without " + what);
        ChunkPos taken = new ChunkPos(start.getBoundingBox().getCenter());
        taking.with(land, taken::equals, () -> {
            StructureStart moved = site.get();
            h.assertTrue(!moved.isValid() || !moved.getBoundingBox().intersects(taken.getMinBlockX(), taken.getMinBlockZ(), taken.getMaxBlockX(), taken.getMaxBlockZ()), "a pier stands on " + what + " at " + taken);
        });
        taking.with(land, c -> true, () -> h.assertTrue(!site.get().isValid(), "with nothing round it but " + what + " a pier stands at " + at));
        h.succeed();
    }

    private static void assertFindsValidShore(
            GameTestHelper h,
            RegistryAccess registries,
            ChunkGenerator land,
            RandomState random,
            LevelHeightAccessor heights,
            int seaLevel,
            CoastalStructure coastal,
            String name,
            boolean evenGridOnly) {
        StructureStart found = null;
        if (evenGridOnly) {
            RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) registries.registryOrThrow(Registries.STRUCTURE_SET)
                    .get(coastal.room().orElseThrow().set()).placement();
            outer:
            for (int cx = -20; cx <= 20; cx += 2) {
                for (int cz = -20; cz <= 20; cz += 2) {
                    ChunkPos at = grid.getPotentialStructureChunk(WORLD_SEED, cx * grid.spacing(), cz * grid.spacing());
                    StructureStart start = coastal.generate(
                            registries, land, land.getBiomeSource(), random,
                            h.getLevel().getStructureManager(), WORLD_SEED, at, 0, heights, biome -> true);
                    if (start.isValid()) {
                        found = start;
                        break outer;
                    }
                }
            }
        } else {
            outer:
            for (int x = -60; x <= 60; x += 3) {
                for (int z = -60; z <= 60; z += 3) {
                    StructureStart start = coastal.generate(
                            registries, land, land.getBiomeSource(), random,
                            h.getLevel().getStructureManager(), WORLD_SEED, new ChunkPos(x, z), 0, heights, biome -> true);
                    if (start.isValid()) {
                        found = start;
                        break outer;
                    }
                }
            }
        }
        h.assertTrue(found != null && found.isValid(), name + " found no valid Overworld shoreline placement");
        int floor = LevelGroundStructure.groundFloor(found.getPieces());
        h.assertTrue(floor == seaLevel - 1, name + " groundFloor=" + floor + ", expected " + (seaLevel - 1));

        Rotation rot = found.getPieces().getFirst().getRotation();
        BoundingBox box = BoundingBox.encapsulatingBoxes(
                found.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
        BoundingBox landZone = CoastalStructure.landBox(box, rot, coastal.landDepth());
        BoundingBox seaZone = CoastalStructure.seaBox(box, rot, coastal.landDepth());

        int[] landStats = sampleZone(land, heights, random, seaLevel, landZone);
        int[] seaStats = sampleZone(land, heights, random, seaLevel, seaZone);
        h.assertTrue(landStats[0] > 0 && landStats[1] >= (int) Math.ceil(coastal.minLandShare() * landStats[0]),
                name + " land zone not dry enough: dry=" + landStats[1] + "/" + landStats[0] + " rot=" + rot);
        h.assertTrue(seaStats[0] > 0 && seaStats[2] >= (int) Math.ceil(coastal.minSeaShare() * seaStats[0]),
                name + " sea zone not watery enough: wet=" + seaStats[2] + "/" + seaStats[0] + " rot=" + rot);
    }

    /** Returns {@code [total, dryAtOrAboveSea, waterAtSeaLevel]}. */
    private static int[] sampleZone(
            ChunkGenerator land, LevelHeightAccessor heights, RandomState random, int seaLevel, BoundingBox zone) {
        int total = 0, dry = 0, wet = 0;
        for (int x : new int[]{zone.minX(), zone.maxX()}) {
            for (int z : new int[]{zone.minZ(), zone.maxZ()}) {
                int top = land.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                int fl = land.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
                total++;
                if (fl >= top && top >= seaLevel) dry++;
                if (fl < top && top == seaLevel) wet++;
            }
        }
        for (int x = zone.minX() + SHORE_STEP; x < zone.maxX(); x += SHORE_STEP) {
            for (int z = zone.minZ() + SHORE_STEP; z < zone.maxZ(); z += SHORE_STEP) {
                int top = land.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                int fl = land.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
                total++;
                if (fl >= top && top >= seaLevel) dry++;
                if (fl < top && top == seaLevel) wet++;
            }
        }
        return new int[]{total, dry, wet};
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void fishingPierValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("fishing_pier/main"), relOrigin, Blocks.SAND);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int containers = 0, secDoors = 0, skiffBlocks = 0, wetSkiff = 0;
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (KeycardGameTests.isContainer(st)) containers++;
            if (st.getBlock() instanceof SecurityDoorBlock) secDoors++;
            if (st.is(CoastalBlocks.FISHING_SKIFF_WRECK.get())) {
                skiffBlocks++;
                if (st.getValue(FishingSkiffWreckBlock.WATERLOGGED)) wetSkiff++;
            }
        }
        h.assertTrue(containers == 11, "fishing_pier expected 11 containers, got " + containers);
        h.assertTrue(secDoors == 0, "fishing_pier expected 0 security doors, got " + secDoors);
        h.assertTrue(skiffBlocks == 32 && wetSkiff == 16,
                "fishing_pier expected 2 whole skiffs (32 blocks, 16 waterlogged), got " + skiffBlocks + " / wet=" + wetSkiff);
        for (BlockPos skiff : List.of(new BlockPos(8, 6, 28), new BlockPos(23, 6, 28))) {
            BlockPos abs = absOrigin.offset(skiff);
            h.assertTrue(CoastalBlocks.FISHING_SKIFF_WRECK.get().isWhole(level, abs, level.getBlockState(abs)),
                    "Expected whole fishing_skiff_wreck at " + skiff);
        }

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(17, 7, 1), List.of(
                new BlockPos(8, 7, 8),
                new BlockPos(28, 7, 9),
                new BlockPos(13, 7, 27),
                new BlockPos(17, 8, 37),
                new BlockPos(23, 7, 9)));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void coastalLighthouseValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("coastal_lighthouse/main"), relOrigin, Blocks.STONE);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int containers = 0, skiffBlocks = 0, wetSkiff = 0;
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (KeycardGameTests.isContainer(st)) containers++;
            if (st.is(CoastalBlocks.FISHING_SKIFF_WRECK.get())) {
                skiffBlocks++;
                if (st.getValue(FishingSkiffWreckBlock.WATERLOGGED)) wetSkiff++;
            }
        }
        h.assertTrue(containers == 16, "coastal_lighthouse expected 16 containers, got " + containers);
        h.assertTrue(skiffBlocks == 16 && wetSkiff == 8,
                "coastal_lighthouse expected 1 whole skiff (16 blocks, 8 waterlogged), got " + skiffBlocks + " / wet=" + wetSkiff);
        BlockPos skiffAbs = absOrigin.offset(25, 6, 32);
        h.assertTrue(CoastalBlocks.FISHING_SKIFF_WRECK.get().isWhole(level, skiffAbs, level.getBlockState(skiffAbs)),
                "Expected whole fishing_skiff_wreck at (25,6,32)");
        for (int ly = 30; ly <= 32; ly++) {
            h.assertTrue(level.getBlockState(absOrigin.offset(19, ly, 14)).is(CoastalBlocks.LIGHTHOUSE_BEACON_LAMP.get()),
                    "Missing lighthouse_beacon_lamp at local (19," + ly + ",14)");
        }

        StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(31, 7, 7));
        StructureTestHelper.assertLockedDoorAndExitWork(
                h, relOrigin, new BlockPos(30, 7, 10), new BlockPos(29, 8, 8),
                FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(19, 7, 2), List.of(
                new BlockPos(8, 7, 9),
                new BlockPos(28, 7, 14),
                new BlockPos(19, 30, 18),
                new BlockPos(19, 8, 36),
                new BlockPos(16, 16, 14),
                new BlockPos(16, 25, 13),
                new BlockPos(20, 30, 12)));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void cargoWharfValidates(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        assertJigsawCount(h, "cargo_wharf/start", "wharf_anchor", 7, 116, 4, 520);

        Vec3i size = new Vec3i(64, 28, 64);
        BlockPos absBase = new BlockPos(5200, 64, 5200);
        BlockPos relOrigin = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        preloadChunks(level, absBase, size);
        try {
            clearArea(level, absBase, size);
            placeTiles(h, "cargo_wharf", 2, 2, 32, absBase);

            int containers = 0, jigsaws = 0, trucks = 0, forklifts = 0;
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
                BlockState st = level.getBlockState(p);
                if (KeycardGameTests.isContainer(st)) containers++;
                if (st.is(Blocks.JIGSAW)) jigsaws++;
                if (st.is(CommercialBlocks.BOX_TRUCK_WRECK.get())) trucks++;
                if (st.is(CoastalBlocks.FORKLIFT_WRECK.get())) forklifts++;
            }
            h.assertTrue(jigsaws == 0, "cargo_wharf left " + jigsaws + " jigsaw blocks");
            h.assertTrue(containers == 40, "cargo_wharf expected 40 containers, got " + containers);
            h.assertTrue(trucks == 30, "cargo_wharf expected 1 whole box_truck_wreck (30 blocks), got " + trucks);
            h.assertTrue(forklifts == 12, "cargo_wharf expected 1 whole forklift_wreck (12 blocks), got " + forklifts);

            StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(8, 7, 13));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relOrigin, new BlockPos(8, 7, 17), new BlockPos(7, 8, 15),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(9, 8, 18));

            StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(31, 7, 1), List.of(
                    new BlockPos(21, 7, 4),
                    new BlockPos(20, 7, 20),
                    new BlockPos(16, 11, 11),
                    new BlockPos(51, 7, 9),
                    new BlockPos(51, 7, 17),
                    new BlockPos(43, 17, 35),
                    new BlockPos(24, 8, 35),
                    new BlockPos(28, 8, 48),
                    new BlockPos(44, 8, 49),
                    new BlockPos(31, 4, 48),
                    new BlockPos(16, 7, 10),
                    new BlockPos(26, 11, 10)));
        } finally {
            clearArea(level, absBase, size);
        }
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void containerPortValidates(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        assertJigsawCount(h, "container_port/start", "port_anchor", 7, 116, 25, 560);

        Vec3i size = new Vec3i(160, 38, 160);
        BlockPos absBase = new BlockPos(5500, 64, 5200);
        BlockPos relOrigin = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        preloadChunks(level, absBase, size);
        try {
            clearArea(level, absBase, size);
            placeTiles(h, "container_port", 5, 5, 32, absBase);

            int containers = 0, jigsaws = 0, trucks = 0, sedans = 0, ambulances = 0, forklifts = 0, skiffs = 0, wetSkiffs = 0;
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
                BlockState st = level.getBlockState(p);
                if (KeycardGameTests.isContainer(st)) containers++;
                if (st.is(Blocks.JIGSAW)) jigsaws++;
                if (st.is(CommercialBlocks.BOX_TRUCK_WRECK.get())) trucks++;
                if (st.is(CommercialBlocks.SEDAN_WRECK.get())) sedans++;
                if (st.is(MedicalBlocks.AMBULANCE.get())) ambulances++;
                if (st.is(CoastalBlocks.FORKLIFT_WRECK.get())) forklifts++;
                if (st.is(CoastalBlocks.FISHING_SKIFF_WRECK.get())) {
                    skiffs++;
                    if (st.getValue(FishingSkiffWreckBlock.WATERLOGGED)) wetSkiffs++;
                }
            }
            h.assertTrue(jigsaws == 0, "container_port left " + jigsaws + " jigsaw blocks");
            h.assertTrue(containers == 152, "container_port expected 152 containers, got " + containers);
            h.assertTrue(trucks == 60, "container_port expected 2 whole box trucks (60), got " + trucks);
            h.assertTrue(sedans == 16, "container_port expected 1 whole sedan (16), got " + sedans);
            h.assertTrue(ambulances == 30, "container_port expected 1 whole ambulance (30), got " + ambulances);
            h.assertTrue(forklifts == 48, "container_port expected 4 whole forklifts (48), got " + forklifts);
            h.assertTrue(skiffs == 48 && wetSkiffs == 16,
                    "container_port expected 3 whole skiffs (48 blocks, 16 waterlogged), got " + skiffs + " / wet=" + wetSkiffs);

            // Double-layer indestructible panoramic glass on 4F Master Control Vault
            for (int gz : new int[]{59, 60}) {
                BlockPos gp = absBase.offset(14, 24, gz);
                BlockState gs = level.getBlockState(gp);
                h.assertTrue(gs.is(FacilityBlocks.REINFORCED_SECURITY_GLASS.get()),
                        "Missing reinforced_security_glass at local (14,24," + gz + ")");
                h.assertTrue(gs.getDestroySpeed(level, gp) < 0f,
                        "reinforced_security_glass must be indestructible at local (14,24," + gz + ")");
            }

            // Vault #1: Customs 3F (industrial_ops, blue worker card)
            StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(10, 18, 40));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relOrigin, new BlockPos(11, 18, 45), new BlockPos(10, 19, 43),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(12, 19, 46));

            // Vault #2: Gantry Crane #1 (industrial_ops, blue worker card)
            StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(42, 23, 99));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relOrigin, new BlockPos(46, 23, 99), new BlockPos(44, 24, 100),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(47, 24, 100));

            // Vault #3: Bonded Warehouse (industrial_customs, purple customs card)
            StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(147, 8, 40));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relOrigin, new BlockPos(141, 8, 38), new BlockPos(143, 9, 37),
                    FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), FacilityItems.INDUSTRIAL_WORKER_CARD.get(),
                    true, new BlockPos(140, 9, 37));

            // Vault #4: Customs 4F Master Control Tower (industrial_director, gold master card)
            StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(14, 23, 53));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relOrigin, new BlockPos(14, 23, 46), new BlockPos(13, 24, 48),
                    FacilityItems.INDUSTRIAL_MASTER_CARD.get(), FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(),
                    true, new BlockPos(15, 24, 45));

            StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(74, 8, 2), List.of(
                    new BlockPos(74, 8, 7),
                    new BlockPos(18, 8, 20),
                    new BlockPos(7, 17, 6),
                    new BlockPos(151, 17, 6),
                    new BlockPos(52, 8, 22),
                    new BlockPos(112, 8, 18),
                    new BlockPos(16, 8, 46),
                    new BlockPos(12, 13, 46),
                    new BlockPos(12, 13, 54),
                    new BlockPos(18, 18, 50),
                    new BlockPos(19, 23, 44),
                    new BlockPos(16, 8, 76),
                    new BlockPos(58, 2, 45),
                    new BlockPos(106, 2, 45),
                    new BlockPos(82, 2, 68),
                    new BlockPos(42, 8, 38),
                    new BlockPos(42, 13, 54),
                    new BlockPos(115, 13, 54),
                    new BlockPos(140, 8, 50),
                    new BlockPos(134, 13, 49),
                    new BlockPos(139, 8, 70),
                    new BlockPos(149, 8, 70),
                    new BlockPos(18, 8, 110),
                    new BlockPos(48, 23, 99),
                    new BlockPos(110, 23, 96),
                    new BlockPos(56, 9, 95),
                    new BlockPos(72, 9, 112),
                    new BlockPos(60, 4, 125),
                    new BlockPos(84, 4, 125),
                    new BlockPos(112, 4, 125),
                    new BlockPos(134, 9, 124),
                    new BlockPos(134, 14, 124),
                    new BlockPos(134, 19, 124),
                    new BlockPos(134, 24, 124),
                    new BlockPos(71, 13, 43),
                    new BlockPos(86, 9, 125),
                    new BlockPos(73, 13, 129),
                    new BlockPos(128, 13, 126),
                    new BlockPos(73, 8, 12),
                    new BlockPos(85, 8, 12),
                    new BlockPos(118, 8, 18),
                    new BlockPos(142, 18, 21),
                    new BlockPos(8, 8, 60),
                    new BlockPos(10, 13, 38),
                    new BlockPos(9, 18, 59),
                    new BlockPos(3, 18, 53),
                    new BlockPos(3, 23, 60),
                    new BlockPos(26, 8, 68),
                    new BlockPos(24, 13, 78),
                    new BlockPos(145, 14, 42),
                    new BlockPos(79, 13, 55),
                    new BlockPos(134, 24, 109),
                    new BlockPos(134, 24, 141),
                    new BlockPos(142, 9, 120),
                    new BlockPos(145, 9, 124)));
        } finally {
            clearArea(level, absBase, size);
        }
        h.succeed();
    }

    private static void assertJigsawCount(
            GameTestHelper h, String poolPath, String anchorName, int maxDepth, int maxDist, int expected, int chunkSeedOffset) {
        ServerLevel level = h.getLevel();
        Holder<StructureTemplatePool> startPool = level.registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL, ApocFacility.id(poolPath)));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(),
                level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id(anchorName)),
                maxDepth, jigsawStart, false, Optional.empty(), maxDist,
                PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.IGNORE_WATERLOGGING)
                .orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + poolPath));
        int count = stub.getPiecesBuilder().build().pieces().size();
        h.assertTrue(count == expected, "Expected " + expected + " Jigsaw pieces for " + poolPath + ", got " + count);
    }

    private static void preloadChunks(ServerLevel level, BlockPos absBase, Vec3i size) {
        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + size.getX()) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + size.getZ()) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    private static void placeTiles(GameTestHelper h, String name, int nx, int nz, int tileSize, BlockPos absBase) {
        ServerLevel level = h.getLevel();
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setKnownShape(true)
                .addProcessor(JigsawReplacementProcessor.INSTANCE);
        for (int tz = 0; tz < nz; tz++) {
            for (int tx = 0; tx < nx; tx++) {
                ResourceLocation id = ApocFacility.id(name + "/tile_" + tx + "_0_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(id)
                        .orElseThrow(() -> new AssertionError("Missing tile template: " + id));
                BlockPos tileOrigin = absBase.offset(tx * tileSize, 0, tz * tileSize);
                h.assertTrue(tpl.placeInWorld(level, tileOrigin, tileOrigin, settings, level.random, FAST_FLAGS),
                        "Failed to place tile " + id);
            }
        }
    }

    private static void openHandDoors(ServerLevel level, BlockPos absOrigin, Vec3i size) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof DoorBlock door
                    && !(st.getBlock() instanceof SecurityDoorBlock)
                    && door.type().canOpenByHand()) {
                level.setBlock(p, air, FAST_FLAGS);
            }
        }
    }

    private static void clearArea(ServerLevel level, BlockPos absBase, Vec3i size) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            if (!level.getBlockState(p).isAir()) {
                level.setBlock(p, air, FAST_FLAGS);
            }
        }
    }
}
