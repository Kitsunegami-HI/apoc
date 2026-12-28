package dev.apoc.facility.gametest;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasBinding;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@code mega_mall} (160x32x128, 20 Jigsaw pieces) woodland and desert assemblies, intact and ruined:
 * full 5x4 Jigsaw placement, 5 multi-tier vaults, 324 containers, 10 wrecked vehicles, generator,
 * partitioned B1/hypermarkets, individual 1F/2F shops, and B1..Roof walkability. A mall is whole or a ruin throughout
 * (its structure's {@code pool_aliases}, one in three whole), and its ruin is light: no wall knocked out.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MegaMallGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "mega_mall";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final Vec3i MALL_SIZE = new Vec3i(160, 32, 128);
    private static final List<int[]> TILE_GRID = buildTileGrid();
    /** A cell in each of the five locked rooms. */
    private static final List<BlockPos> VAULTS = List.of(gp(80, -5, 45), gp(110, -5, 77), gp(80, 1, 70), gp(15, 1, 50), gp(43, 9, 74));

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
                new BlockPos(4000, 64, 4000), 420, false);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void megaMallDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "mega_mall_desert", Blocks.SAND,
                new BlockPos(4300, 64, 4000), 440, false);
        h.succeed();
    }

    /** As its ruined pools put it: everything above, and the ruin light ({@link #ruinIsLight}). */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void megaMallRuinedValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "mega_mall", Blocks.GRASS_BLOCK,
                new BlockPos(4000, 64, 4300), 460, true);
        h.succeed();
    }

    /**
     * The structure's {@code pool_aliases} send all 21 of its pools to their ruined copies at once, or none, about two
     * times in three; the ruined copies ruin, with no breaches, and the others do not.
     */
    @GameTest(template = AREA, batch = BATCH)
    public static void aMallIsWholeOrARuinThroughout(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        for (String variant : List.of("woodland", "desert")) {
            String structureName = variant.equals("woodland") ? "mega_mall" : "mega_mall_desert";
            Structure structure = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(structureName));
            JsonObject json = Structure.DIRECT_CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), structure).getOrThrow()
                    .getAsJsonObject();
            List<PoolAliasBinding> aliases = PoolAliasBinding.CODEC.listOf().parse(registries.createSerializationContext(JsonOps.INSTANCE),
                    json.get("pool_aliases")).getOrThrow();
            List<String> pools = new ArrayList<>(List.of("start"));
            TILE_GRID.forEach(t -> pools.add("tile_" + t[0] + "_0_" + t[2]));
            for (String pool : pools) {
                for (boolean ruined : List.of(false, true)) {
                    long ruins = BunkerRuinGameTests.processors(h, element(h, "mega_mall/" + variant + "/" + (ruined ? "ruined/" : "") + pool)).stream()
                            .filter(p -> p instanceof RuinProcessor).map(p -> StructureProcessorType.SINGLE_CODEC.encodeStart(JsonOps.INSTANCE, p).getOrThrow()
                                    .getAsJsonObject().get("breaches").getAsInt()).filter(breaches -> breaches == 0).count();
                    h.assertTrue(ruins == (ruined ? 1 : 0), variant + " " + pool + (ruined ? " ruined" : "") + " is ruined without breaches " + ruins + " times");
                }
            }
            int wholes = 0;
            for (int i = 0; i < 600; i++) {
                PoolAliasLookup lookup = PoolAliasLookup.create(aliases, new BlockPos(i * 160, 64, i * 96), 20261217L + i);
                int r = 0;
                for (String pool : pools) {
                    ResourceKey<StructureTemplatePool> key = ResourceKey.create(Registries.TEMPLATE_POOL, ApocFacility.id("mega_mall/" + variant + "/" + pool));
                    ResourceLocation to = lookup.lookup(key).location();
                    if (to.equals(ApocFacility.id("mega_mall/" + variant + "/ruined/" + pool))) r++;
                    else h.assertTrue(to.equals(key.location()), structureName + " sends " + key.location() + " to " + to);
                }
                h.assertTrue(r == 0 || r == pools.size(), structureName + " has " + r + " of its " + pools.size() + " pools ruined");
                if (r == 0) wholes++;
            }
            // One in three of 600 is 200; a fixed seed, so the same each time.
            h.assertTrue(wholes >= 160 && wholes <= 240, structureName + ": " + wholes + " of 600 whole");
        }
        h.succeed();
    }

    /**
     * The other buildings of the mall's structure set reach no further from the corner of the chunk they start in than its
     * {@code room} allows for, whichever way they are turned.
     */
    @GameTest(template = AREA, batch = BATCH)
    public static void theOthersReachNoFurtherThanTheMallAllowsFor(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        LevelGroundStructure.Room room = ((LevelGroundStructure) registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id("mega_mall")))
                .room().orElseThrow(() -> new AssertionError("the mall makes no room"));
        StructureSet set = registries.registryOrThrow(Registries.STRUCTURE_SET).get(room.set());
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            Structure structure = entry.structure().value();
            if (makesRoom(structure)) continue;
            ResourceLocation id = registries.registryOrThrow(Registries.STRUCTURE).getKey(structure);
            Set<Rotation> turned = new HashSet<>();
            for (int i = 0; i < 64 && turned.size() < 4; i++) {
                ChunkPos at = new ChunkPos(i * 3, 7);
                StructureStart start = onFlatLand(h, structure, at);
                h.assertTrue(start.isValid() && start.getChunkPos().equals(at), id + " does not stand on flat land at " + at);
                turned.add(start.getPieces().getFirst().getRotation());
                // Its pieces: the start's own box has the 12 blocks round it that the land is fitted in.
                BoundingBox box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
                int far = Math.max(Math.max(at.getMinBlockX() - box.minX(), box.maxX() - at.getMinBlockX()),
                        Math.max(at.getMinBlockZ() - box.minZ(), box.maxZ() - at.getMinBlockZ()));
                h.assertTrue(far <= room.reach(), id + " reaches " + far + " blocks from its chunk's corner; the mall allows for " + room.reach());
            }
            h.assertTrue(turned.size() == 4, id + " came out turned only " + turned);
        }
        h.succeed();
    }

    /**
     * On land where everything fits: a mall stands in no cell of its set with an odd x or z; and wherever one stands, no
     * other building of any kind, from any of the eight cells round it, stands on it, whether it starts in the chunk the set
     * picks in its cell or in the one beside that, towards the mall.
     */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void noBuildingStandsOnAMall(GameTestHelper h) {
        noBuildingStandsOn(h, "mega_mall");
    }

    static void noBuildingStandsOn(GameTestHelper h, String building) {
        RegistryAccess registries = h.getLevel().registryAccess();
        Structure mall = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(building));
        StructureSet set = registries.registryOrThrow(Registries.STRUCTURE_SET).get(((LevelGroundStructure) mall).room().orElseThrow().set());
        RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) set.placement();
        int malls = 0, refused = 0;
        for (int i = 0; i < 1600 && malls < 16; i++) {
            int cellX = i % 40 - 20, cellZ = i / 40 - 20;
            ChunkPos at = grid.getPotentialStructureChunk(FLAT_SEED, cellX * grid.spacing(), cellZ * grid.spacing());
            StructureStart start = onFlatLand(h, mall, at);
            if (Math.floorMod(cellX, 2) != 0 || Math.floorMod(cellZ, 2) != 0) {
                h.assertFalse(start.isValid(), building + " stands in the cell " + cellX + ", " + cellZ);
                continue;
            }
            if (!start.isValid()) {
                refused++;
                continue;
            }
            malls++;
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0) continue;
                    ChunkPos there = grid.getPotentialStructureChunk(FLAT_SEED, (cellX + x) * grid.spacing(), (cellZ + z) * grid.spacing());
                    ChunkPos nearer = new ChunkPos(there.x + Integer.signum(at.x - there.x), there.z + Integer.signum(at.z - there.z));
                    for (StructureSet.StructureSelectionEntry entry : set.structures()) {
                        Structure other = entry.structure().value();
                        if (makesRoom(other)) continue;
                        for (ChunkPos from : List.of(there, nearer)) {
                            StructureStart next = onFlatLand(h, other, from);
                            h.assertTrue(next.isValid(), registries.registryOrThrow(Registries.STRUCTURE).getKey(other) + " does not stand on flat land at " + from);
                            for (StructurePiece piece : next.getPieces()) {
                                BoundingBox b = piece.getBoundingBox();
                                h.assertFalse(start.getPieces().stream().anyMatch(p -> p.getBoundingBox().intersects(b.minX(), b.minZ(), b.maxX(), b.maxZ())),
                                        registries.registryOrThrow(Registries.STRUCTURE).getKey(other) + " from " + from + " stands on the " + building + " at " + at);
                            }
                        }
                    }
                }
            }
        }
        // About a third of the even cells: as often as the eight round them leave it room. The seed is fixed.
        h.assertTrue(malls == 16, "only " + malls + " of " + building + " stood, " + refused + " were refused");
        h.succeed();
    }

    private static final long FLAT_SEED = 20261217L;

    /** Whether {@code structure} makes room for itself as the mall does (the mall, the container port): it is not one to make room for. */
    private static boolean makesRoom(Structure structure) {
        return structure instanceof LevelGroundStructure building && building.room().isPresent()
                || structure instanceof dev.apoc.facility.worldgen.CoastalStructure coastal && coastal.room().isPresent();
    }

    /** {@code structure} started in {@code at} of the test world, whose land is flat and fits everything, in any biome. */
    private static StructureStart onFlatLand(GameTestHelper h, Structure structure, ChunkPos at) {
        ServerLevel level = h.getLevel();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        return structure.generate(level.registryAccess(), generator, generator.getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), FLAT_SEED, at, 0, level, biome -> true);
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
            int chunkSeedOffset,
            boolean ruined) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
        ServerLevel level = h.getLevel();

        Holder<StructureTemplatePool> startPool = level.registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL)
                .getHolderOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL,
                        ApocFacility.id("mega_mall/" + variant + (ruined ? "/ruined/start" : "/start"))));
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

            // The ruined one over the whole one, which is kept to see what the ruin did.
            BlockState[] built = null;
            if (ruined) {
                place(h, variant, false, absBase);
                built = new BlockState[160 * 32 * 128];
                for (int z = 0; z < 128; z++) {
                    for (int y = 0; y < 32; y++) {
                        for (int x = 0; x < 160; x++) built[index(x, y, z)] = level.getBlockState(absBase.offset(x, y, z));
                    }
                }
            }
            place(h, variant, ruined, absBase);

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
            for (BlockPos trkLocal : List.of(gp(16, -5, 22), gp(16, 1, 85), gp(140, 1, 116))) {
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
            for (BlockPos vault : VAULTS) StructureTestHelper.assertLockedRoomSealed(h, relBase, MALL_SIZE, vault);
            // Before the doors below are worked, which changes them.
            if (ruined) ruinIsLight(h, absBase, built);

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

    private static int index(int x, int y, int z) {
        return x + 160 * (y + 32 * z);
    }

    /** The one element of a pool of the mall's. */
    private static StructurePoolElement element(GameTestHelper h, String pool) {
        StructureTemplatePool p = h.getLevel().registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(ApocFacility.id(pool));
        h.assertTrue(p != null, "there is no pool " + pool);
        List<StructurePoolElement> elements = p.getShuffledTemplates(RandomSource.create(0));
        h.assertTrue(elements.size() == 1, pool + " has " + elements.size() + " elements");
        return elements.getFirst();
    }

    /** The 20 tiles, each as its pool puts it, processors and all (without raid, other_mods leaves the template's blocks). */
    private static void place(GameTestHelper h, String variant, boolean ruined, BlockPos absBase) {
        ServerLevel level = h.getLevel();
        for (int[] t : TILE_GRID) {
            int tx = t[0], tz = t[2];
            String tile = "tile_" + tx + "_0_" + tz;
            ResourceLocation tplId = ApocFacility.id("mega_mall/" + variant + "/" + tile);
            StructureTemplate tpl = level.getStructureManager().get(tplId)
                    .orElseThrow(() -> new AssertionError("Missing jigsaw tile: " + tplId));
            Vec3i tSize = tpl.getSize();
            h.assertTrue(tSize.getX() <= 48 && tSize.getY() <= 48 && tSize.getZ() <= 48,
                    tplId + " exceeds 48^3 limit: " + tSize);
            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setKnownShape(true)
                    .addProcessor(JigsawReplacementProcessor.INSTANCE);
            BunkerRuinGameTests.processors(h, element(h, "mega_mall/" + variant + "/" + (ruined ? "ruined/" : "") + tile)).forEach(settings::addProcessor);
            BlockPos tileAbs = absBase.offset(tx * 32, 0, tz * 32);
            h.assertTrue(tpl.placeInWorld(level, tileAbs, tileAbs, settings, level.random, FAST_FLAGS),
                    "Failed to place tile " + tplId);
        }
    }

    /**
     * What the ruin did, against the mall as built: something in every tile, but no wall knocked out and nothing that hangs
     * on one knocked off; no lamp left on outside the locked rooms; and the locked rooms, and what shuts them in, as built.
     */
    private static void ruinIsLight(GameTestHelper h, BlockPos absBase, BlockState[] built) {
        ServerLevel level = h.getLevel();
        Set<BlockPos> locked = new HashSet<>(), kept = new HashSet<>();
        for (BlockPos vault : VAULTS) {
            // From inside, out through what can be broken: the room, and the unbreakable shell round it.
            BlockPos start = absBase.offset(vault);
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
            locked.add(start);
            while (!todo.isEmpty()) {
                BlockPos p = todo.remove();
                for (Direction to : Direction.values()) {
                    BlockPos next = p.relative(to);
                    if (level.getBlockState(next).getDestroySpeed(level, next) < 0) kept.add(next);
                    else if (locked.add(next)) todo.add(next);
                }
                h.assertTrue(locked.size() < 5000, "the locked room round " + vault + " is open");
            }
        }
        kept.addAll(locked);
        int[] changed = new int[TILE_GRID.size()];
        int lit = 0;
        List<String> knocked = new ArrayList<>(), touched = new ArrayList<>();
        for (int z = 0; z < 128; z++) {
            for (int y = 0; y < 32; y++) {
                for (int x = 0; x < 160; x++) {
                    BlockPos p = absBase.offset(x, y, z);
                    BlockState was = built[index(x, y, z)], now = level.getBlockState(p);
                    if (now.hasProperty(PowerState.STATE) && now.getValue(PowerState.STATE) == PowerState.ON && !locked.contains(p)) lit++;
                    if (now == was) continue;
                    changed[z / 32 * 5 + x / 32]++;
                    if ((was.is(RuinProcessor.WALLS) || was.is(RuinProcessor.MOUNTED) && now.isAir()) && knocked.size() < 10) {
                        knocked.add(new BlockPos(x, y - 7, z).toShortString() + " " + was + " -> " + now);
                    }
                    if (kept.contains(p) && touched.size() < 10) touched.add(new BlockPos(x, y - 7, z).toShortString() + " " + was + " -> " + now);
                }
            }
        }
        h.assertTrue(knocked.isEmpty(), "the ruin knocked out of the walls " + knocked);
        h.assertTrue(touched.isEmpty(), "the ruin got into a locked room " + touched);
        h.assertTrue(lit == 0, "the ruined mall has " + lit + " lamps on outside its locked rooms");
        List<String> untouched = new ArrayList<>();
        for (int i = 0; i < changed.length; i++) if (changed[i] < 10) untouched.add("tile_" + i % 5 + "_0_" + i / 5 + ": " + changed[i]);
        h.assertTrue(untouched.isEmpty(), "tiles the ruin hardly changed " + untouched);
    }
}
