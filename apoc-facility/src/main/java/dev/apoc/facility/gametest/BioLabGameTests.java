package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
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
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@code bio_lab} (T4, 64x46x64, 9 Jigsaw pieces) woodland and desert structures:
 * intact & ruined Jigsaw assembly, Surface->B1->B2 traversal, airlock door, radiation source, 4 vaults, and 36 containers.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class BioLabGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    private static final Vec3i LAB_SIZE = new Vec3i(64, 46, 64);
    private static final List<int[]> TILE_GRID = List.of(
            new int[]{0, 2, 0},
            new int[]{0, 1, 0}, new int[]{1, 1, 0}, new int[]{0, 1, 1}, new int[]{1, 1, 1},
            new int[]{0, 0, 0}, new int[]{1, 0, 0}, new int[]{0, 0, 1}, new int[]{1, 0, 1}
    );

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void bioLabWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "bio_lab", Blocks.GRASS_BLOCK,
                new BlockPos(3300, 64, 3000), 360, false);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void bioLabDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "bio_lab_desert", Blocks.SAND,
                new BlockPos(3460, 64, 3000), 380, false);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void bioLabRuinedValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "bio_lab", Blocks.GRASS_BLOCK,
                new BlockPos(3300, 64, 3160), 400, true);
        h.succeed();
    }

    /** Surface tile_0_2_0 carries the outdoor 50% boss spawn marker for Andrei in both variants and intact/ruined pools. */
    @GameTest(template = AREA, batch = BATCH)
    public static void bioLabHasOutdoorAndreiMarker(GameTestHelper h) {
        var lists = h.getLevel().registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST);
        for (String list : List.of("bio_lab/tile_0_2_0", "bio_lab/tile_0_2_0_ruined")) {
            List<StructureProcessor> procs = lists.getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, ApocFacility.id(list))).value().list();
            var markers = procs.stream()
                    .filter(dev.apoc.facility.worldgen.OtherModsProcessor.class::isInstance)
                    .flatMap(p -> ((dev.apoc.facility.worldgen.OtherModsProcessor) p).swaps().stream())
                    .filter(s -> s.state().getString("Name").equals("apoc_raid:spawn_marker"))
                    .toList();
            var bosses = markers.stream()
                    .filter(s -> s.nbt().isPresent() && s.nbt().get().getString("pool").equals("apoc_mobs:bosses/andrei"))
                    .toList();
            h.assertTrue(bosses.size() == 1, list + " has Andrei markers: " + bosses);
            var nbt = bosses.getFirst().nbt().orElseThrow();
            h.assertTrue(nbt.getInt("count") == 1 && nbt.getFloat("chance") == 0.5F && nbt.getInt("reach") == 96,
                    list + " Andrei nbt: " + nbt);
            BlockPos at = bosses.getFirst().at();
            for (String variant : List.of("woodland", "desert")) {
                StructureTemplate tpl = h.getLevel().getStructureManager().get(ApocFacility.id("bio_lab/" + variant + "/tile_0_2_0")).orElseThrow();
                h.assertTrue(tpl.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.AIR).stream()
                        .anyMatch(b -> b.pos().equals(at)), variant + " bio_lab tile_0_2_0 not air at " + at);
                h.assertTrue(tpl.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), CommercialBlocks.ASPHALT_ROAD.get()).stream()
                        .anyMatch(b -> b.pos().equals(at.below())), variant + " bio_lab tile_0_2_0 missing floor under " + at);
            }
        }
        h.succeed();
    }

    private static BlockPos gp(int gx, int gy, int gz) {
        return new BlockPos(gx, gy + 33, gz);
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
                        ApocFacility.id("bio_lab/" + variant + poolSub)));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos jigsawStart = new BlockPos(chunkSeedOffset * 16, 80, chunkSeedOffset * 16);
        Structure.GenerationContext genCtx = new Structure.GenerationContext(
                level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(),
                level.getSeed(), new ChunkPos(jigsawStart), level, biome -> true);
        Structure.GenerationStub stub = JigsawPlacement.addPieces(
                genCtx, startPool, Optional.of(ApocFacility.id("biolab_anchor")),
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
                    level.setBlock(absBase.offset(x, 33, z), groundFill.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = 0; y < 46; y++) {
                        if (y != 33) {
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
                int tx = t[0], ty = t[1], tz = t[2];
                ResourceLocation tplId = ApocFacility.id("bio_lab/" + variant + "/tile_" + tx + "_" + ty + "_" + tz);
                StructureTemplate tpl = level.getStructureManager().get(tplId)
                        .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
                Vec3i tSize = tpl.getSize();
                h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                        tplId + " exceeds 48^3 limit: " + tSize);
                int lyOffset = ty == 2 ? 31 : (ty == 1 ? 16 : 0);
                BlockPos tileAbs = absBase.offset(tx * 32, lyOffset, tz * 32);
                h.assertTrue(tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, Block.UPDATE_CLIENTS),
                        "Failed to place tile " + tplId);
            }

            int containers = 0;
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 45, 63))) {
                BlockState st = level.getBlockState(p);
                h.assertFalse(st.is(Blocks.JIGSAW), "Unreplaced minecraft:jigsaw block at " + p);
                if (KeycardGameTests.isContainer(st)) {
                    containers++;
                }
            }
            h.assertTrue(containers == 36,
                    "Expected 36 containers in bio_lab " + variant + ", found " + containers);

            BlockPos ambAbs = absBase.offset(gp(28, 1, 26));
            h.assertTrue(MedicalBlocks.AMBULANCE.get().isWhole(level, ambAbs, level.getBlockState(ambAbs)),
                    "Expected whole 30-cell ambulance in bio_lab " + variant);

            BlockState airlockState = level.getBlockState(absBase.offset(gp(19, 2, 15)));
            h.assertTrue(airlockState.is(MedicalBlocks.CLEANROOM_AIRLOCK_DOOR.get()),
                    "Expected cleanroom_airlock_door at surface stairwell entry");
            h.assertFalse(airlockState.getValue(BulkheadDoorBlock.OPEN),
                    "Cleanroom airlock door must be stored closed");

            BlockPos radAbs = absBase.offset(gp(13, -28, 49));
            h.assertTrue(level.getBlockEntity(radAbs) instanceof RadiationSourceBlockEntity rad
                    && rad.saveWithoutMetadata(level.registryAccess()).getDouble("radius") == 10.0,
                    "Expected B2 Vault #4 RadiationSourceBlockEntity with radius 10 at (13, -28, 49)");

            // All 4 vaults stay sealed in both intact & ruined runs
            StructureTestHelper.assertLockedRoomSealed(h, relBase, LAB_SIZE, gp(46, -10, 11));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, LAB_SIZE, gp(46, -10, 45));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, LAB_SIZE, gp(46, -26, 12));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, LAB_SIZE, gp(13, -26, 48));

            if (!ruined) {
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(46, -10, 14), gp(45, -9, 13),
                        FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(46, -10, 43), gp(45, -9, 44),
                        FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                        true, gp(47, -9, 42));
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(46, -26, 15), gp(45, -25, 14),
                        FacilityItems.BUNKER_RED_KEYCARD.get(), FacilityItems.BASE_BLUE_KEYCARD.get(),
                        true, gp(47, -25, 16));
                StructureTestHelper.assertLockedDoorAndExitWork(
                        h, relBase, gp(17, -26, 49), gp(16, -25, 48),
                        FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get(), FacilityItems.BUNKER_RED_KEYCARD.get(),
                        true, gp(18, -25, 50));

                StructureTestHelper.assertReachable(h, relBase, LAB_SIZE, gp(13, 1, 27), List.of(
                        gp(11, 2, 13), gp(21, -10, 27), gp(16, -10, 24), gp(18, -10, 40),
                        gp(12, -10, 48), gp(48, -10, 24), gp(48, -10, 36), gp(46, -10, 41), gp(46, -10, 15),
                        gp(26, -26, 44), gp(40, -26, 44), gp(44, -21, 44), gp(48, -26, 22), gp(23, -26, 48)
                ));
            }
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(63, 45, 63))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
