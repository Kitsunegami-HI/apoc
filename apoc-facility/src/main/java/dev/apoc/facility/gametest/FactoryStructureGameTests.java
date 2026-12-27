package dev.apoc.facility.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.gas.ToxicGasSourceBlockEntity;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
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
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates the four intact-weathered T1-T4 factory facilities: {@code town_workshop} (T1),
 * {@code relay_substation} (T2), {@code assembly_plant} (T3), and {@code chemical_plant} (T4),
 * including worldgen registration, locked vault seals/doors, reachability, processor swaps,
 * and persistent toxic-gas / radiation hazard placement and occlusion.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class FactoryStructureGameTests {
    private static final String EMPTY = "gametest/empty", AREA = "gametest/empty_48", BATCH = "factory";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final List<String> FACTORY_STRUCTURES = List.of(
            "town_workshop", "relay_substation", "assembly_plant", "chemical_plant");

    private FactoryStructureGameTests() {}

    /** All four factory facilities live in {@code apoc_facility:military}, omit desert/ruin variants, and reserve room for T4. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void factoryStructuresRegisteredWithoutDesertOrRuins(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        var structures = registries.registryOrThrow(Registries.STRUCTURE);
        var pools = registries.registryOrThrow(Registries.TEMPLATE_POOL);
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);

        for (String name : FACTORY_STRUCTURES) {
            StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(name), ApocFacility.id("military"));
            Structure s = structures.get(ApocFacility.id(name));
            h.assertTrue(s instanceof LevelGroundStructure, name + " is not a LevelGroundStructure");
            h.assertFalse(structures.containsKey(ApocFacility.id(name + "_desert")),
                    name + " must not have a desert variant");
            h.assertTrue(pools.keySet().stream().noneMatch(id ->
                    id.getNamespace().equals(ApocFacility.MODID) && id.getPath().startsWith(name + "/ruined")),
                    name + " must not register ruined template pools");

            JsonObject encoded = LevelGroundStructure.CODEC.codec().encodeStart(ops, (LevelGroundStructure) s)
                    .getOrThrow().getAsJsonObject();
            h.assertFalse(encoded.has("pool_aliases"), name + " must not define pool_aliases");
            if (name.equals("chemical_plant")) {
                LevelGroundStructure.Room room = ((LevelGroundStructure) s).room()
                        .orElseThrow(() -> new AssertionError("chemical_plant must declare room"));
                h.assertTrue(room.set().equals(ApocFacility.id("military")) && room.reach() == 48,
                        "chemical_plant room mismatch: " + room);
                h.assertTrue(encoded.has("earthwork"), "chemical_plant must declare earthwork");
            }
        }
        assertProcessorCounts(h, List.of("town_workshop"), 2, 0, 0);
        assertProcessorCounts(h, List.of("relay_substation"), 3, 0, 0);
        assertProcessorCounts(h, tileProcessorPaths("assembly_plant", 2, 2), 6, 1, 0);
        assertProcessorCounts(h, tileProcessorPaths("chemical_plant", 4, 4), 24, 0, 1);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void townWorkshopValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("town_workshop/main"), relOrigin, Blocks.GRASS_BLOCK);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int[] counts = scanBlocks(level, absOrigin, size);
        h.assertTrue(counts[0] == 12, "town_workshop expected 12 containers, got " + counts[0]);
        h.assertTrue(counts[1] == 0, "town_workshop expected 0 security doors, got " + counts[1]);
        h.assertTrue(counts[2] == 0, "town_workshop had leftover jigsaw blocks: " + counts[2]);

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(18, 1, 26), List.of(
                new BlockPos(18, 1, 17),
                new BlockPos(10, 1, 16),
                new BlockPos(13, 1, 10),
                new BlockPos(26, 1, 13),
                new BlockPos(20, 1, 4)));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void relaySubstationValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("relay_substation/main"), relOrigin, Blocks.GRASS_BLOCK);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int[] counts = scanBlocks(level, absOrigin, size);
        h.assertTrue(counts[0] == 20, "relay_substation expected 20 containers, got " + counts[0]);
        h.assertTrue(counts[1] == 1, "relay_substation expected 1 security door, got " + counts[1]);
        h.assertTrue(counts[2] == 0, "relay_substation had leftover jigsaw blocks: " + counts[2]);

        // Y_MIN = -2 => NBT y = global y + 2
        StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(30, 3, 12));
        StructureTestHelper.assertLockedDoorAndExitWork(
                h, relOrigin, new BlockPos(30, 3, 15), new BlockPos(29, 4, 13),
                FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(22, 3, 35), List.of(
                new BlockPos(22, 3, 28),
                new BlockPos(11, 3, 24),
                new BlockPos(30, 3, 16),
                new BlockPos(34, 3, 19),
                new BlockPos(34, 8, 17),
                new BlockPos(31, 8, 12)));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void assemblyPlantValidates(GameTestHelper h) {
        assertJigsawCount(h, "assembly_plant/start", "assembly_plant_anchor", 4, 96, 4, 21);

        ServerLevel level = h.getLevel();
        BlockPos absBase = new BlockPos(6000, -50, 5000);
        Vec3i size = new Vec3i(64, 24, 64);
        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        preloadChunks(level, absBase, size);
        try {
            clearArea(level, absBase, size);
            placeTiles(h, "assembly_plant", 2, 2, 32, absBase);

            int[] counts = scanBlocks(level, absBase, size);
            h.assertTrue(counts[0] == 46, "assembly_plant expected 46 containers, got " + counts[0]);
            h.assertTrue(counts[1] == 1, "assembly_plant expected 1 security door, got " + counts[1]);
            h.assertTrue(counts[2] == 0, "assembly_plant had leftover jigsaw blocks: " + counts[2]);

            // Y_MIN = -2 => NBT y = global y + 2
            StructureTestHelper.assertLockedRoomSealed(h, relBase, size, new BlockPos(40, 9, 10));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, new BlockPos(46, 9, 11), new BlockPos(44, 10, 12),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(47, 10, 10));

            openHandDoors(level, absBase, size);
            StructureTestHelper.assertReachable(h, relBase, size, new BlockPos(33, 3, 57), List.of(
                    new BlockPos(33, 3, 46),
                    new BlockPos(30, 3, 37),
                    new BlockPos(33, 3, 25),
                    new BlockPos(49, 3, 30),
                    new BlockPos(35, 3, 11),
                    new BlockPos(49, 9, 12),
                    new BlockPos(47, 9, 11),
                    new BlockPos(25, 9, 11),
                    new BlockPos(12, 3, 35),
                    new BlockPos(12, 3, 17),
                    new BlockPos(12, 9, 27),
                    new BlockPos(12, 9, 15)));
        } finally {
            clearArea(level, absBase, size);
        }
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void chemicalPlantValidatesAndGasOccludes(GameTestHelper h) {
        assertJigsawCount(h, "chemical_plant/start", "chemical_plant_anchor", 7, 116, 16, 22);

        ServerLevel level = h.getLevel();
        BlockPos absBase = new BlockPos(6200, -50, 6200);
        Vec3i size = new Vec3i(128, 44, 128);
        BlockPos relBase = absBase.subtract(h.absolutePos(BlockPos.ZERO));
        preloadChunks(level, absBase, size);
        Villager inPit = null, aboveGas = null, onCatwalk = null, inVault4 = null;
        try {
            clearArea(level, absBase, size);
            placeTiles(h, "chemical_plant", 4, 4, 32, absBase);

            int[] counts = scanBlocks(level, absBase, size);
            h.assertTrue(counts[0] == 128, "chemical_plant expected 128 containers, got " + counts[0]);
            h.assertTrue(counts[1] == 4, "chemical_plant expected 4 security doors, got " + counts[1]);
            h.assertTrue(counts[2] == 0, "chemical_plant had leftover jigsaw blocks: " + counts[2]);

            // Count embedded persistent hazard block entities
            int gasSources = 0, radSources = 0;
            for (BlockPos p : BlockPos.betweenClosed(absBase, absBase.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
                var be = level.getBlockEntity(p);
                if (be instanceof ToxicGasSourceBlockEntity gas) {
                    gasSources++;
                    h.assertTrue(gas.radius() > 0.0 && gas.height() > 0.0 && gas.strength() > 0.0,
                            "Invalid toxic gas params at " + p);
                } else if (be instanceof RadiationSourceBlockEntity) {
                    radSources++;
                }
            }
            h.assertTrue(gasSources == 5, "chemical_plant expected 5 toxic_gas_source block entities, got " + gasSources);
            h.assertTrue(radSources == 1, "chemical_plant expected 1 radiation_source block entity, got " + radSources);

            // Y_MIN = -6 => NBT y = global y + 6
            StructureTestHelper.assertLockedRoomSealed(h, relBase, size, new BlockPos(16, 13, 103));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, size, new BlockPos(54, 13, 83));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, size, new BlockPos(112, 7, 45));
            StructureTestHelper.assertLockedRoomSealed(h, relBase, size, new BlockPos(76, 18, 80));

            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, new BlockPos(22, 13, 103), new BlockPos(20, 14, 104),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(23, 14, 102));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, new BlockPos(58, 13, 83), new BlockPos(56, 14, 84),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(),
                    true, new BlockPos(59, 14, 82));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, new BlockPos(104, 7, 45), new BlockPos(106, 8, 46),
                    FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), FacilityItems.INDUSTRIAL_WORKER_CARD.get(),
                    true, new BlockPos(103, 8, 44));
            StructureTestHelper.assertLockedDoorAndExitWork(
                    h, relBase, new BlockPos(66, 18, 80), new BlockPos(68, 19, 81),
                    FacilityItems.INDUSTRIAL_MASTER_CARD.get(), FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(),
                    true, new BlockPos(65, 19, 79));

            // Pulse reactor-pit ToxicGasSourceBlockEntity at (68, -1, 51) -> NBT (68, 5, 51)
            ToxicGasSourceBlockEntity pitGas = (ToxicGasSourceBlockEntity) level.getBlockEntity(absBase.offset(68, 5, 51));
            h.assertTrue(pitGas != null, "Missing reactor-pit ToxicGasSourceBlockEntity at (68, 5, 51)");

            inPit = spawnVillager(level, absBase.offset(68, 5, 50));
            aboveGas = spawnVillager(level, absBase.offset(68, 10, 51));
            onCatwalk = spawnVillager(level, absBase.offset(65, 13, 38));
            inVault4 = spawnVillager(level, absBase.offset(76, 18, 80));

            pitGas.pulse(level, false);
            h.assertTrue(inPit.getHealth() < inPit.getMaxHealth(),
                    "Villager inside reactor-pit gas zone took no damage");
            h.assertTrue(aboveGas.getHealth() == aboveGas.getMaxHealth(),
                    "Villager above gas cylinder height took unexpected damage");
            h.assertTrue(onCatwalk.getHealth() == onCatwalk.getMaxHealth(),
                    "Villager on 2F catwalk took unexpected gas damage");
            h.assertTrue(inVault4.getHealth() == inVault4.getMaxHealth(),
                    "Villager inside sealed 3F Vault #4 took unexpected gas damage");

            openHandDoors(level, absBase, size);
            StructureTestHelper.assertReachable(h, relBase, size, new BlockPos(64, 7, 122), List.of(
                    new BlockPos(64, 7, 106),
                    new BlockPos(50, 7, 101),
                    new BlockPos(31, 7, 18),
                    new BlockPos(24, 6, 60),
                    new BlockPos(66, 5, 51),
                    new BlockPos(64, 7, 70),
                    new BlockPos(54, 7, 83),
                    new BlockPos(71, 7, 80),
                    new BlockPos(84, 7, 88),
                    new BlockPos(62, 13, 58),
                    new BlockPos(69, 13, 50),
                    new BlockPos(94, 13, 72),
                    new BlockPos(59, 13, 83),
                    new BlockPos(65, 18, 80),
                    new BlockPos(103, 7, 45),
                    new BlockPos(112, 7, 68),
                    new BlockPos(117, 7, 75),
                    new BlockPos(106, 13, 74),
                    new BlockPos(97, 13, 50),
                    new BlockPos(104, 7, 96),
                    new BlockPos(116, 7, 90),
                    new BlockPos(116, 7, 102),
                    new BlockPos(40, 1, 90),
                    new BlockPos(63, 1, 90),
                    new BlockPos(88, 1, 90),
                    new BlockPos(108, 1, 84),
                    new BlockPos(36, 7, 109),
                    new BlockPos(26, 7, 102),
                    new BlockPos(26, 7, 113),
                    new BlockPos(29, 13, 101),
                    new BlockPos(23, 13, 103),
                    new BlockPos(26, 13, 112),
                    new BlockPos(35, 13, 112)));
        } finally {
            for (Villager v : new Villager[]{inPit, aboveGas, onCatwalk, inVault4}) {
                if (v != null) v.discard();
            }
            clearArea(level, absBase, size);
        }
        h.succeed();
    }

    private static Villager spawnVillager(ServerLevel level, BlockPos absPos) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) throw new AssertionError("Failed to create Villager at " + absPos);
        v.moveTo(Vec3.atBottomCenterOf(absPos));
        v.setNoGravity(true);
        v.setHealth(v.getMaxHealth());
        level.addFreshEntity(v);
        return v;
    }

    /** Returns {@code [containers, securityDoors, jigsawBlocks]}. */
    private static int[] scanBlocks(ServerLevel level, BlockPos absOrigin, Vec3i size) {
        int containers = 0, secDoors = 0, jigsaws = 0;
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (KeycardGameTests.isContainer(st)) containers++;
            if (st.getBlock() instanceof SecurityDoorBlock
                    && st.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
                secDoors++;
            }
            if (st.is(Blocks.JIGSAW)) jigsaws++;
        }
        return new int[]{containers, secDoors, jigsaws};
    }

    private static List<String> tileProcessorPaths(String name, int nx, int nz) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (int tz = 0; tz < nz; tz++) {
            for (int tx = 0; tx < nx; tx++) {
                out.add(name + "/tile_" + tx + "_0_" + tz);
            }
        }
        return out;
    }

    private static void assertProcessorCounts(
            GameTestHelper h, List<String> paths, int expectedSpawns, int expectedFoldingBeds, int expectedSurgeryBeds) {
        var lists = h.getLevel().registryAccess().registryOrThrow(Registries.PROCESSOR_LIST);
        int spawns = 0, foldingHeads = 0, surgeryHeads = 0, nests = 0;
        for (String path : paths) {
            StructureProcessorList list = lists.get(ApocFacility.id(path));
            if (list == null) continue;
            for (StructureProcessor proc : list.list()) {
                JsonObject obj = StructureProcessorType.SINGLE_CODEC.encodeStart(JsonOps.INSTANCE, proc)
                        .getOrThrow().getAsJsonObject();
                if (!"apoc_facility:other_mods".equals(obj.get("processor_type").getAsString())) continue;
                JsonArray blocks = obj.getAsJsonArray("blocks");
                for (JsonElement el : blocks) {
                    JsonObject entry = el.getAsJsonObject();
                    JsonObject st = entry.getAsJsonObject("state");
                    String name = st.get("Name").getAsString();
                    switch (name) {
                        case "apoc_raid:spawn_marker" -> spawns++;
                        case "apoc_raid:nest_marker" -> nests++;
                        case "apoc_medical:folding_surgery_bed" -> {
                            if (isHead(st)) foldingHeads++;
                        }
                        case "apoc_medical:surgery_bed" -> {
                            if (isHead(st)) surgeryHeads++;
                        }
                        default -> {}
                    }
                }
            }
        }
        h.assertTrue(spawns == expectedSpawns, paths + " expected " + expectedSpawns + " spawn_markers, got " + spawns);
        h.assertTrue(foldingHeads == expectedFoldingBeds,
                paths + " expected " + expectedFoldingBeds + " folding_surgery_bed heads, got " + foldingHeads);
        h.assertTrue(surgeryHeads == expectedSurgeryBeds,
                paths + " expected " + expectedSurgeryBeds + " surgery_bed heads, got " + surgeryHeads);
        h.assertTrue(nests == 0, paths + " must emit 0 nest_markers, got " + nests);
    }

    private static boolean isHead(JsonObject state) {
        return state.has("Properties")
                && state.getAsJsonObject("Properties").has("part")
                && "head".equals(state.getAsJsonObject("Properties").get("part").getAsString());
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
