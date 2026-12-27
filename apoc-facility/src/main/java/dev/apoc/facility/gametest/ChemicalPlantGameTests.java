package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.gas.ToxicGasSourceBlockEntity;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
 * The chemical plant ({@code chemical_plant}, 128x44x128, 16 pieces): that it is whole and shut where it is to be, that one gets everywhere,
 * and that its gas lies in the low places and nowhere else. Positions are the plant's own, as in tools/structures/build_chemical_plant.py,
 * where the ground is at 0; {@link #at} makes them the template's.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ChemicalPlantGameTests {
    private static final String EMPTY = "gametest/empty", AREA = "gametest/empty_48", BATCH = "chemical_plant", PLANT = "chemical_plant";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS, SPAWN_MARKERS = 24;
    private static final Vec3i SIZE = new Vec3i(128, 44, 128);

    private ChemicalPlantGameTests() {}

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y + 6, z);
    }

    /** It is in the set, asks for room and shapes the land; there is one of it, neither of the desert nor ruined, with its markers and one operating table. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void itIsRegistered(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        var structures = registries.registryOrThrow(Registries.STRUCTURE);
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(PLANT));
        LevelGroundStructure plant = (LevelGroundStructure) structures.get(ApocFacility.id(PLANT));
        h.assertTrue(plant.room().filter(room -> room.set().equals(ApocFacility.id("military")) && room.reach() == 48).isPresent(), "it asks for no room: " + plant.room());
        h.assertTrue(plant.earthwork().isPresent(), "it does not shape the land");
        h.assertFalse(structures.containsKey(ApocFacility.id(PLANT + "_desert")), "there is one of the desert");
        h.assertTrue(registries.registryOrThrow(Registries.TEMPLATE_POOL).keySet().stream().noneMatch(id -> id.getPath().startsWith(PLANT + "/ruined")), "there is a ruined one");
        int markers = 0, tables = 0;
        var lists = registries.registryOrThrow(Registries.PROCESSOR_LIST);
        for (ResourceLocation tile : tiles()) {
            StructureProcessorList list = lists.get(tile);
            for (StructureProcessor one : list == null ? List.<StructureProcessor>of() : list.list()) {
                JsonObject json = StructureProcessorType.SINGLE_CODEC.encodeStart(JsonOps.INSTANCE, one).getOrThrow().getAsJsonObject();
                if (!json.get("processor_type").getAsString().equals("apoc_facility:other_mods")) continue;
                for (JsonElement swap : json.getAsJsonArray("blocks")) {
                    JsonObject state = swap.getAsJsonObject().getAsJsonObject("state");
                    String name = state.get("Name").getAsString();
                    if (name.equals("apoc_raid:spawn_marker")) markers++;
                    if (name.equals("apoc_medical:surgery_bed") && state.getAsJsonObject("Properties").get("part").getAsString().equals("head")) tables++;
                }
            }
        }
        h.assertTrue(markers == SPAWN_MARKERS && tables == 1, markers + " spawn markers and " + tables + " operating tables");
        h.succeed();
    }

    /** No other building of its set stands on it, as with the mall, and it on none that asks for room too. */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void noBuildingStandsOnAPlant(GameTestHelper h) {
        MegaMallGameTests.noBuildingStandsOn(h, PLANT);
    }

    /** In the ordinary world, on uneven ground partly over water: its ground floor is midway between the lowest and the highest. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void aPlantStandsMidwayOnUnevenGround(GameTestHelper h) {
        LevelGroundGameTests.standsMidway(h, PLANT, 0, -26, 20);
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void itIsWholeAndItsGasLiesLow(GameTestHelper h) {
        assertJigsawCount(h, PLANT + "/start", PLANT + "_anchor", 7, 116, 16, 22);
        ServerLevel level = h.getLevel();
        BlockPos base = new BlockPos(6200, -50, 6200), rel = base.subtract(h.absolutePos(BlockPos.ZERO));
        preloadChunks(level, base, SIZE);
        List<Villager> standIns = new ArrayList<>();
        try {
            // Something of every cell comes from the plant, to the very edge: what is left out would keep the land that was there, and on a slope
            // that is a wall of earth on nothing.
            for (BlockPos p : BlockPos.betweenClosed(base, base.offset(127, 43, 127))) level.setBlock(p, Blocks.SPONGE.defaultBlockState(), FAST_FLAGS);
            placeTiles(h, PLANT, 4, 4, 32, base);
            for (BlockPos p : BlockPos.betweenClosed(base, base.offset(127, 43, 127))) {
                if (level.getBlockState(p).is(Blocks.SPONGE)) throw new AssertionError("nothing is written at " + p.subtract(base));
            }

            int[] counts = scanBlocks(level, base, SIZE);
            h.assertTrue(counts[0] == 128, "it has " + counts[0] + " containers");
            h.assertTrue(counts[1] == 4, "it has " + counts[1] + " doors with locks");
            h.assertTrue(counts[2] == 0, "it has " + counts[2] + " jigsaw blocks left");

            List<ToxicGasSourceBlockEntity> gas = new ArrayList<>();
            int radiation = 0;
            for (BlockPos p : BlockPos.betweenClosed(base, base.offset(127, 43, 127))) {
                if (level.getBlockEntity(p) instanceof ToxicGasSourceBlockEntity source) gas.add(source);
                if (level.getBlockEntity(p) instanceof RadiationSourceBlockEntity) radiation++;
            }
            h.assertTrue(gas.size() == 9 && radiation == 1, gas.size() + " sources of gas, " + radiation + " of radiation");
            // The gas is heavy: none of it comes up to the galleries, whatever its source
            for (ToxicGasSourceBlockEntity source : gas) {
                double top = source.getBlockPos().getY() - base.getY() - 6 + source.height();
                h.assertTrue(top < 7, "gas from " + source.getBlockPos().subtract(base) + " comes up to " + top);
            }

            BlockPos sample = at(16, 7, 102), store = at(54, 7, 83), bonded = at(112, 1, 45), control = at(76, 12, 79);
            for (BlockPos room : List.of(sample, store, bonded, control)) StructureTestHelper.assertLockedRoomSealed(h, rel, SIZE, room);
            StructureTestHelper.assertLockedDoorAndExitWork(h, rel, at(22, 7, 106), at(20, 8, 105),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, at(23, 8, 107));
            StructureTestHelper.assertLockedDoorAndExitWork(h, rel, at(58, 7, 83), at(56, 8, 84),
                    FacilityItems.INDUSTRIAL_WORKER_CARD.get(), FacilityItems.MILITARY_GREEN_KEYCARD.get(), true, at(59, 8, 82));
            shut(level, base, at(104, 1, 45));

            // The reactor's own, out of its torn side: in the pit there is harm, on the galleries and before the control room none
            Villager inPit = put(standIns, level, base, 69, -1, 55), onGallery = put(standIns, level, base, 50, 7, 54), above = put(standIns, level, base, 64, 12, 80);
            source(level, base, 66, 1, 54).pulse(level, false);
            hurt(h, true, inPit);
            // The split feed line's: at the foot of the hall's only stairs and half way up them; not by the shutter
            Villager atFoot = put(standIns, level, base, 62, 1, 62), upThem = put(standIns, level, base, 62, 3, 64), atGate = put(standIns, level, base, 70, 1, 89);
            source(level, base, 66, 2, 66).pulse(level, false);
            hurt(h, true, atFoot, upThem);
            hurt(h, false, onGallery, above, atGate);

            // The warehouse's: walls keep it out. In the bonded store no harm within seven blocks of it, before its door there is
            ToxicGasSourceBlockEntity drums = source(level, base, 101, 1, 46);
            Villager inside = put(standIns, level, base, 107, 1, 46), outside = put(standIns, level, base, 103, 1, 45), loft = put(standIns, level, base, 99, 7, 46);
            h.assertTrue(inside.position().distanceTo(Vec3.atBottomCenterOf(drums.getBlockPos())) < drums.radius(), "it is not near enough to tell");
            drums.pulse(level, false);
            hurt(h, true, outside);
            hurt(h, false, inside, loft);

            // Under the ground: the sump, and the clean way round behind its wall
            Villager inSump = put(standIns, level, base, 84, -5, 90), round = put(standIns, level, base, 85, -5, 95);
            source(level, base, 86, -5, 88).pulse(level, false);
            hurt(h, true, inSump);
            hurt(h, false, round);

            openHandDoors(level, base, SIZE);
            StructureTestHelper.assertReachable(h, rel, SIZE, at(64, 1, 122), List.of(
                    at(64, 1, 104), at(50, 1, 101), at(30, 1, 11), at(30, 6, 18), at(23, 0, 50), at(30, 7, 86), at(28, 13, 80),
                    at(44, 7, 30), at(47, 7, 44), at(72, 0, 20), at(112, 1, 20), at(106, 1, 26), at(53, 1, 23), at(75, -1, 54),
                    at(70, 1, 80), at(53, 1, 85), at(84, 1, 89), at(50, 7, 62), at(78, 7, 38), at(90, 7, 60), at(68, 7, 50),
                    at(59, 7, 83), at(65, 12, 80), at(103, 1, 45), at(112, 1, 60), at(116, 1, 75), at(108, 7, 72), at(116, 7, 75),
                    at(99, 7, 50), at(94, 7, 72), at(103, 0, 95), at(113, 1, 88), at(36, 1, 107), at(15, 1, 107), at(15, 1, 100),
                    at(26, 1, 100), at(26, 1, 112), at(28, 7, 100), at(14, 7, 112), at(30, 7, 112), at(38, 7, 110), at(23, 7, 106),
                    at(30, 12, 104), at(40, -5, 107), at(50, -5, 95), at(64, -5, 90), at(86, -5, 90), at(84, -5, 95), at(105, -5, 88)));
            StructureTestHelper.assertLockedDoorAndExitWork(h, rel, at(104, 1, 45), at(106, 2, 46),
                    FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), FacilityItems.INDUSTRIAL_WORKER_CARD.get(), true, at(103, 2, 44));
            StructureTestHelper.assertLockedDoorAndExitWork(h, rel, at(66, 12, 80), at(68, 13, 81),
                    FacilityItems.INDUSTRIAL_MASTER_CARD.get(), FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get(), true, at(65, 13, 79));
        } finally {
            standIns.forEach(Villager::discard);
            for (BlockPos p : BlockPos.betweenClosed(base, base.offset(127, 43, 127))) level.setBlock(p, Blocks.AIR.defaultBlockState(), FAST_FLAGS);
        }
        h.succeed();
    }

    private static ToxicGasSourceBlockEntity source(ServerLevel level, BlockPos base, int x, int y, int z) {
        if (level.getBlockEntity(base.offset(at(x, y, z))) instanceof ToxicGasSourceBlockEntity gas) return gas;
        throw new AssertionError("no gas comes from " + x + ", " + y + ", " + z);
    }

    private static void shut(ServerLevel level, BlockPos base, BlockPos door) {
        if (level.getBlockState(base.offset(door)).getValue(DoorBlock.OPEN)) throw new AssertionError("the door at " + door + " is stored open");
    }

    private static Villager put(List<Villager> all, ServerLevel level, BlockPos base, int x, int y, int z) {
        Villager v = spawnVillager(level, base.offset(at(x, y, z)));
        all.add(v);
        return v;
    }

    private static void hurt(GameTestHelper h, boolean harm, Villager... standIns) {
        for (Villager v : standIns) h.assertTrue(v.getHealth() < v.getMaxHealth() == harm, "the one at " + v.blockPosition() + (harm ? " takes no harm" : " is hurt"));
    }

    private static List<ResourceLocation> tiles() {
        List<ResourceLocation> tiles = new ArrayList<>();
        for (int z = 0; z < 4; z++) {
            for (int x = 0; x < 4; x++) tiles.add(ApocFacility.id(PLANT + "/tile_" + x + "_0_" + z));
        }
        return tiles;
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
}
