package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.MedicalBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The medical buildings as a whole: their double swing doors open as pairs with no way round them, and the general
 * hospital and the bio-lab, like the bunker, are whole or ruined in all their tiles at once.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MedicalBuildingGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    private static final List<String> VARIANTS = List.of("woodland", "desert");
    private static final List<String> HOSPITAL_TILES = List.of("tile_0_0_0", "tile_0_0_1", "tile_1_0_0", "tile_1_0_1");
    private static final List<String> BIO_LAB_TILES = List.of("tile_0_0_0", "tile_0_0_1", "tile_0_1_0", "tile_0_1_1", "tile_0_2_0",
            "tile_1_0_0", "tile_1_0_1", "tile_1_1_0", "tile_1_1_1");
    /** The leaves of all the double doors, in both versions of all five buildings. */
    private static final int LEAVES = 120;

    private MedicalBuildingGameTests() {}

    /**
     * Each leaf of a double door looks for the other where the door block does, on its hinge's far side, so that one push
     * opens both; and beside the pair there is no gap two blocks high to walk round it by.
     */
    @GameTest(template = AREA, batch = BATCH)
    public static void theirDoubleDoorsOpenTogether(GameTestHelper h) {
        int leaves = 0;
        for (String id : templates()) {
            StructureTemplate template = h.getLevel().getStructureManager().get(ApocFacility.id(id)).orElseThrow(() -> new AssertionError("no " + id));
            StructurePlaceSettings settings = new StructurePlaceSettings();
            Map<BlockPos, BlockState> doors = new HashMap<>();
            for (var block : template.filterBlocks(BlockPos.ZERO, settings, MedicalBlocks.HOSPITAL_SWING_DOOR.get())) {
                if (block.state().getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) doors.put(block.pos(), block.state());
            }
            Set<BlockPos> air = new HashSet<>();
            template.filterBlocks(BlockPos.ZERO, settings, Blocks.AIR).forEach(block -> air.add(block.pos()));
            for (var door : doors.entrySet()) {
                BlockPos at = door.getKey();
                Direction facing = door.getValue().getValue(BlockStateProperties.HORIZONTAL_FACING);
                DoorHingeSide hinge = door.getValue().getValue(BlockStateProperties.DOOR_HINGE);
                for (Direction side : List.of(facing.getClockWise(), facing.getCounterClockWise())) {
                    BlockState other = doors.get(at.relative(side));
                    if (other == null || other.getValue(BlockStateProperties.HORIZONTAL_FACING) != facing) continue;
                    Direction looks = hinge == DoorHingeSide.LEFT ? facing.getClockWise() : facing.getCounterClockWise();
                    h.assertTrue(looks == side && other.getValue(BlockStateProperties.DOOR_HINGE) != hinge,
                            id + ": the leaf at " + at + " does not open with the one at " + at.relative(side));
                    BlockPos beyond = at.relative(side.getOpposite());
                    h.assertFalse(air.contains(beyond) && air.contains(beyond.above()), id + ": a way round the double door at " + at + ", by " + beyond);
                    leaves++;
                }
            }
        }
        h.assertTrue(leaves == LEAVES, "the double doors have " + leaves + " leaves, not " + LEAVES);
        h.succeed();
    }

    /** Of many general hospitals and bio-labs, each is whole or ruined in all its tiles; about one in three is whole. */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void theBigOnesAreWholeOrRuinedThroughout(GameTestHelper h) {
        BunkerRuinGameTests.Land land = new BunkerRuinGameTests.Land(h);
        wholeOrRuined(h, land, "general_hospital", HOSPITAL_TILES);
        wholeOrRuined(h, land, "bio_lab", BIO_LAB_TILES);
        h.succeed();
    }

    private static void wholeOrRuined(GameTestHelper h, BunkerRuinGameTests.Land land, String building, List<String> tiles) {
        for (String variant : VARIANTS) {
            String structure = variant.equals("woodland") ? building : building + "_desert";
            Set<StructurePoolElement> whole = elements(h, building, variant, false, tiles), ruined = elements(h, building, variant, true, tiles);
            int wholes = 0, ruins = 0;
            for (int i = 0; i < 1000 && wholes + ruins < 60; i++) {
                ChunkPos chunk = new ChunkPos(i % 32 * 23 - 360, i / 32 * 23 - 360);
                StructureStart start = land.generate(h, structure, chunk);
                if (!start.isValid()) continue; // not on level ground
                List<StructurePiece> pieces = start.getPieces();
                long r = pieces.stream().filter(p -> ruined.contains(((PoolElementStructurePiece) p).getElement())).count();
                long w = pieces.stream().filter(p -> whole.contains(((PoolElementStructurePiece) p).getElement())).count();
                h.assertTrue(pieces.size() == tiles.size() && r + w == pieces.size() && (r == 0 || w == 0),
                        structure + " at " + chunk + " has " + pieces.size() + " tiles, " + r + " of them ruined and " + w + " whole");
                if (r == 0) wholes++;
                else ruins++;
            }
            // About 20 of 60; the seed is fixed, so this is the same every time.
            h.assertTrue(wholes + ruins == 60 && wholes >= 10 && wholes <= 30, structure + ": " + wholes + " whole, " + ruins + " ruined");
        }
    }

    /** What a building's pools hold, whole or ruined. */
    private static Set<StructurePoolElement> elements(GameTestHelper h, String building, String variant, boolean ruined, List<String> tiles) {
        var pools = h.getLevel().registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        Set<StructurePoolElement> elements = new HashSet<>();
        for (String pool : Stream.concat(Stream.of("start"), tiles.stream()).toList()) {
            ResourceLocation id = ApocFacility.id(building + "/" + variant + "/" + (ruined ? "ruined/" : "") + pool);
            StructureTemplatePool p = pools.get(id);
            h.assertTrue(p != null, "there is no pool " + id);
            elements.addAll(p.getShuffledTemplates(RandomSource.create(0)));
        }
        return elements;
    }

    private static List<String> templates() {
        List<String> templates = new ArrayList<>();
        for (String variant : VARIANTS) {
            for (String building : List.of("clinic", "triage_camp", "quarantined_building")) templates.add(building + "/" + variant);
            HOSPITAL_TILES.forEach(tile -> templates.add("general_hospital/" + variant + "/" + tile));
            BIO_LAB_TILES.forEach(tile -> templates.add("bio_lab/" + variant + "/" + tile));
        }
        return templates;
    }
}
