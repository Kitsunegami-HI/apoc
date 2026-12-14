package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.worldgen.PlainDoorsProcessor;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@code quarantined_building} (T3, 36x19x34) woodland and desert structures: 3-tier scaffolding/tarp shroud,
 * 1 rare locked 2F storage room, 13 containers, generator clearance, roof walkability, plain_doors, and ruin seal.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class QuarantinedBuildingGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";

    @GameTest(template = AREA, batch = BATCH)
    public static void quarantinedBuildingWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "quarantined_building", Blocks.GRASS_BLOCK);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void quarantinedBuildingDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "quarantined_building_desert", Blocks.SAND);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void quarantinedBuildingPlainDoorsAndRuin(GameTestHelper h) {
        // 1. PlainDoorsProcessor(1.0) swaps the rare key door to plain spruce_door and removes the exit button
        RuinGameTests.place(h, "quarantined_building/woodland", BlockPos.ZERO,
                new StructurePlaceSettings().addProcessor(new PlainDoorsProcessor(1.0, (DoorBlock) Blocks.SPRUCE_DOOR)), null);
        h.assertTrue(h.getBlockState(new BlockPos(15, 8, 10)).is(Blocks.SPRUCE_DOOR),
                "PlainDoorsProcessor(1.0) should replace key door with spruce_door");
        h.assertFalse(h.getBlockState(new BlockPos(14, 9, 9)).getBlock() instanceof EmergencyExitButtonBlock,
                "PlainDoorsProcessor(1.0) should remove emergency exit button beside unlocked door");

        // 2. RuinProcessor(4) leaves the locked 2F vault intact and sealed when still locked
        RuinGameTests.place(h, "quarantined_building/woodland", BlockPos.ZERO,
                new StructurePlaceSettings().addProcessor(new RuinProcessor(4)), null);
        StructureTestHelper.assertLockedRoomSealed(h, BlockPos.ZERO, new Vec3i(36, 19, 34), new BlockPos(12, 8, 10));
        h.succeed();
    }

    private static void validateVariant(GameTestHelper h, String variant, String structureId, Block groundFill) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureId));
        Vec3i size = StructureTestHelper.placeStructure(
                h, ApocFacility.id("quarantined_building/" + variant), BlockPos.ZERO, groundFill);

        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(BlockPos.ZERO);
        int containers = 0;
        for (BlockPos pos : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            if (KeycardGameTests.isContainer(level.getBlockState(pos))) {
                containers++;
            }
        }
        h.assertTrue(containers == 13,
                "Expected 13 searchable containers (11 unlocked + 2 locked) in quarantined_building " + variant + ", found " + containers);

        BlockPos vaultSeed = new BlockPos(12, 8, 10);
        StructureTestHelper.assertLockedRoomSealed(h, BlockPos.ZERO, size, vaultSeed);
        StructureTestHelper.assertLockedDoorAndExitWork(
                h, BlockPos.ZERO,
                new BlockPos(15, 8, 10), new BlockPos(14, 9, 9),
                FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(),
                false, null);

        StructureTestHelper.assertGeneratorClearance(h, BlockPos.ZERO, new BlockPos(3, 1, 12), Direction.WEST);
        StructureTestHelper.assertReachable(h, BlockPos.ZERO, size, new BlockPos(17, 1, 32), List.of(
                new BlockPos(17, 2, 27),  // Decon entry tunnel
                new BlockPos(17, 2, 18),  // 1F triage lobby
                new BlockPos(11, 2, 17),  // 1F radiology / pharmacy
                new BlockPos(24, 2, 15),  // 1F emergency ward
                new BlockPos(17, 8, 10),  // 2F outside locked vault
                new BlockPos(13, 8, 17),  // 2F ICU ward
                new BlockPos(23, 8, 18),  // 2F operating room
                new BlockPos(2, 1, 12),   // Generator front
                new BlockPos(15, 13, 18)  // Roof mechanical & scaffolding overlook
        ));
    }
}
