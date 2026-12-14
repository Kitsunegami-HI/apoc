package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@code triage_camp} (T2, 32x10x30) woodland and desert structures: zero locked rooms,
 * 8 searchable containers, 30-cell wrecked ambulance, field generator clearance, walkability, and ruin preservation.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class TriageCampGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";

    @GameTest(template = AREA, batch = BATCH)
    public static void triageCampWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "triage_camp", Blocks.GRASS_BLOCK);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void triageCampDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "triage_camp_desert", Blocks.SAND);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void triageCampRuinedPreservesAmbulance(GameTestHelper h) {
        RuinGameTests.place(h, "triage_camp/woodland", BlockPos.ZERO,
                new StructurePlaceSettings().addProcessor(new RuinProcessor(3)), null);
        BlockPos ambAbs = h.absolutePos(new BlockPos(12, 1, 5));
        BlockState ambState = h.getLevel().getBlockState(ambAbs);
        h.assertTrue(MedicalBlocks.AMBULANCE.get().isWhole(h.getLevel(), ambAbs, ambState),
                "Ruined triage_camp must preserve 30-cell ambulance");
        h.succeed();
    }

    private static void validateVariant(GameTestHelper h, String variant, String structureId, Block groundFill) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureId));
        Vec3i size = StructureTestHelper.placeStructure(
                h, ApocFacility.id("triage_camp/" + variant), BlockPos.ZERO, groundFill);

        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(BlockPos.ZERO);
        int containers = 0;
        int locks = 0;
        for (BlockPos pos : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(pos);
            if (KeycardGameTests.isContainer(st)) {
                containers++;
            }
            if (st.getBlock() instanceof SecurityDoorBlock
                    || st.getBlock() instanceof KeycardReaderBlock
                    || st.getBlock() instanceof EmergencyExitButtonBlock) {
                locks++;
            }
        }
        h.assertTrue(locks == 0, "Expected 0 lock blocks in T2 triage_camp " + variant + ", found " + locks);
        h.assertTrue(containers == 8, "Expected 8 searchable containers in triage_camp " + variant + ", found " + containers);

        BlockPos ambAbs = h.absolutePos(new BlockPos(12, 1, 5));
        h.assertTrue(MedicalBlocks.AMBULANCE.get().isWhole(level, ambAbs, level.getBlockState(ambAbs)),
                "Expected intact 30-cell ambulance in triage_camp " + variant);

        StructureTestHelper.assertGeneratorClearance(h, BlockPos.ZERO, new BlockPos(21, 1, 5), Direction.SOUTH);
        StructureTestHelper.assertReachable(h, BlockPos.ZERO, size, new BlockPos(15, 1, 28), List.of(
                new BlockPos(15, 1, 22),  // Decon shower tunnel
                new BlockPos(8, 1, 13),   // West ward tent
                new BlockPos(21, 1, 15),  // East pathology lab tent
                new BlockPos(18, 1, 6),   // North ambulance yard
                new BlockPos(21, 1, 6),   // Generator front
                new BlockPos(6, 1, 4)     // North morgue staging
        ));
    }
}
