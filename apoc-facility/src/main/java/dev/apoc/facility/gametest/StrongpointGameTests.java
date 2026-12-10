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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Validates {@code strongpoint} woodland and desert variants, worldgen, key-only armory lock, HMGs, and routes. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class StrongpointGameTests {
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void strongpointWoodlandValidates(GameTestHelper h) {
        validateVariant(
                h,
                "woodland",
                "strongpoint",
                Blocks.GRASS_BLOCK,
                MilitaryBlocks.CAMOUFLAGE_NET.get());
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void strongpointDesertValidates(GameTestHelper h) {
        validateVariant(
                h,
                "desert",
                "strongpoint_desert",
                Blocks.SAND,
                MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get());
        h.succeed();
    }

    private static void validateVariant(
            GameTestHelper h,
            String variant,
            String structureName,
            Block groundFill,
            Block expectedCamo) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName), ApocFacility.id("strongpoint"));

        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("strongpoint/" + variant), origin, groundFill);

        // Two HMGs, searchlight, biome camo, surgery props, utility generator, and locked armory containers
        h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), origin.offset(9, 7, 13));
        h.assertBlockPresent(MilitaryBlocks.HEAVY_MACHINE_GUN.get(), origin.offset(37, 9, 14));
        h.assertBlockPresent(MilitaryBlocks.SEARCHLIGHT.get(), origin.offset(39, 9, 14));
        h.assertBlockPresent(expectedCamo, origin.offset(9, 10, 14));
        h.assertBlockPresent(expectedCamo, origin.offset(37, 12, 16));
        h.assertBlockPresent(Blocks.IRON_BARS, origin.offset(7, 10, 12));
        h.assertBlockPresent(Blocks.IRON_BARS, origin.offset(34, 12, 13));
        h.assertBlockPresent(MilitaryBlocks.FIELD_OPERATING_TABLE.get(), origin.offset(11, 1, 30));
        h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), origin.offset(11, 4, 30));
        h.assertBlockPresent(MilitaryBlocks.TRAILER_GENERATOR.get(), origin.offset(31, 1, 14));
        h.assertBlockPresent(MilitaryBlocks.GUN_WORKBENCH.get(), origin.offset(38, 2, 26));
        h.assertBlockPresent(MilitaryBlocks.EQUIPMENT_CRATE.get(), origin.offset(38, 2, 31));
        h.assertBlockPresent(MilitaryBlocks.AMMO_CRATE.get(), origin.offset(36, 2, 31));

        // Zero keycard readers in strongpoint (key-only per specification)
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(origin);
        for (int y = 0; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    h.assertFalse(
                            level.getBlockState(absOrigin.offset(x, y, z)).getBlock() == FacilityBlocks.KEYCARD_READER.get(),
                            "Strongpoint must use key-only locks without keycard readers at " + x + "," + y + "," + z);
                }
            }
        }

        StructureTestHelper.assertLockedRoomSealed(h, origin, size, new BlockPos(35, 2, 28));

        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(25, 1, 1), List.of(
                new BlockPos(23, 1, 10),
                new BlockPos(23, 1, 22),
                new BlockPos(4, 1, 22),
                new BlockPos(42, 1, 22),
                new BlockPos(23, 1, 37),
                new BlockPos(16, 1, 15),
                new BlockPos(13, 1, 22),
                new BlockPos(13, 1, 29),
                new BlockPos(29, 2, 28),
                new BlockPos(9, 7, 14),
                new BlockPos(36, 7, 26),
                new BlockPos(37, 9, 15),
                new BlockPos(39, 9, 15),
                new BlockPos(34, 1, 16)
        ));

        StructureTestHelper.assertLockedDoorAndExitWork(
                h, origin,
                new BlockPos(31, 2, 28),
                new BlockPos(32, 3, 27),
                FacilityItems.ARMORY_KEY.get(),
                FacilityItems.STOREROOM_KEY.get(),
                false,
                BlockPos.ZERO);
    }
}
