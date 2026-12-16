package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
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
 * Validates intact {@code mega_mall} (160x32x128, 20 Jigsaw pieces) woodland and desert assemblies:
 * full 5x4 Jigsaw placement, 5 multi-tier vaults, 324 containers, 10 wrecked vehicles, generator,
 * partitioned B1/hypermarkets, individual 1F/2F shops, and B1..Roof walkability.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MegaMallGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "mega_mall";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Vec3i MALL_SIZE = new Vec3i(160, 32, 128);
    private static final List<int[]> TILE_GRID = buildTileGrid();

    private static List<int[]> buildTileGrid() {
        List<int[]> list = new ArrayList<>(20);
        for (int tz = 0; tz < 4; tz++) {
            for (int tx = 0; tx < 5; tx++) {
                list.add(new int[]{tx, 0, tz});
            }
        }
        return List.copyOf(list);
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void megaMallWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "mega_mall", Blocks.GRASS_BLOCK,
                new BlockPos(4000, 64, 4000), 420);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void megaMallDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "mega_mall_desert", Blocks.SAND,
                new BlockPos(4300, 64, 4000), 440);
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 7, gz);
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
                        ApocFacility.id("mega_mall/" + variant + "/start")));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(),
                level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id("mall_anchor")),
                7, jigsawStart, false, Optional.empty(), 116,
                PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.IGNORE_WATERLOGGING)
                .orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + structureName));
        int pieceCount = stub.getPiecesBuilder().build().pieces().size();
        h.assertTrue(pieceCount == TILE_GRID.size(),
                "Expected " + TILE_GRID.size() + " Jigsaw pieces for " + structureName + ", got " + pieceCount);

        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + 160) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + 128) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }

        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        try {
            BlockState groundState = groundFill.defaultBlockState();
            BlockState airState = Blocks.AIR.defaultBlockState();
            for (int z = 0; z < 128; z++) {
                for (int x = 0; x < 160; x++) {
                    level.setBlock(absBase.offset(x, 7, z), groundState, FAST_FLAGS);
                    for (int y = 0; y < 32; y++) {
                        if (y != 7) {
                            BlockPos p = absBase.offset(x, y, z);
                            if (!level.getBlockState(p).isAir()) {
                                level.setBlock(p, airState, FAST_FLAGS);
                            }
                        }
                    }
                }
            }

            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setKnownShape(true)
                    .addProcessor(JigsawReplacementProcessor.INSTANCE);
            for (int[] t : TILE_GRID) {
                int tx = t[0], tz = t[2];
                ResourceLocation tplId = ApocFacility.id("mega_mall/" + variant + "/tile_" + tx + "_0_" + tz);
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
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(159, 31, 127))) {
                BlockState st = level.getBlockState(p);
                h.assertFalse(st.is(Blocks.JIGSAW), "Unreplaced minecraft:jigsaw block at " + p);
                if (KeycardGameTests.isContainer(st)) {
                    containers++;
                }
            }
            h.assertTrue(containers == 324,
                    "Expected 324 searchable containers in mega_mall " + variant + ", found " + containers);

            // Verify all 10 multi-cell wrecked vehicles remain whole (5 sedans, 3 box trucks, 2 ambulances)
            for (BlockPos sedLocal : List.of(gp(20, -5, 72), gp(45, -5, 42), gp(112, -5, 44), gp(48, 1, 114), gp(108, 1, 114))) {
                BlockPos sedAbs = absBase.offset(sedLocal);
                h.assertTrue(CommercialBlocks.SEDAN_WRECK.get().isWhole(level, sedAbs, level.getBlockState(sedAbs)),
                        "Expected whole sedan_wreck at " + sedLocal);
            }
            for (BlockPos trkLocal : List.of(gp(16, -5, 22), gp(16, 1, 86), gp(140, 1, 116))) {
                BlockPos trkAbs = absBase.offset(trkLocal);
                h.assertTrue(CommercialBlocks.BOX_TRUCK_WRECK.get().isWhole(level, trkAbs, level.getBlockState(trkAbs)),
                        "Expected whole box_truck_wreck at " + trkLocal);
            }
            for (BlockPos ambLocal : List.of(gp(82, -5, 22), gp(72, 1, 114))) {
                BlockPos ambAbs = absBase.offset(ambLocal);
                h.assertTrue(MedicalBlocks.AMBULANCE.get().isWhole(level, ambAbs, level.getBlockState(ambAbs)),
                        "Expected whole ambulance at " + ambLocal);
            }

            // All 5 vaults stay 6-sided 2-layer sealed
            StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, gp(80, -5, 45));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, gp(110, -5, 77));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, gp(80, 1, 70));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, gp(15, 1, 50));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, gp(43, 9, 74));

            StructureTestHelper.assertGeneratorClearance(h, relBase, gp(88, 1, 116), Direction.NORTH);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(80, -5, 49), gp(79, -4, 48),
                    FacilityItems.BUNKER_RED_KEYCARD.get(), FacilityItems.BASE_BLUE_KEYCARD.get(),
                    true, gp(81, -4, 50));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(105, -5, 77), gp(106, -4, 76),
                    FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(),
                    false, null);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(80, 1, 74), gp(79, 2, 73),
                    FacilityItems.BASE_BLUE_KEYCARD.get(), FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(),
                    true, gp(81, 2, 75));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(19, 1, 50), gp(18, 2, 49),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(),
                    false, null);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(49, 9, 74), gp(48, 10, 73),
                    FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, gp(50, 10, 75));

            if (variant.equals("woodland")) {
                StructureTestHelper.assertReachable(h, relBase, MALL_SIZE, gp(80, 1, 108), List.of(
                        gp(74, 1, 84), gp(86, 1, 58), gp(80, 1, 77),
                        gp(58, 1, 95), gp(52, 1, 95), gp(58, 1, 78), gp(52, 1, 78),
                        gp(58, 1, 67), gp(52, 1, 67), gp(56, 1, 50),
                        gp(102, 1, 95), gp(100, 1, 78), gp(107, 1, 78),
                        gp(100, 1, 67), gp(107, 1, 67), gp(100, 1, 50), gp(107, 1, 50),
                        gp(28, 1, 96), gp(26, 1, 80), gp(40, 1, 80), gp(18, 1, 68),
                        gp(11, 1, 79), gp(22, 1, 50), gp(35, 1, 52),
                        gp(16, 1, 14), gp(34, 1, 14), gp(24, 1, 34), gp(66, 1, 20),
                        gp(79, 1, 35), gp(96, 1, 24), gp(126, 1, 24), gp(144, 1, 32), gp(144, 1, 16),
                        gp(116, 1, 96), gp(126, 1, 66), gp(130, 1, 72), gp(147, 1, 68),
                        gp(126, 1, 48), gp(146, 1, 48),
                        gp(28, -5, 80), gp(61, -5, 85), gp(16, -5, 91), gp(16, -5, 52), gp(62, -5, 15),
                        gp(80, -5, 52), gp(102, -5, 77), gp(144, -5, 53), gp(144, -5, 21),
                        gp(76, 9, 95), gp(56, 9, 95), gp(56, 9, 85), gp(52, 9, 74), gp(56, 9, 55),
                        gp(102, 9, 95), gp(102, 9, 82), gp(102, 9, 67), gp(102, 9, 52),
                        gp(24, 9, 76), gp(16, 9, 95), gp(16, 9, 15), gp(36, 9, 15), gp(36, 9, 34), gp(78, 9, 35),
                        gp(122, 9, 92), gp(142, 9, 92), gp(126, 9, 24), gp(145, 9, 22),
                        gp(70, 17, 45)
                ));
            }
        } finally {
            BlockState air = Blocks.AIR.defaultBlockState();
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(159, 31, 127))) {
                if (!level.getBlockState(p).isAir()) {
                    level.setBlock(p, air, FAST_FLAGS);
                }
            }
        }
    }
}
