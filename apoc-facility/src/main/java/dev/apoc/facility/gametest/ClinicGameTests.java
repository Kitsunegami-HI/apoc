package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.medical.AmbulanceBlock;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.RuinProcessor;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import java.util.Map;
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

/** Validates unlocked T1 {@code clinic} woodland and desert variants, 30-cell ambulance integrity, walkability, and ruin survival. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ClinicGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";

    private ClinicGameTests() {}

    @GameTest(template = AREA, batch = BATCH)
    public static void clinicWoodlandValidates(GameTestHelper h) {
        validateVariant(h, "woodland", "clinic", Blocks.GRASS_BLOCK);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void clinicDesertValidates(GameTestHelper h) {
        validateVariant(h, "desert", "clinic_desert", Blocks.SAND);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void clinicSurvivesRuinIntactly(GameTestHelper h) {
        AmbulanceBlock ambulance = MedicalBlocks.AMBULANCE.get();
        for (String variant : List.of("woodland", "desert")) {
            String id = "clinic/" + variant;
            BlockPos origin = new BlockPos(0, 1, 0);
            Map<BlockPos, BlockState> processed = RuinGameTests.place(
                    h, id, origin, new StructurePlaceSettings().addProcessor(new RuinProcessor(3)), null);

            BlockPos absAmbOrigin = h.absolutePos(origin.offset(12, 1, 21));
            BlockState nose = h.getLevel().getBlockState(absAmbOrigin);
            h.assertTrue(ambulance.isWhole(h.getLevel(), absAmbOrigin, nose),
                    id + ": wrecked ambulance must remain intact after RuinProcessor");
            h.assertTrue(processed.values().stream().noneMatch(s -> s.hasProperty(PowerState.STATE) && s.getValue(PowerState.STATE) == PowerState.ON),
                    id + ": ruin processor should disable all lights and medical machines");
        }
        h.succeed();
    }

    private static void validateVariant(GameTestHelper h, String variant, String structureName, Block groundFill) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
        BlockPos origin = new BlockPos(0, 1, 0);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("clinic/" + variant), origin, groundFill);

        // Key clinical, quarantine, bio-lab, and utility blocks
        h.assertBlockPresent(MedicalBlocks.QUARANTINE_TARP_ROOF.get(), origin.offset(16, 6, 17));
        h.assertBlockPresent(MedicalBlocks.HOSPITAL_SWING_DOOR.get(), origin.offset(15, 2, 15));
        h.assertBlockPresent(MedicalBlocks.HOSPITAL_SWING_DOOR.get(), origin.offset(12, 2, 6));
        h.assertBlockPresent(MedicalBlocks.RECEPTION_COUNTER.get(), origin.offset(17, 2, 14));
        h.assertBlockPresent(MedicalBlocks.LAB_MICROSCOPE_SET.get(), origin.offset(5, 3, 9));
        h.assertBlockPresent(MedicalBlocks.LAB_CENTRIFUGE.get(), origin.offset(6, 3, 9));
        h.assertBlockPresent(MedicalBlocks.XRAY_LIGHTBOX.get(), origin.offset(4, 3, 10));
        h.assertBlockPresent(MedicalBlocks.SCRUB_SINK.get(), origin.offset(4, 2, 14));
        h.assertBlockPresent(MedicalBlocks.HOSPITAL_WARD_BED_HEAD.get(), origin.offset(22, 2, 3));
        h.assertBlockPresent(MilitaryBlocks.FIELD_OPERATING_TABLE.get(), origin.offset(24, 2, 12));
        h.assertBlockPresent(MilitaryBlocks.SURGICAL_LAMP.get(), origin.offset(24, 5, 12));
        h.assertBlockPresent(MedicalBlocks.HEPA_AIR_SCRUBBER.get(), origin.offset(21, 7, 5));
        h.assertBlockPresent(MilitaryBlocks.FIELD_GENERATOR.get(), origin.offset(30, 1, 10));

        // Complete 30-cell 2x3x5 wrecked ambulance facing east
        ServerLevel level = h.getLevel();
        AmbulanceBlock ambulance = MedicalBlocks.AMBULANCE.get();
        BlockPos absAmbOrigin = h.absolutePos(origin.offset(12, 1, 21));
        BlockState nose = level.getBlockState(absAmbOrigin);
        h.assertTrue(nose.is(ambulance) && nose.getValue(WreckVehicleBlock.FACING) == Direction.EAST
                        && nose.getValue(AmbulanceBlock.PART) == 0,
                "Clinic ambulance nose missing at " + absAmbOrigin + ": " + nose);
        h.assertTrue(ambulance.isWhole(level, absAmbOrigin, nose), "Clinic ambulance is missing cells");

        // 10 unlocked searchable containers, zero locked doors/readers/buttons, zero fixed weapons
        BlockPos absOrigin = h.absolutePos(origin);
        int containers = 0;
        for (int y = 0; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    BlockState state = level.getBlockState(absOrigin.offset(x, y, z));
                    Block blk = state.getBlock();
                    h.assertFalse(blk == MilitaryBlocks.HEAVY_MACHINE_GUN.get()
                                    || blk == MilitaryBlocks.MORTAR.get()
                                    || blk == MilitaryBlocks.AUTO_TURRET.get(),
                            "Clinic must not contain fixed weapon at " + x + "," + y + "," + z);
                    h.assertFalse(blk instanceof SecurityDoorBlock
                                    || blk == FacilityBlocks.KEYCARD_READER.get()
                                    || blk instanceof EmergencyExitButtonBlock,
                            "T1 clinic must not contain locks at " + x + "," + y + "," + z);
                    if (KeycardGameTests.isContainer(state)) {
                        containers++;
                    }
                }
            }
        }
        h.assertTrue(containers == 10, "Expected 10 unlocked containers, got " + containers);

        // Full walkability from roadside driveway through every room (including pharmacy), side pad, and roof
        StructureTestHelper.assertReachable(h, origin, size, new BlockPos(15, 1, 22), List.of(
                new BlockPos(15, 2, 13),  // Triage lobby
                new BlockPos(8, 2, 11),   // Consultation & X-ray lab
                new BlockPos(8, 2, 5),    // NW staff & sterilization corridor
                new BlockPos(16, 2, 5),   // Open pharmacy interior
                new BlockPos(26, 2, 5),   // NE observation ward
                new BlockPos(24, 2, 10),  // SE trauma bay
                new BlockPos(31, 1, 10),  // East generator pad
                new BlockPos(5, 2, 1),    // North staff exit landing
                new BlockPos(23, 7, 6)    // Rooftop HVAC & transit case
        ));
    }
}
