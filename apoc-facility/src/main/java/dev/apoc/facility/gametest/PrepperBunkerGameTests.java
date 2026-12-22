package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.CeilingRailBlock;
import dev.apoc.facility.military.CeilingRailBlock.Mount;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.RailMotorBlock;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.OtherModsProcessor;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates the Doomsday Prepper Bunker ({@code prepper_bunker} and {@code prepper_bunker_desert}, 64x28x64,
 * 4 Jigsaw pieces, intact-only operational shelter): surface homestead cabin with concealed hatch stairwell,
 * brightly lit stockpiles, 100 containers, 3 double-layer vaults, full walkability, {@code other_mods} swaps,
 * and a fully energized 345-block {@code ceiling_rail} + 4 {@code rail_motor} boss traversal network.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class PrepperBunkerGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "prepper_bunker";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Vec3i BUNKER_SIZE = new Vec3i(64, 28, 64);
    private static final List<int[]> TILE_GRID = List.of(
            new int[]{0, 0, 0}, new int[]{1, 0, 0},
            new int[]{0, 0, 1}, new int[]{1, 0, 1}
    );

    private PrepperBunkerGameTests() {}

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void prepperBunkerWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "prepper_bunker", Blocks.GRASS_BLOCK,
                new BlockPos(5200, 64, 4000), 520);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void prepperBunkerDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "prepper_bunker_desert", Blocks.SAND,
                new BlockPos(5400, 64, 4000), 540);
        h.succeed();
    }

    /**
     * One the world puts somewhere has its ground floor, the yard, 15 over the lowest of it, and all of the bunker under that: from there
     * down apoc-raid lets nothing spawn (its {@code #apoc_raid:no_spawns_underground}), and the yard over it is as any land.
     */
    @GameTest(template = "gametest/empty", batch = "sites", timeoutTicks = 400)
    public static void allOfTheBunkerIsUnderItsGroundFloor(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(((NoiseBasedChunkGenerator) land).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 7);
        for (String id : List.of("prepper_bunker", "prepper_bunker_desert")) {
            Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(id));
            StructureStart start = StructureStart.INVALID_START;
            for (int x = -30; x <= 30 && !start.isValid(); x += 20) {
                for (int z = -30; z <= 30 && !start.isValid(); z += 20) {
                    start = structure.generate(registries, land, land.getBiomeSource(), random, h.getLevel().getStructureManager(), 7, new ChunkPos(x, z), 0, heights, biome -> true);
                }
            }
            h.assertTrue(start.isValid(), "nowhere for a " + id);
            int low = start.getPieces().stream().map(StructurePiece::getBoundingBox).mapToInt(b -> b.minY()).min().orElseThrow();
            int floor = LevelGroundStructure.groundFloor(start.getPieces());
            h.assertTrue(start.getPieces().size() == TILE_GRID.size() && floor == low + 15, id + ": the ground floor is " + (floor - low) + " over the lowest of its " + start.getPieces().size() + " pieces");
        }
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 15, gz);
    }

    private static void validateVariant(
            GameTestHelper h,
            String variant,
            String structureName,
            Block groundFill,
            BlockPos absBase,
            int chunkSeedOffset) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
        ServerLevel level = h.getLevel();

        Holder<StructureTemplatePool> startPool = level.registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ApocFacility.id("prepper_bunker/" + variant + "/start")));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(),
                level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id("prepper_bunker_anchor")),
                4, jigsawStart, false, Optional.empty(), 96,
                PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.IGNORE_WATERLOGGING)
                .orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + structureName));
        int pieceCount = stub.getPiecesBuilder().build().pieces().size();
        h.assertTrue(pieceCount == TILE_GRID.size(),
                "Expected " + TILE_GRID.size() + " Jigsaw pieces for " + structureName + ", got " + pieceCount);

        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + 64) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + 64) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }

        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        try {
            for (int z = 0; z < 64; z++) {
                for (int x = 0; x < 64; x++) {
                    level.setBlock(absBase.offset(x, 15, z), groundFill.defaultBlockState(), FAST_FLAGS);
                    for (int y = 0; y < 28; y++) {
                        if (y != 15) {
                            level.setBlock(absBase.offset(x, y, z), Blocks.AIR.defaultBlockState(), FAST_FLAGS);
                        }
                    }
                }
            }

            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setKnownShape(true)
                    .addProcessor(JigsawReplacementProcessor.INSTANCE);
            for (int[] t : TILE_GRID) {
                int tx = t[0], tz = t[2];
                ResourceLocation tplId = ApocFacility.id("prepper_bunker/" + variant + "/tile_" + tx + "_0_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(tplId)
                        .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
                Vec3i tSize = tpl.getSize();
                h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                        tplId + " exceeds 48^3 limit: " + tSize);
                BlockPos tileAbs = absBase.offset(tx * 32, 0, tz * 32);
                h.assertTrue(tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, FAST_FLAGS),
                        "Failed to place tile " + tplId);
            }

            int containers = 0;
            int generatorsOn = 0;
            int lampsOn = 0;
            int lampsDark = 0;
            int rails = 0;
            int flushRails = 0;
            int dropRails = 0;
            int motors = 0;

            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 27, 63))) {
                BlockState st = level.getBlockState(p);
                h.assertFalse(st.is(Blocks.JIGSAW), "Unreplaced minecraft:jigsaw block at " + p);
                if (KeycardGameTests.isContainer(st)) {
                    containers++;
                }
                if (st.is(MilitaryBlocks.FIELD_GENERATOR.get()) && st.getValue(PowerState.STATE) == PowerState.ON) {
                    generatorsOn++;
                }
                if (st.is(MilitaryBlocks.INDUSTRIAL_LAMP.get())
                        || st.is(MedicalBlocks.CLEANROOM_LIGHT_PANEL.get())
                        || st.is(CommercialBlocks.MALL_CEILING_LIGHT.get())
                        || st.is(MilitaryBlocks.FLOODLIGHT.get())) {
                    if (st.getValue(PowerState.STATE) == PowerState.ON) lampsOn++;
                    else lampsDark++;
                }
                if (st.is(MilitaryBlocks.CEILING_RAIL.get())) {
                    rails++;
                    h.assertTrue(st.getValue(CeilingRailBlock.POWERED) && !st.getValue(CeilingRailBlock.BROKEN),
                            "Ceiling rail must be intact & powered in " + structureName + " at " + p.subtract(absBase));
                    if (st.getValue(CeilingRailBlock.MOUNT) == Mount.FLUSH) flushRails++;
                    if (st.getValue(CeilingRailBlock.MOUNT) == Mount.DROP) dropRails++;
                }
                if (st.is(MilitaryBlocks.RAIL_MOTOR.get())) {
                    motors++;
                    h.assertTrue(st.getValue(RailMotorBlock.POWERED) && !st.getValue(RailMotorBlock.BROKEN),
                            "Rail motor must be intact & powered in " + structureName + " at " + p.subtract(absBase));
                }
            }

            h.assertTrue(containers == 100, "Expected 100 searchable containers in " + structureName + ", found " + containers);
            h.assertTrue(generatorsOn == 2, "Expected 2 active field_generators in " + structureName + ", found " + generatorsOn);
            h.assertTrue(lampsOn >= 45 && lampsDark == 0,
                    "Expected brightly lit bunker (>=45 lamps on, 0 dark), found on=" + lampsOn + " dark=" + lampsDark);
            h.assertTrue(rails >= 150 && flushRails > 40 && dropRails > 40,
                    "Expected >=150 powered ceiling_rails (flush=" + flushRails + ", drop=" + dropRails + "), got " + rails);
            h.assertTrue(motors == 4, "Expected 4 powered rail_motors in " + structureName + ", found " + motors);

            // Diesel generators have clear walkable access
            StructureTestHelper.assertGeneratorClearance(h, relBase, gp(42, -10, 7), Direction.SOUTH);
            StructureTestHelper.assertGeneratorClearance(h, relBase, gp(46, -10, 7), Direction.SOUTH);

            // All 3 vaults are 6-sided double-layer indestructible-sealed
            StructureTestHelper.assertLockedRoomSealed(h, relBase, BUNKER_SIZE, gp(11, -10, 11));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, BUNKER_SIZE, gp(50, -10, 46));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, BUNKER_SIZE, gp(50, -10, 54));

            // Key / keycard locks and interior emergency exit buttons operate properly
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(11, -10, 16), gp(10, -9, 15),
                    FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(44, -10, 46), gp(45, -9, 45),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, null);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(44, -10, 54), gp(45, -9, 53),
                    FacilityItems.BUNKER_RED_KEYCARD.get(), FacilityItems.BASE_BLUE_KEYCARD.get(),
                    true, gp(42, -9, 53));

            // Full player walkability from surface cabin yard through back closet hatch stairwell into every underground wing
            StructureTestHelper.assertReachable(h, relBase, BUNKER_SIZE, gp(28, 1, 38), List.of(
                    gp(27, 1, 30),   // Cabin Living Room
                    gp(34, 1, 29),   // Cabin Kitchenette
                    gp(25, 1, 23),   // Cabin Bedroom
                    gp(32, 1, 25),   // Cabin Back Hatch Closet
                    gp(33, -10, 12), // Hatch Airlock Mudroom
                    gp(22, -10, 12), // NW Security & Radio Hub
                    gp(47, -10, 12), // NE Diesel Power Plant
                    gp(12, -10, 29), // West Bulk Food Warehouse
                    gp(11, -10, 18), // Outside Vault #1
                    gp(31, -10, 30), // Central Juggernaut Welding Arena
                    gp(50, -10, 30), // East Heavy Munitions Magazine
                    gp(18, -10, 50), // SW Prepper Living & Diner
                    gp(10, -10, 50), // SW Hydroponics Grow Bay
                    gp(32, -10, 50), // South Medical Dispensary
                    gp(41, -10, 46), // Outside Vault #2
                    gp(41, -10, 54)  // Outside Vault #3
            ));

            // Verify other_mods processor lists carry 1 spawn_marker (Old Greg's boss marker at [31,5,30]: nobody else is down there)
            // + 2 folding_surgery_bed blocks (head+foot)
            var lists = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST);
            int markerSwaps = 0;
            int bedSwaps = 0;
            boolean foundBossMarker = false;
            for (int[] t : TILE_GRID) {
                ResourceKey<net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList> key =
                        ResourceKey.create(Registries.PROCESSOR_LIST,
                                ApocFacility.id("prepper_bunker/tile_" + t[0] + "_0_" + t[2]));
                var opt = lists.get(key);
                if (opt.isEmpty()) continue;
                for (StructureProcessor proc : opt.get().value().list()) {
                    if (proc instanceof OtherModsProcessor omp) {
                        for (OtherModsProcessor.Swap swap : omp.swaps()) {
                            String name = swap.state().getString("Name");
                            if (name.equals("apoc_raid:spawn_marker")) {
                                markerSwaps++;
                                if (t[0] == 0 && t[2] == 0 && swap.at().equals(new BlockPos(31, 5, 30))
                                        && swap.nbt().map(nbt -> "apoc_mobs:bosses/greg".equals(nbt.getString("pool"))
                                                && nbt.getInt("radius") == 0
                                                && nbt.getInt("count") == 1).orElse(false)) {
                                    foundBossMarker = true;
                                }
                            }
                            if (name.equals("apoc_medical:folding_surgery_bed")) bedSwaps++;
                        }
                    }
                }
            }
            h.assertTrue(markerSwaps == 1, "Expected 1 spawn_marker swap across prepper_bunker tiles, found " + markerSwaps);
            h.assertTrue(foundBossMarker, "Missing Old Greg boss spawn_marker (apoc_mobs:bosses/greg, radius=0) at tile_0_0_0 [31,5,30]");
            h.assertTrue(bedSwaps == 2, "Expected 2 folding_surgery_bed (head+foot) swaps in prepper_bunker, found " + bedSwaps);
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 27, 63))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), FAST_FLAGS);
            }
        }
    }
}
