package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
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
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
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
 * Validates Soviet-style multi-level {@code bunker} and {@code bunker_desert} (13 Jigsaw tiles across 4 vertical
 * tiers), {@link LevelGroundStructure} placement, {@link RuinProcessor} vault preservation, walkability, and all
 * 4 key/keycard blast vaults.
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
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_0_2_1", new BlockPos(15, 3, 20));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_0_1_1", new BlockPos(15, 3, 20));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_1_0_0", new BlockPos(10, 3, 16));
            assertVaultTilePreserved(h, "bunker/" + variant + "/tile_1_0_1", new BlockPos(10, 3, 15));
        }
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 43, gz);
    }

    private static int tileFloorOffset(int ty) {
        return switch (ty) {
            case 3 -> 32; // Y=-11 -> ly=32
            case 2 -> 22; // Y=-21 -> ly=22
            case 1 -> 12; // Y=-31 -> ly=12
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
        StructureTestHelper.assertWorldgenRegistered(h, structId, ApocFacility.id("bunker"));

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

        // 2. Verify real Overworld LevelGroundStructure finds valid dry level sites with all 13 tiles
        ChunkGenerator land = registries.registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        RandomState random = RandomState.create(
                ((NoiseBasedChunkGenerator) land).generatorSettings().value(),
                registries.lookupOrThrow(Registries.NOISE), 7);
        int stand = 0;
        for (int x = -40; x <= 40; x += 20) {
            for (int z = -40; z <= 40; z += 20) {
                StructureStart start = structure.generate(registries, land, land.getBiomeSource(), random,
                        level.getStructureManager(), 7, new ChunkPos(x, z), 0, heights, biome -> true);
                if (!start.isValid()) continue;
                stand++;
                h.assertTrue(start.getPieces().size() == TILE_GRID.size(),
                        "Worldgen Start for " + structureName + " produced " + start.getPieces().size() + " pieces");
                BoundingBox box = start.getBoundingBox();
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int bx : new int[]{box.minX(), box.maxX()}) {
                    for (int bz : new int[]{box.minZ(), box.maxZ()}) {
                        int top = land.getBaseHeight(bx, bz, Heightmap.Types.WORLD_SURFACE_WG, heights, random);
                        low = Math.min(low, top);
                        high = Math.max(high, top);
                        h.assertTrue(land.getBaseHeight(bx, bz, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) == top,
                                structureName + " placed in water: " + box);
                    }
                }
                h.assertTrue(high - low <= 9, structureName + " slope exceeded 9: " + low + ".." + high);
            }
        }
        h.assertTrue(stand > 0, "LevelGroundStructure found zero Overworld placements for " + structureName);

        // 3. Full multi-tile assembly, seal, walkability, zero-HMG/mortar & lock tests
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

            // Key multi-level landmarks
            h.assertBlockPresent(expectedCamo, relBase.offset(gp(15, 10, 15)));
            h.assertBlockPresent(MilitaryBlocks.COMMS_ANTENNA.get(), relBase.offset(gp(21, 15, 20)));
            h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), relBase.offset(gp(54, -14, 16)));
            h.assertBlockPresent(FacilityBlocks.ARMORY_GRATE_DOOR.get(), relBase.offset(gp(15, -18, 48)));
            h.assertBlockPresent(MilitaryBlocks.TRAILER_GENERATOR.get(), relBase.offset(gp(36, -28, 52)));
            h.assertBlockPresent(MilitaryBlocks.INDUSTRIAL_SHELF.get(), relBase.offset(gp(40, -28, 12)));
            h.assertBlockPresent(FacilityBlocks.VAULT_STEEL_DOOR.get(), relBase.offset(gp(15, -28, 48)));
            h.assertBlockPresent(FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), relBase.offset(gp(35, -40, 16)));
            h.assertBlockPresent(FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), relBase.offset(gp(35, -40, 47)));
            h.assertBlockPresent(MilitaryBlocks.MAGITECH_CONDUIT.get(), relBase.offset(gp(48, -39, 47)));

            // Hermetic 2-layer seals on all 4 vaults
            for (BlockPos seed : List.of(
                    gp(15, -18, 52), gp(15, -28, 52), gp(42, -40, 16), gp(42, -40, 47))) {
                StructureTestHelper.assertLockedRoomSealed(h, relBase, BUNKER_SIZE, seed);
            }

            // Walkability from surface entrance across all 3 stairs down to B1, B2, B3 rooms & all 4 locked entrances
            StructureTestHelper.assertReachable(h, relBase, BUNKER_SIZE, gp(15, 1, 1), List.of(
                    gp(15, 1, 8), gp(26, -18, 13), gp(6, -18, 22), gp(25, -18, 7), gp(38, -18, 8),
                    gp(53, -18, 16), gp(15, -18, 40), gp(15, -18, 47), gp(40, -18, 53),
                    gp(46, -28, 36), gp(42, -28, 52), gp(46, -28, 16), gp(15, -28, 40),
                    gp(15, -28, 47), gp(12, -28, 8),
                    gp(24, -40, 16), gp(32, -40, 15), gp(33, -40, 16),
                    gp(25, -40, 46), gp(32, -40, 46), gp(33, -40, 47)
            ));

            // Key + Keycard doors & exit buttons
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(15, -18, 48), gp(14, -17, 49),
                    FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(15, -28, 48), gp(14, -27, 49),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(35, -40, 16), gp(36, -39, 15),
                    FacilityItems.BUNKER_RED_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, gp(33, -39, 15));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(35, -40, 47), gp(36, -39, 46),
                    FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get(), true, gp(33, -39, 46));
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
