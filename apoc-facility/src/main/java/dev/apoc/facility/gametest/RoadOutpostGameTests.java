package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.MilitaryBlocks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Validates {@code road_outpost} woodland and desert variants, tapering road ends, seal, walkability, and locks. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class RoadOutpostGameTests {
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void roadOutpostWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "road_outpost", Blocks.GRASS_BLOCK, MilitaryBlocks.CAMOUFLAGE_NET.get());
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void roadOutpostDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "road_outpost_desert", Blocks.SAND, MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get());
        h.succeed();
    }

    private static void validateVariant(
            GameTestHelper h, String variant, String structureName, Block groundFill, Block expectedCamo) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName), ApocFacility.id("road_outpost"));
        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("road_outpost/" + variant), origin, groundFill);

        h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), origin.offset(11, 6, 9));
        h.assertBlockPresent(MilitaryBlocks.SEARCHLIGHT.get(), origin.offset(18, 7, 9));
        h.assertBlockPresent(expectedCamo, origin.offset(11, 9, 10));
        h.assertBlockPresent(MilitaryBlocks.EQUIPMENT_CRATE.get(), origin.offset(20, 2, 14));
        // Native ground preserved along sparse road taper margins
        h.assertBlockPresent(groundFill, origin.offset(0, 0, 1));

        StructureTestHelper.assertLockedRoomSealed(h, origin, size, new BlockPos(18, 2, 12));

        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(11, 1, 2), List.of(
                new BlockPos(11, 2, 11),
                new BlockPos(14, 2, 12),
                new BlockPos(11, 6, 10),
                new BlockPos(18, 7, 11),
                new BlockPos(24, 1, 13)
        ));

        StructureTestHelper.assertLockedDoorAndExitWork(
                h, origin,
                new BlockPos(16, 2, 12),
                new BlockPos(17, 3, 11),
                FacilityItems.STOREROOM_KEY.get(),
                FacilityItems.ARMORY_KEY.get(),
                false,
                BlockPos.ZERO);
    }
}
