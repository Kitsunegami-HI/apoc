package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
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

/** Validates {@code watch_outpost} woodland and desert variants, worldgen, seal, walkability, and locks. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class WatchOutpostGameTests {
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void watchOutpostWoodlandValidates(GameTestHelper h) {
        validateVariant(
                h,
                "woodland",
                "watch_outpost",
                Blocks.GRASS_BLOCK,
                MilitaryBlocks.CAMOUFLAGE_NET.get(),
                MilitaryBlocks.MILITARY_TENT_ROOF.get());
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void watchOutpostDesertValidates(GameTestHelper h) {
        validateVariant(
                h,
                "desert",
                "watch_outpost_desert",
                Blocks.SAND,
                MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get(),
                MilitaryBlocks.DESERT_TENT_ROOF.get());
        h.succeed();
    }

    private static void validateVariant(
            GameTestHelper h,
            String variant,
            String structureName,
            Block groundFill,
            Block expectedCamo,
            Block expectedTentRoof) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName), ApocFacility.id("watch_outpost"));
        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("watch_outpost/" + variant), origin, groundFill);

        h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), origin.offset(13, 10, 7));
        h.assertBlockPresent(MilitaryBlocks.SEARCHLIGHT.get(), origin.offset(15, 10, 7));
        h.assertBlockPresent(FacilityBlocks.REINFORCED_BUNKER_CONCRETE.get(), origin.offset(10, 6, 6));
        h.assertBlockPresent(Blocks.IRON_BARS, origin.offset(10, 13, 6));
        h.assertBlockPresent(expectedCamo, origin.offset(13, 13, 9));
        h.assertBlockPresent(expectedTentRoof, origin.offset(5, 3, 8));
        h.assertBlockPresent(MilitaryBlocks.RATION_BOX.get(), origin.offset(5, 1, 7));
        h.assertBlockPresent(MilitaryBlocks.FIRST_AID_KIT.get(), origin.offset(14, 2, 8));
        h.assertBlockPresent(MilitaryBlocks.AMMO_CRATE.get(), origin.offset(14, 2, 10));

        StructureTestHelper.assertLockedRoomSealed(h, origin, size, new BlockPos(13, 2, 9));

        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(8, 1, 1), List.of(
                new BlockPos(5, 1, 8),
                new BlockPos(8, 1, 9),
                new BlockPos(5, 1, 13),
                new BlockPos(13, 10, 8),
                new BlockPos(15, 10, 8)
        ));

        StructureTestHelper.assertLockedDoorAndExitWork(
                h, origin,
                new BlockPos(11, 2, 9),
                new BlockPos(12, 3, 8),
                FacilityItems.STOREROOM_KEY.get(),
                FacilityItems.ARMORY_KEY.get(),
                false,
                BlockPos.ZERO);
    }
}
