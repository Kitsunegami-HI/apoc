package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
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
 * Validates Soviet-style 5-level {@code bunker} and {@code bunker_desert} (13 Jigsaw tiles across 4 vertical
 * tiers), {@link LevelGroundStructure} placement, {@link RuinProcessor} vault preservation, walkability across
 * Surface + B1-B5, heavy bulkhead doors, and all 4 key/keycard blast vaults.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class BunkerGameTests {
    private static final Vec3i BUNKER_SIZE = new Vec3i(64, 59, 64);
    private static final List<int[]> TILE_GRID = List.of(
            new int[]{0, 3, 0},
            new int[]{0, 2, 0}, new int[]{1, 2, 0}, new int[]{0, 2, 1}, new int[]{1, 2, 1},
            new int[]{0, 1, 0}, new int[]{1, 1, 0}, new int[]{0, 1, 1}, new int[]{1, 1, 1},
            new int[]{0, 0, 0}, new int[]{1, 0, 0}, new int[]{0, 0, 1}, new int[]{1, 0, 1}
    );

    @GameTest(template = "gametest/empty_48", batch = "structures", timeoutTicks = 400)
    public static void bunkerWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "bunker", Blocks.GRASS_BLOCK, MilitaryBlocks.CAMOUFLAGE_NET.get(),
                new BlockPos(2400, 50, 2400), 260);
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures", timeoutTicks = 400)
    public static void bunkerDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "bunker_desert", Blocks.SAND, MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get(),
                new BlockPos(2520, 50, 2400), 280);
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures", timeoutTicks = 400)
    public static void bunkerVaultsSurviveRuinProcessor(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) {
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_0_2_1", new BlockPos(14, 9, 20));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_0_1_1", new BlockPos(14, 10, 20));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_1_1_0", new BlockPos(12, 2, 13));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_1_0_1", new BlockPos(14, 3, 15));
        }
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 43, gz);
    }

    private static int tileFloorOffset(int ty) {
        return switch (ty) {
            case 3 -> 41; // Y=-2 -> ly=41
            case 2 -> 26; // Y=-17 -> ly=26
            case 1 -> 11; // Y=-32 -> ly=11
            default -> 0; // Y=-43 -> ly=0
        };
    }

    private static void validateVariant(
            GameTestHelper h,
            String variant,
            String structureName,
            Block groundFill,
            Block expectedCamo,
            BlockPos absBase,
            int chunkSeedOffset) {
        ResourceLocation structId = ApocFacility.id(structureName);
        StructureTestHelper.assertWorldgenRegistered(h, structId);

        ServerLevel level = h.getLevel();
        RegistryAccess registries = level.registryAccess();
        Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(structId);
        h.assertTrue(structure instanceof LevelGroundStructure, structureName + " must use apoc_facility:level_ground");

        // 1. Verify vanilla JigsawPlacement at Y=80 produces all 13 tiles
        ChunkGenerator flatGen = level.getChunkSource().getGenerator();
        Holder<StructureTemplatePool> startPool = registries.registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ApocFacility.id("bunker/" + variant + "/start")));
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                registries, flatGen, flatGen.getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id("bunker_anchor")), 7, jigsawStart,
                false, Optional.empty(), 116, PoolAliasLookup.EMPTY, DimensionPadding.ZERO, LiquidSettings.APPLY_WATERLOGGING)
                .orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + structureName));
        StructurePiecesBuilder piecesBuilder = stub.getPiecesBuilder();
        var built = piecesBuilder.build();
        h.assertTrue(built.pieces().size() == TILE_GRID.size(),
                "Expected " + TILE_GRID.size() + " Jigsaw pieces for " + structureName + ", got " + built.pieces().size());

        // 2. Full multi-tile assembly, seal, walkability, zero-HMG/mortar & lock tests
        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + 64) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + 64) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }

        try {
            for (int z = 0; z < 64; z++) {
                for (int x = 0; x < 64; x++) {
                    level.setBlock(absBase.offset(x, 43, z), groundFill.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = 0; y < 59; y++) {
                        if (y != 43) {
                            level.setBlock(absBase.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }

            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setKnownShape(true)
                    .addProcessor(JigsawReplacementProcessor.INSTANCE);
            for (int[] t : TILE_GRID) {
                int tx = t[0], ty = t[1], tz = t[2];
                ResourceLocation tplId = ApocFacility.id("bunker/" + variant + "/tile_" + tx + "_" + ty + "_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(tplId)
                        .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
                Vec3i tSize = tpl.getSize();
                h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                        tplId + " exceeds 48^3 limit: " + tSize);
                BlockPos tileAbs = absBase.offset(tx * 32, tileFloorOffset(ty), tz * 32);
                h.assertTrue(tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, Block.UPDATE_CLIENTS),
                        "Failed to place tile " + tplId);
            }

            for (int y = 0; y < BUNKER_SIZE.getY(); y++) {
                for (int z = 0; z < BUNKER_SIZE.getZ(); z++) {
                    for (int x = 0; x < BUNKER_SIZE.getX(); x++) {
                        BlockState st = level.getBlockState(absBase.offset(x, y, z));
                        h.assertFalse(st.is(Blocks.JIGSAW), "Unreplaced minecraft:jigsaw at " + x + "," + y + "," + z);
                        h.assertFalse(st.is(MilitaryBlocks.HEAVY_MACHINE_GUN.get()), "Unexpected HMG in bunker at " + x + "," + y + "," + z);
                        h.assertFalse(st.is(MilitaryBlocks.MORTAR.get()), "Unexpected Mortar in bunker at " + x + "," + y + "," + z);
                    }
                }
            }

            // Key multi-level Soviet bunker landmarks across Surface + B1-B5
            h.assertBlockPresent(expectedCamo, relBase.offset(gp(15, 10, 15)));
            h.assertBlockPresent(MilitaryBlocks.COMMS_ANTENNA.get(), relBase.offset(gp(21, 15, 20)));
            h.assertBlockPresent(MilitaryBlocks.BUNKER_DADO_CONCRETE.get(), relBase.offset(gp(12, 1, 8)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), relBase.offset(gp(15, 2, 7)));
            h.assertBlockPresent(MilitaryBlocks.HERMETIC_BLAST_DOOR.get(), relBase.offset(gp(15, 2, 13)));
            h.assertBlockPresent(MilitaryBlocks.BLAST_VENT_CLUSTER.get(), relBase.offset(gp(15, 4, 13)));
            h.assertBlockPresent(MilitaryBlocks.SOVIET_GAUGE_PANEL.get(), relBase.offset(gp(8, 2, 10)));
            h.assertBlockPresent(MilitaryBlocks.BUNKER_WALL_CLOCK.get(), relBase.offset(gp(14, 3, 12)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_BUNKER_DOOR.get(), relBase.offset(gp(12, 1, 10)));
            h.assertBlockPresent(MilitaryBlocks.RUSTED_IRON_GRATE.get(), relBase.offset(gp(25, -9, 20)));
            h.assertBlockPresent(MilitaryBlocks.BUNKER_WALL_PIPES.get(), relBase.offset(gp(12, -7, 31)));
            h.assertBlockPresent(MilitaryBlocks.BUNKER_CABLE_TRAY.get(), relBase.offset(gp(12, -6, 32)));
            h.assertBlockPresent(FacilityBlocks.ARMORY_GRATE_DOOR.get(), relBase.offset(gp(14, -8, 47)));
            h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), relBase.offset(gp(37, -19, 14)));
            h.assertBlockPresent(FacilityBlocks.VAULT_STEEL_DOOR.get(), relBase.offset(gp(14, -22, 47)));
            h.assertBlockPresent(MilitaryBlocks.TRAILER_GENERATOR.get(), relBase.offset(gp(7, -30, 36)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get(), relBase.offset(gp(24, -29, 47)));
            h.assertBlockPresent(FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), relBase.offset(gp(37, -30, 13)));
            h.assertBlockPresent(FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), relBase.offset(gp(38, -40, 47)));
            h.assertBlockPresent(MilitaryBlocks.MAGITECH_CONDUIT.get(), relBase.offset(gp(46, -39, 47)));

            // Interactive heavy bulkhead door right-click toggle check
            var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            h.useBlock(relBase.offset(gp(15, 2, 7)), player);
            h.assertTrue(level.getBlockState(absBase.offset(gp(15, 2, 7))).getValue(BulkheadDoorBlock.OPEN),
                    "Surface 3x3 heavy_bulkhead_door must open on right-click");
            h.useBlock(relBase.offset(gp(15, 2, 13)), player);
            h.assertTrue(level.getBlockState(absBase.offset(gp(15, 2, 13))).getValue(BulkheadDoorBlock.OPEN),
                    "Surface 2x3 hermetic_blast_door must open on right-click");

            var bedHead = level.getBlockState(absBase.offset(gp(35, -8, 13)));
            h.assertTrue(bedHead.is(MilitaryBlocks.MILITARY_HOSPITAL_BED_HEAD.get())
                    && bedHead.getValue(HorizontalPropBlock.FACING) == Direction.SOUTH,
                    "B1 triage hospital bed head at (35,-8,13) must face SOUTH: " + bedHead);
            var caseRight = level.getBlockState(absBase.offset(gp(11, -22, 53)));
            var caseLeft = level.getBlockState(absBase.offset(gp(12, -22, 53)));
            h.assertTrue(caseRight.is(MilitaryBlocks.WEAPON_CASE_RIGHT.get())
                    && caseRight.getValue(HorizontalPropBlock.FACING) == Direction.NORTH
                    && caseLeft.is(MilitaryBlocks.WEAPON_CASE_LEFT.get())
                    && caseLeft.getValue(HorizontalPropBlock.FACING) == Direction.NORTH,
                    "B3 armory weapon case pair at (11..12,-22,53) must align facing NORTH: right=" + caseRight + " left=" + caseLeft);

            // Hermetic 2-layer seals on all 4 vaults
            for (BlockPos seed : List.of(
                    gp(14, -8, 52), gp(14, -22, 52), gp(44, -30, 13), gp(46, -40, 47))) {
                StructureTestHelper.assertLockedRoomSealed(h, relBase, BUNKER_SIZE, seed);
            }

            // Deep radiation core under B5 containment vault floor: covers vault, zero leakage onto B4
            h.assertBlockPresent(FacilityBlocks.RADIATION_SOURCE.get(), relBase.offset(gp(46, -42, 47)));
            h.assertTrue(level.getBlockEntity(absBase.offset(gp(46, -42, 47))).saveWithoutMetadata(registries).getDouble("radius") == 11,
                    "The radiation does not reach as far as the deepest vault does");

            // Walkability from surface entrance across all 5 stairs down through B1..B5 & all 4 locked entrances
            StructureTestHelper.assertReachable(h, relBase, BUNKER_SIZE, gp(15, 1, 2), List.of(
                    gp(15, 1, 10), gp(10, 1, 10), gp(21, 1, 10),
                    gp(16, -8, 27), gp(9, -8, 20), gp(26, -8, 22), gp(38, -8, 17), gp(50, -8, 18), gp(45, -8, 42), gp(14, -8, 44),
                    gp(14, -15, 40), gp(44, -15, 39), gp(44, -15, 23), gp(44, -15, 10), gp(11, -15, 10),
                    gp(24, -22, 18), gp(38, -22, 16), gp(51, -22, 42), gp(14, -22, 44),
                    gp(15, -30, 44), gp(48, -30, 39), gp(35, -30, 13),
                    gp(22, -40, 39), gp(44, -40, 18), gp(11, -40, 53), gp(35, -40, 47)
            ));

            // Key + Keycard doors & exit buttons
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(14, -8, 47), gp(13, -7, 48),
                    FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(14, -22, 47), gp(13, -21, 48),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(37, -30, 13), gp(38, -29, 12),
                    FacilityItems.BUNKER_RED_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, gp(35, -29, 12));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(38, -40, 47), gp(39, -39, 46),
                    FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get(), true, gp(36, -39, 46));
        } finally {
            for (int y = 0; y < 59; y++) {
                for (int z = 0; z < 64; z++) {
                    for (int x = 0; x < 64; x++) {
                        level.setBlock(absBase.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static void assertVaultTilePreserved(GameTestHelper h, String templatePath, BlockPos inVault) {
        ServerLevel level = h.getLevel();
        StructureTemplate tpl = level.getStructureManager().get(ApocFacility.id(templatePath))
                .orElseThrow(() -> new AssertionError("Missing vault tile: " + templatePath));
        Vec3i sz = tpl.getSize();
        BlockPos absOrigin = h.absolutePos(new BlockPos(0, 1, 0));
        try {
            Map<BlockPos, BlockState> intact = placeSingleTile(level, tpl, sz, absOrigin,
                    new StructurePlaceSettings().setKnownShape(true).addProcessor(JigsawReplacementProcessor.INSTANCE));
            Map<BlockPos, BlockState> ruined = placeSingleTile(level, tpl, sz, absOrigin,
                    new StructurePlaceSettings().setKnownShape(true)
                            .addProcessor(JigsawReplacementProcessor.INSTANCE)
                            .addProcessor(new RuinProcessor(3)));

            Set<BlockPos> vault = new HashSet<>(Set.of(inVault));
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(vault);
            while (!todo.isEmpty()) {
                BlockPos cur = todo.remove();
                for (Direction d : Direction.values()) {
                    BlockPos nxt = cur.relative(d);
                    BlockState st = intact.get(nxt);
                    h.assertTrue(st != null, "Vault flood escaped tile " + templatePath + " at " + cur);
                    if (st.getDestroySpeed(level, BlockPos.ZERO) >= 0f && vault.add(nxt)) {
                        todo.add(nxt);
                    }
                }
            }
            for (BlockPos p : vault) {
                h.assertTrue(ruined.get(p) == intact.get(p),
                        templatePath + " ruined vault cell " + p + ": was " + intact.get(p) + " got " + ruined.get(p));
            }
        } finally {
            for (int y = 0; y < sz.getY(); y++) {
                for (int z = 0; z < sz.getZ(); z++) {
                    for (int x = 0; x < sz.getX(); x++) {
                        level.setBlock(absOrigin.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static Map<BlockPos, BlockState> placeSingleTile(
            ServerLevel level, StructureTemplate tpl, Vec3i sz, BlockPos absOrigin, StructurePlaceSettings settings) {
        for (int y = 0; y < sz.getY(); y++) {
            for (int z = 0; z < sz.getZ(); z++) {
                for (int x = 0; x < sz.getX(); x++) {
                    level.setBlock(absOrigin.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        tpl.placeInWorld(level, absOrigin, absOrigin, settings, RandomSource.create(1), Block.UPDATE_CLIENTS);
        Map<BlockPos, BlockState> snap = new HashMap<>();
        for (int y = 0; y < sz.getY(); y++) {
            for (int z = 0; z < sz.getZ(); z++) {
                for (int x = 0; x < sz.getX(); x++) {
                    snap.put(new BlockPos(x, y, z), level.getBlockState(absOrigin.offset(x, y, z)));
                }
            }
        }
        return snap;
    }
}
