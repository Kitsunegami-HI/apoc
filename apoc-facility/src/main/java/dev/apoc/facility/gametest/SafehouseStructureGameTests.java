package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.WireMeshFenceBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Validates {@code safehouse} woodland and desert structure templates: destructible perimeter, zero fixed weapons,
 * silent high-visibility rooftop landmarks, locked vault seal, key + exit button, {@code safehouse_generator} clearance,
 * and zombie pathfinding from outside the gate.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SafehouseStructureGameTests {
    private static final BlockPos GENERATOR_POS = new BlockPos(8, 1, 11);

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void safehouseWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "safehouse", Blocks.GRASS_BLOCK, MilitaryBlocks.CAMOUFLAGE_NET.get());
        h.succeed();
    }

    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void safehouseDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "safehouse_desert", Blocks.SAND, MilitaryBlocks.DESERT_CAMOUFLAGE_NET.get());
        h.succeed();
    }

    private static void validateVariant(
            GameTestHelper h, String variant, String structureName, Block groundFill, Block expectedCamo) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName), ApocFacility.id("safehouse"));
        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("safehouse/" + variant), origin, groundFill);

        // Real safehouse generator & key fixtures present
        var genState = h.getBlockState(origin.offset(GENERATOR_POS));
        h.assertTrue(genState.is(FacilityBlocks.SAFEHOUSE_GENERATOR.get())
                && genState.getValue(PowerStateBlock.STATE) == PowerState.OFF,
                "Expected OFF safehouse_generator at " + GENERATOR_POS + ", got " + genState);
        h.assertBlockPresent(expectedCamo, origin.offset(7, 4, 4));
        h.assertBlockPresent(MilitaryBlocks.FIELD_STOVE.get(), origin.offset(4, 1, 7));
        h.assertBlockPresent(MilitaryBlocks.MESS_TABLE.get(), origin.offset(10, 1, 7));
        h.assertBlockPresent(MilitaryBlocks.RATION_BOX.get(), origin.offset(4, 1, 14));
        h.assertBlockPresent(MilitaryBlocks.MILITARY_HOSPITAL_BED_HEAD.get(), origin.offset(17, 2, 8));
        h.assertBlockPresent(MilitaryBlocks.VITAL_MONITOR.get(), origin.offset(16, 2, 9));
        h.assertBlockPresent(MilitaryBlocks.FIRST_AID_KIT.get(), origin.offset(14, 2, 8));
        h.assertBlockPresent(MilitaryBlocks.STEEL_FOOTLOCKER.get(), origin.offset(16, 2, 12));
        h.assertBlockPresent(MilitaryBlocks.EQUIPMENT_CRATE.get(), origin.offset(17, 2, 14));

        // Verify connected perimeter wire-mesh fence properties & outward-hugging roof railing facing
        var northFence = h.getBlockState(origin.offset(3, 1, 2));
        h.assertTrue(northFence.is(MilitaryBlocks.WIRE_MESH_FENCE.get())
                && northFence.getValue(WireMeshFenceBlock.EAST)
                && northFence.getValue(WireMeshFenceBlock.WEST)
                && !northFence.getValue(WireMeshFenceBlock.NORTH)
                && !northFence.getValue(WireMeshFenceBlock.SOUTH),
                "North perimeter wire_mesh_fence missing E-W baked connections: " + northFence);
        var westFence = h.getBlockState(origin.offset(1, 1, 5));
        h.assertTrue(westFence.is(MilitaryBlocks.WIRE_MESH_FENCE.get())
                && westFence.getValue(WireMeshFenceBlock.NORTH)
                && westFence.getValue(WireMeshFenceBlock.SOUTH)
                && !westFence.getValue(WireMeshFenceBlock.EAST)
                && !westFence.getValue(WireMeshFenceBlock.WEST),
                "West perimeter wire_mesh_fence missing N-S baked connections: " + westFence);
        var northRail = h.getBlockState(origin.offset(6, 7, 6));
        h.assertTrue(northRail.is(MilitaryBlocks.CATWALK_RAILING.get())
                && northRail.getValue(HorizontalPropBlock.FACING) == Direction.SOUTH,
                "North roof railing must face SOUTH to sit flush on outer roof rim: " + northRail);

        // Silent high-visibility safe-zone markers: rooftop 'H' helipad, tethered balloon, flagpole
        h.assertBlockPresent(Blocks.WHITE_CONCRETE, origin.offset(7, 6, 11));
        h.assertBlockPresent(Blocks.CHAIN, origin.offset(16, 12, 11));
        h.assertBlockPresent(Blocks.WHITE_CONCRETE, origin.offset(16, 21, 11));
        h.assertBlockPresent(Blocks.IRON_BARS, origin.offset(18, 14, 7));
        h.assertBlockPresent(Blocks.LIME_WOOL, origin.offset(17, 15, 7));

        // Zero fixed weapons & zero exterior floodlights (avoids luring infected by light/sound)
        for (int y = 0; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    Block block = h.getBlockState(origin.offset(x, y, z)).getBlock();
                    h.assertFalse(
                            block == MilitaryBlocks.HEAVY_MACHINE_GUN.get()
                                    || block == MilitaryBlocks.MORTAR.get()
                                    || block == MilitaryBlocks.AUTO_TURRET.get(),
                            "Safehouse must not contain fixed weapon at " + x + "," + y + "," + z);
                    h.assertFalse(block == MilitaryBlocks.FLOODLIGHT.get(),
                            "Safehouse should not emit bright exterior floodlight at " + x + "," + y + "," + z);
                }
            }
        }

        // Generator clearance (front + lateral side open) & locked sanctuary vault checks
        StructureTestHelper.assertGeneratorClearance(h, origin, GENERATOR_POS, Direction.WEST);
        StructureTestHelper.assertLockedRoomSealed(h, origin, size, new BlockPos(15, 2, 11));
        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(10, 1, 4), List.of(
                new BlockPos(7, 1, 4),
                new BlockPos(19, 1, 17),
                new BlockPos(7, 7, 11),
                new BlockPos(2, 1, 10)
        ));
        StructureTestHelper.assertLockedDoorAndExitWork(
                h, origin,
                new BlockPos(13, 2, 13),
                new BlockPos(14, 3, 12),
                FacilityItems.STOREROOM_KEY.get(),
                FacilityItems.ARMORY_KEY.get(),
                false,
                BlockPos.ZERO);

        // Safehouse contract: clearing mob-breakable obstacles lets a zombie outside the gate path to the generator
        StructureTestHelper.assertZombieReachesGenerator(
                h, origin, size, new BlockPos(7, 1, 0), GENERATOR_POS, Direction.WEST);
    }
}
