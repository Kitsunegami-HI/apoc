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

/** Validates {@code small_camp} woodland and desert variants, worldgen, key-only seal, walkability, and props. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SmallCampGameTests {
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void smallCampWoodlandValidates(GameTestHelper h) {
        validateVariant(
                h,
                "woodland",
                "small_camp",
                Blocks.GRASS_BLOCK,
                MilitaryBlocks.CAMOUFLAGE_NET.get(),
                MilitaryBlocks.MILITARY_TENT_ROOF.get());
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void smallCampDesertValidates(GameTestHelper h) {
        validateVariant(
                h,
                "desert",
                "small_camp_desert",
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
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("small_camp/" + variant), origin, groundFill);

        // Biome-matched camp structures and props
        h.assertBlockPresent(expectedTentRoof, origin.offset(5, 3, 8));
        h.assertBlockPresent(expectedCamo, origin.offset(12, 4, 18));
        h.assertBlockPresent(Blocks.IRON_BARS, origin.offset(10, 4, 17));
        h.assertBlockPresent(MilitaryBlocks.FIELD_GENERATOR.get(), origin.offset(11, 1, 19));
        h.assertBlockPresent(MilitaryBlocks.TACTICAL_MAP_TABLE.get(), origin.offset(4, 1, 10));
        h.assertBlockPresent(MilitaryBlocks.FIRST_AID_KIT.get(), origin.offset(19, 1, 7));
        h.assertBlockPresent(MilitaryBlocks.STEEL_FOOTLOCKER.get(), origin.offset(5, 1, 15));
        h.assertBlockPresent(MilitaryBlocks.RATION_BOX.get(), origin.offset(13, 1, 10));
        h.assertBlockPresent(MilitaryBlocks.EQUIPMENT_CRATE.get(), origin.offset(21, 2, 16));

        // Zero fixed weapons and zero keycard readers in small_camp
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(origin);
        for (int y = 0; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    Block blk = level.getBlockState(absOrigin.offset(x, y, z)).getBlock();
                    h.assertFalse(
                            blk == MilitaryBlocks.HEAVY_MACHINE_GUN.get()
                                    || blk == MilitaryBlocks.MORTAR.get()
                                    || blk == MilitaryBlocks.AUTO_TURRET.get(),
                            "Small camp must not contain fixed weapon at " + x + "," + y + "," + z);
                    h.assertFalse(
                            blk == FacilityBlocks.KEYCARD_READER.get(),
                            "Small camp must use key-only locks without keycard readers at " + x + "," + y + "," + z);
                }
            }
        }

        StructureTestHelper.assertLockedRoomSealed(h, origin, size, new BlockPos(20, 2, 17));

        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(12, 1, 1), List.of(
                new BlockPos(6, 1, 8),
                new BlockPos(19, 1, 8),
                new BlockPos(6, 1, 16),
                new BlockPos(13, 1, 11),
                new BlockPos(12, 1, 18),
                new BlockPos(16, 2, 17)
        ));

        StructureTestHelper.assertLockedDoorAndExitWork(
                h, origin,
                new BlockPos(18, 2, 17),
                new BlockPos(19, 3, 16),
                FacilityItems.STOREROOM_KEY.get(),
                FacilityItems.ARMORY_KEY.get(),
                false,
                BlockPos.ZERO);
    }
}
