package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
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
 * Validates {@code general_hospital} (T4, 64x28x64, 4 Jigsaw pieces) woodland and desert structures:
 * intact & ruined Jigsaw assembly, 4 multi-tier vaults (key + keycards), 47 containers, 2 ambulances, and walkability.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class GeneralHospitalGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    private static final Vec3i HOSPITAL_SIZE = new Vec3i(64, 28, 64);
    private static final List<int[]> TILE_GRID = List.of(
            new int[]{0, 0, 1}, new int[]{1, 0, 1},
            new int[]{0, 0, 0}, new int[]{1, 0, 0}
    );

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void generalHospitalWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "general_hospital", Blocks.GRASS_BLOCK,
                new BlockPos(3000, 64, 3000), 300, false);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void generalHospitalDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "general_hospital_desert", Blocks.SAND,
                new BlockPos(3160, 64, 3000), 320, false);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void generalHospitalRuinedValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "general_hospital", Blocks.GRASS_BLOCK,
                new BlockPos(3000, 64, 3160), 340, true);
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 6, gz);
    }

    private static void validateVariant(
            GameTestHelper h,
            String variant,
            String structureName,
            Block groundFill,
            BlockPos absBase,
            int chunkSeedOffset,
            boolean ruined) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
        ServerLevel level = h.getLevel();

        String poolSub = ruined ? "/ruined/start" : "/start";
        Holder<StructureTemplatePool> startPool = level.registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ApocFacility.id("general_hospital/" + variant + poolSub)));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(),
                level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id("hospital_anchor")),
                7, jigsawStart, false, Optional.empty(), 116,
                PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.IGNORE_WATERLOGGING)
                .orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + structureName));
        int pieceCount = stub.getPiecesBuilder().build().pieces().size();
        h.assertTrue(pieceCount == TILE_GRID.size(),
                "Expected " + TILE_GRID.size() + " Jigsaw pieces for " + structureName + " (ruined=" + ruined + "), got " + pieceCount);

        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + 64) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + 64) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }

        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        try {
            for (int z = 0; z < 64; z++) {
                for (int x = 0; x < 64; x++) {
                    level.setBlock(absBase.offset(x, 6, z), groundFill.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = 0; y < 28; y++) {
                        if (y != 6) {
                            level.setBlock(absBase.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }

            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setKnownShape(true)
                    .addProcessor(JigsawReplacementProcessor.INSTANCE);
            if (ruined) {
                settings.addProcessor(new RuinProcessor(3));
            }
            for (int[] t : TILE_GRID) {
                int tx = t[0], tz = t[2];
                ResourceLocation tplId = ApocFacility.id("general_hospital/" + variant + "/tile_" + tx + "_0_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(tplId)
                        .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
                Vec3i tSize = tpl.getSize();
                h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                        tplId + " exceeds 48^3 limit: " + tSize);
                BlockPos tileAbs = absBase.offset(tx * 32, 0, tz * 32);
                h.assertTrue(tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, Block.UPDATE_CLIENTS),
                        "Failed to place tile " + tplId);
            }

            int containers = 0;
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 27, 63))) {
                BlockState st = level.getBlockState(p);
                h.assertFalse(st.is(Blocks.JIGSAW), "Unreplaced minecraft:jigsaw block at " + p);
                if (KeycardGameTests.isContainer(st)) {
                    containers++;
                }
            }
            h.assertTrue(containers == 47,
                    "Expected 47 containers in general_hospital " + variant + ", found " + containers);

            for (BlockPos ambLocal : List.of(gp(12, 1, 52), gp(49, 1, 52))) {
                BlockPos ambAbs = absBase.offset(ambLocal);
                h.assertTrue(MedicalBlocks.AMBULANCE.get().isWhole(level, ambAbs, level.getBlockState(ambAbs)),
                        "Expected whole 30-cell ambulance at " + ambLocal);
            }

            // All 4 vaults stay sealed in both intact & ruined runs
            StructureTestHelper.assertLockedRoomSealed(h, relBase, HOSPITAL_SIZE, gp(44, -4, 13));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, HOSPITAL_SIZE, gp(12, 2, 11));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, HOSPITAL_SIZE, gp(12, 8, 21));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, HOSPITAL_SIZE, gp(44, 14, 13));

            if (!ruined) {
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(41, -4, 13), gp(42, -3, 12),
                        FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, null);
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(15, 2, 11), gp(14, 3, 10),
                        FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(15, 8, 21), gp(14, 9, 20),
                        FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                        true, gp(16, 9, 20));
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(41, 14, 13), gp(42, 15, 12),
                        FacilityItems.BASE_BLUE_KEYCARD.get(), FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(),
                        true, gp(40, 15, 14));

                StructureTestHelper.assertReachable(h, relBase, HOSPITAL_SIZE, gp(28, 1, 58), List.of(
                        gp(28, 2, 37), gp(14, 2, 37), gp(44, 2, 37), gp(52, 2, 16), gp(18, 2, 11),
                        gp(12, -4, 15), gp(38, -4, 13),
                        gp(22, 8, 38), gp(19, 8, 12), gp(52, 8, 38), gp(18, 8, 21),
                        gp(12, 14, 36), gp(50, 14, 20), gp(38, 14, 13), gp(44, 19, 24)
                ));
            }
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 27, 63))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
