package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.MilitaryBlocks;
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
import net.minecraft.world.level.block.StairBlock;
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
 * Validates {@code military_base} woodland and desert multi-tile (11-piece) Jigsaw assembly, worldgen,
 * ground blast-walled rooms, underground 2-layer blast monolith, key + keycard doors, weapons, and routes.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MilitaryBaseGameTests {
    private static final Vec3i BASE_SIZE = new Vec3i(96, 48, 96);
    private static final List<int[]> TILE_GRID = List.of(
            new int[]{0, 1, 0}, new int[]{1, 1, 0}, new int[]{2, 1, 0},
            new int[]{0, 1, 1}, new int[]{1, 1, 1}, new int[]{2, 1, 1},
            new int[]{0, 1, 2}, new int[]{1, 1, 2}, new int[]{2, 1, 2},
            new int[]{1, 0, 1}, new int[]{2, 0, 1}
    );

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void militaryBaseWoodlandValidates(GameTestHelper h) {
        validateVariant(
                h,
                "woodland",
                "military_base",
                Blocks.GRASS_BLOCK,
                MilitaryBlocks.CAMOUFLAGE_NET.get(),
                new BlockPos(2000, 64, 2000),
                200);
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void militaryBaseDesertValidates(GameTestHelper h) {
        validateVariant(
                h,
                "desert",
                "military_base_desert",
                Blocks.SAND,
                MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get(),
                new BlockPos(2160, 64, 2000),
                220);
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 16, gz);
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
        // 1. Verify vanilla Jigsaw placement at Overworld elevation (Y=80, above -64 bedrock) generates ALL 11 pieces
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        Holder<StructureTemplatePool> startPool = level.registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ApocFacility.id("military_base/" + variant + "/start")));
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(),
                generator,
                generator.getBiomeSource(),
                level.getChunkSource().randomState(),
                level.getStructureManager(),
                level.getSeed(),
                new ChunkPos(jigsawStart),
                level,
                biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx,
                startPool,
                Optional.of(ApocFacility.id("base_anchor")),
                6,
                jigsawStart,
                false,
                Optional.empty(),
                116,
                PoolAliasLookup.EMPTY,
                DimensionPadding.ZERO,
                LiquidSettings.APPLY_WATERLOGGING).orElseThrow(() -> new AssertionError("JigsawPlacement returned empty for " + structureName));
        StructurePiecesBuilder piecesBuilder = stub.getPiecesBuilder();
        var builtPieces = piecesBuilder.build();
        h.assertTrue(
                builtPieces.pieces().size() == TILE_GRID.size(),
                "Expected " + TILE_GRID.size() + " Jigsaw pieces for " + structureName + ", got " + builtPieces.pieces().size());

        // 2. Assemble all 11 tiles at isolated far coordinates, validate thoroughly, then clean up
        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        for (int cx = (absBase.getX() >> 4); cx <= ((absBase.getX() + 96) >> 4); cx++) {
            for (int cz = (absBase.getZ() >> 4); cz <= ((absBase.getZ() + 96) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }

        try {
            // Pre-seed ground plane at gy=0 (ly=16) and clear envelope
            for (int z = 0; z < 96; z++) {
                for (int x = 0; x < 96; x++) {
                    level.setBlock(absBase.offset(x, 16, z), groundFill.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = 0; y < 48; y++) {
                        if (y != 16) {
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
                ResourceLocation tplId = ApocFacility.id(
                        "military_base/" + variant + "/tile_" + tx + "_" + ty + "_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(tplId)
                        .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
                Vec3i tSize = tpl.getSize();
                h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                        tplId + " exceeds 48^3 limit: " + tSize);
                int lyOffset = ty == 1 ? 12 : 0; // Y=-4 -> ly=12; Y=-16 -> ly=0
                BlockPos tileAbs = absBase.offset(tx * 32, lyOffset, tz * 32);
                h.assertTrue(
                        tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, Block.UPDATE_CLIENTS),
                        "Failed to place tile " + tplId);
            }

            // Assert zero leftover minecraft:jigsaw blocks after replacement
            for (int y = 0; y < BASE_SIZE.getY(); y++) {
                for (int z = 0; z < BASE_SIZE.getZ(); z++) {
                    for (int x = 0; x < BASE_SIZE.getX(); x++) {
                        h.assertFalse(
                                level.getBlockState(absBase.offset(x, y, z)).is(Blocks.JIGSAW),
                                "Unreplaced minecraft:jigsaw block at " + x + "," + y + "," + z);
                    }
                }
            }

            // Key landmarks, fixed weapons, mortars (open sky), ground blast bunker, and underground monolith
            h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), relBase.offset(gp(9, 8, 13)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), relBase.offset(gp(86, 8, 13)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), relBase.offset(gp(47, 7, 11)));
            h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), relBase.offset(gp(9, 8, 88)));
            h.assertBlockPresent(MilitaryBlocks.GRENADE_LAUNCHER.get(), relBase.offset(gp(45, 7, 11)));
            h.assertBlockPresent(MilitaryBlocks.RECOILLESS_RIFLE.get(), relBase.offset(gp(48, 7, 49)));
            h.assertBlockPresent(MilitaryBlocks.MORTAR.get(), relBase.offset(gp(75, 1, 55)));
            h.assertBlockPresent(MilitaryBlocks.MORTAR.get(), relBase.offset(gp(79, 1, 58)));
            h.assertBlockPresent(MilitaryBlocks.SEARCHLIGHT.get(), relBase.offset(gp(49, 7, 11)));
            h.assertBlockPresent(MilitaryBlocks.AUTO_TURRET.get(), relBase.offset(gp(43, 1, 47)));
            h.assertBlockPresent(expectedCamo, relBase.offset(gp(47, 10, 12)));
            h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), relBase.offset(gp(76, 4, 32)));
            h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), relBase.offset(gp(62, -9, 37)));
            h.assertBlockPresent(FacilityBlocks.VAULT_STEEL_DOOR.get(), relBase.offset(gp(69, 2, 79)));
            h.assertBlockPresent(FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), relBase.offset(gp(47, -12, 54)));
            h.assertBlockPresent(MilitaryBlocks.MAGITECH_CONDUIT.get(), relBase.offset(gp(55, -12, 44)));

            var f1Stair = level.getBlockState(absBase.offset(gp(40, -3, 61)));
            h.assertTrue(f1Stair.getValue(StairBlock.FACING) == Direction.NORTH,
                    "Underground stairwell Flight 1 at (40,-3,61) must face NORTH: " + f1Stair);
            var f2Stair = level.getBlockState(absBase.offset(gp(47, -11, 58)));
            h.assertTrue(f2Stair.getValue(StairBlock.FACING) == Direction.SOUTH,
                    "Underground stairwell Flight 2 at (47,-11,58) must face SOUTH: " + f2Stair);
            var bedHead = level.getBlockState(absBase.offset(gp(82, 1, 24)));
            var bedFoot = level.getBlockState(absBase.offset(gp(81, 1, 24)));
            h.assertTrue(bedHead.is(MilitaryBlocks.MILITARY_HOSPITAL_BED_HEAD.get())
                    && bedHead.getValue(HorizontalPropBlock.FACING) == Direction.EAST
                    && bedFoot.is(MilitaryBlocks.MILITARY_HOSPITAL_BED_FOOT.get())
                    && bedFoot.getValue(HorizontalPropBlock.FACING) == Direction.EAST,
                    "Infirmary hospital bed pair at (81..82,1,24) must both face EAST: head=" + bedHead + " foot=" + bedFoot);

            // Hermetic 2-layer seals: 5 surface vaults + entire underground blast monolith
            for (BlockPos seed : List.of(
                    gp(18, 2, 49), gp(18, 2, 75), gp(77, 2, 41), gp(74, 2, 70), gp(74, 2, 79), gp(50, -12, 43))) {
                StructureTestHelper.assertLockedRoomSealed(h, relBase, BASE_SIZE, seed);
            }

            // Full walkability from North highway across courtyard, towers, mortar pit, ground doors & underground stairwell
            StructureTestHelper.assertReachable(h, relBase, BASE_SIZE, gp(51, 1, 1), List.of(
                    gp(48, 1, 29), gp(55, 1, 27), gp(10, 8, 14), gp(85, 8, 14), gp(47, 7, 12), gp(10, 8, 87), gp(85, 8, 86),
                    gp(18, 1, 28), gp(21, 1, 38), gp(27, 2, 49), gp(18, 1, 62), gp(27, 2, 75), gp(78, 1, 28), gp(69, 2, 41),
                    gp(76, 1, 56), gp(67, 2, 70), gp(67, 2, 79), gp(48, 1, 54), gp(55, 7, 62), gp(47, -12, 56)
            ));

            // Key + Keycard doors & emergency exit buttons
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(25, 2, 49), gp(24, 3, 48),
                    FacilityItems.MILITARY_GREEN_KEYCARD.get(), FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), true, gp(27, 3, 48));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(25, 2, 75), gp(24, 3, 74),
                    FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(71, 2, 41), gp(72, 3, 40),
                    FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, gp(69, 3, 40));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(69, 2, 70), gp(70, 3, 69),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(69, 2, 79), gp(70, 3, 78),
                    FacilityItems.ARMORY_KEY.get(), FacilityItems.STOREROOM_KEY.get(), false, BlockPos.ZERO);
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, gp(47, -12, 54), gp(46, -11, 53),
                    FacilityItems.BASE_BLUE_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, gp(46, -11, 56));
        } finally {
            for (int y = 0; y < 48; y++) {
                for (int z = 0; z < 96; z++) {
                    for (int x = 0; x < 96; x++) {
                        level.setBlock(absBase.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }
}
