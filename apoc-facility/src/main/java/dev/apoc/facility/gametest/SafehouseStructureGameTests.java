package dev.apoc.facility.gametest;

import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.WireMeshFenceBlock;
import dev.apoc.facility.safehouse.RepellerBlock;
import dev.apoc.facility.safehouse.SafehouseGateBlock;
import dev.apoc.facility.worldgen.OtherModsProcessor;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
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

    /**
     * Other mods' blocks: a swap whose mod is there takes its place in the template, turned with it; one whose mod is
     * not leaves the template's block. Where the safehouse keeps room for them: the middle of its pad, and two cells of
     * its hall with their backs to a wall and room in front.
     */
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void otherModsBlocksTakeTheirPlaces(GameTestHelper h) {
        StructureTemplate template = h.getLevel().getStructureManager().get(ApocFacility.id("safehouse/woodland")).orElseThrow();
        StructurePlaceSettings turned = new StructurePlaceSettings().setKnownShape(true).setRotation(Rotation.CLOCKWISE_90);
        BlockPos cell = new BlockPos(7, 1, 15), pad = new BlockPos(7, 6, 11);
        BlockPos foot = new BlockPos(10, 1, 10), head = new BlockPos(10, 1, 9);
        turned.addProcessor(new OtherModsProcessor(List.of(
                swap(cell, "minecraft:furnace", "north"),
                swap(pad, "apoc_nowhere:nothing", "north"),
                swapBed(foot, "minecraft:white_bed", "north", "foot"),
                swapBed(head, "minecraft:white_bed", "north", "head"))));
        BlockPos origin = h.absolutePos(new BlockPos(30, 1, 5));
        template.placeInWorld(h.getLevel(), origin, origin, turned, h.getLevel().random, Block.UPDATE_CLIENTS);
        var furnace = h.getLevel().getBlockState(origin.offset(StructureTemplate.calculateRelativePosition(turned, cell)));
        h.assertTrue(furnace.is(Blocks.FURNACE) && furnace.getValue(FurnaceBlock.FACING) == Direction.EAST, "not a furnace turned east: " + furnace);
        var floor = h.getLevel().getBlockState(origin.offset(StructureTemplate.calculateRelativePosition(turned, pad)));
        h.assertTrue(floor.is(Blocks.WHITE_CONCRETE), "a block of no mod's left " + floor);
        var placedFoot = h.getLevel().getBlockState(origin.offset(StructureTemplate.calculateRelativePosition(turned, foot)));
        var placedHead = h.getLevel().getBlockState(origin.offset(StructureTemplate.calculateRelativePosition(turned, head)));
        h.assertTrue(placedFoot.is(Blocks.WHITE_BED) && placedFoot.getValue(BedBlock.FACING) == Direction.EAST
                && placedFoot.getValue(BedBlock.PART) == BedPart.FOOT, "bed foot not turned east: " + placedFoot);
        h.assertTrue(placedHead.is(Blocks.WHITE_BED) && placedHead.getValue(BedBlock.FACING) == Direction.EAST
                && placedHead.getValue(BedBlock.PART) == BedPart.HEAD, "bed head not turned east: " + placedHead);
        h.succeed();
    }

    /** A block of another mod's comes with the data the list says. */
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void otherModsBlocksHaveTheirData(GameTestHelper h) {
        StructureTemplate template = h.getLevel().getStructureManager().get(ApocFacility.id("safehouse/woodland")).orElseThrow();
        BlockPos cell = new BlockPos(7, 1, 15);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("Lock", "its own");
        StructurePlaceSettings settings = new StructurePlaceSettings().setKnownShape(true);
        settings.addProcessor(new OtherModsProcessor(List.of(new OtherModsProcessor.Swap(cell, swap(cell, "minecraft:barrel", "up").state(), Optional.of(nbt)))));
        BlockPos origin = h.absolutePos(new BlockPos(0, 1, 0));
        template.placeInWorld(h.getLevel(), origin, origin, settings, h.getLevel().random, Block.UPDATE_CLIENTS);
        BlockEntity barrel = h.getLevel().getBlockEntity(origin.offset(cell));
        h.assertTrue(barrel != null && barrel.saveWithoutMetadata(h.getLevel().registryAccess()).getString("Lock").equals("its own"), "its data is not its own");
        h.succeed();
    }

    /**
     * Where bandits come, in the strongpoint and the base: in the open air of the template, saying which and how many; and the
     * building is made with them. Where the boss squad may come (the lead, 2026-12-17): once in the strongpoint, once in the
     * base, as likely as it says, from as far as it says.
     */
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void banditsHaveTheirPlaces(GameTestHelper h) {
        var lists = h.getLevel().registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST);
        for (String theme : List.of("woodland", "desert")) {
            Map<String, String> places = Map.of("strongpoint_" + theme, "strongpoint/" + theme, "strongpoint_" + theme + "_ruined", "strongpoint/" + theme,
                    "military_base/tile_1_1_0", "military_base/" + theme + "/tile_1_1_0", "military_base/tile_0_1_1", "military_base/" + theme + "/tile_0_1_1",
                    "military_base/tile_2_1_1", "military_base/" + theme + "/tile_2_1_1");
            var pools = h.getLevel().registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
            places.forEach((list, in) -> {
                var pool = pools.getOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL, ApocFacility.id(in)));
                String made = StructureTemplatePool.DIRECT_CODEC.encodeStart(h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), pool).getOrThrow().toString();
                h.assertTrue(made.contains("\"" + ApocFacility.id(list) + "\""), in + " is made as " + made);
                var processors = lists.getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, ApocFacility.id(list))).value().list();
                List<OtherModsProcessor.Swap> markers = processors.stream().filter(OtherModsProcessor.class::isInstance).flatMap(p -> ((OtherModsProcessor) p).swaps().stream()).toList();
                h.assertTrue(markers.stream().allMatch(m -> m.state().getString("Name").equals("apoc_raid:spawn_marker")), list + " has " + markers);
                List<CompoundTag> bandits = markers.stream().map(m -> m.nbt().orElseThrow()).filter(n -> n.getString("pool").startsWith("apoc_mobs:bandits/")).toList();
                List<CompoundTag> squads = markers.stream().map(m -> m.nbt().orElseThrow()).filter(n -> n.getString("pool").equals("apoc_mobs:bosses/goons")).toList();
                h.assertTrue(bandits.size() == 1 && bandits.getFirst().contains("count") && bandits.getFirst().contains("radius"), list + " says " + bandits);
                boolean squad = list.startsWith("strongpoint") || list.equals("military_base/tile_1_1_0");
                h.assertTrue(squads.size() == (squad ? 1 : 0) && bandits.size() + squads.size() == markers.size(), list + " has squads " + squads);
                if (squad) h.assertTrue(squads.getFirst().getFloat("chance") > 0 && squads.getFirst().getFloat("chance") < 1 && squads.getFirst().getInt("reach") > 48, list + " says " + squads);
                StructureTemplate template = h.getLevel().getStructureManager().get(ApocFacility.id(in)).orElseThrow();
                for (OtherModsProcessor.Swap marker : markers) {
                    BlockPos at = marker.at();
                    h.assertTrue(template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.AIR).stream().anyMatch(b -> b.pos().equals(at)), in + " has no air at " + at);
                }
            });
        }
        h.succeed();
    }

    /** The places the safehouse's own list of them has. */
    @GameTest(template = "gametest/empty_48", batch = "structures")
    public static void theSafehouseHasRoomForThem(GameTestHelper h) {
        var lists = h.getLevel().registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST);
        var list = lists.getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, ApocFacility.id("safehouse"))).value();
        List<OtherModsProcessor.Swap> swaps = list.list().stream().filter(OtherModsProcessor.class::isInstance)
                .flatMap(p -> ((OtherModsProcessor) p).swaps().stream()).toList();
        h.assertTrue(swaps.size() == 5, "not five swaps but " + swaps);
        OtherModsProcessor.Swap bedFoot = swaps.get(3), bedHead = swaps.get(4);
        h.assertTrue(bedFoot.state().getString("Name").equals("apoc_medical:folding_surgery_bed")
                && bedFoot.state().getCompound("Properties").getString("facing").equals("north")
                && bedFoot.state().getCompound("Properties").getString("part").equals("foot"),
                "fourth swap must be folding_surgery_bed foot facing north: " + bedFoot);
        h.assertTrue(bedHead.state().getString("Name").equals("apoc_medical:folding_surgery_bed")
                && bedHead.state().getCompound("Properties").getString("facing").equals("north")
                && bedHead.state().getCompound("Properties").getString("part").equals("head")
                && bedFoot.at().north().equals(bedHead.at()),
                "fifth swap must be folding_surgery_bed head north of foot: " + bedHead);
        List<BlockPos> places = swaps.stream().map(OtherModsProcessor.Swap::at).toList();
        for (String variant : List.of("woodland", "desert")) {
            BlockPos origin = new BlockPos(0, 1, 0);
            StructureTestHelper.placeStructure(h, ApocFacility.id("safehouse/" + variant), origin, Blocks.GRASS_BLOCK);
            BlockPos pad = places.get(0);
            h.assertBlockPresent(Blocks.WHITE_CONCRETE, origin.offset(pad));
            for (BlockPos at : BlockPos.betweenClosed(pad.offset(-3, 1, -3), pad.offset(3, 3, 3))) h.assertBlockPresent(Blocks.AIR, origin.offset(at));
            for (BlockPos cell : places.subList(1, 3)) {
                for (BlockPos at : List.of(cell, cell.above(), cell.north(), cell.north().above())) h.assertBlockPresent(Blocks.AIR, origin.offset(at));
                for (BlockPos at : List.of(cell.below(), cell.south())) {
                    h.assertTrue(h.getBlockState(origin.offset(at)).isSolidRender(h.getLevel(), h.absolutePos(origin.offset(at))), "nothing solid at " + at);
                }
            }
            for (BlockPos cell : places.subList(3, 5)) {
                for (BlockPos at : List.of(cell, cell.above(), cell.west(), cell.west().above())) h.assertBlockPresent(Blocks.AIR, origin.offset(at));
                for (BlockPos at : List.of(cell.below(), cell.east())) {
                    h.assertTrue(h.getBlockState(origin.offset(at)).isSolidRender(h.getLevel(), h.absolutePos(origin.offset(at))), "nothing solid at " + at);
                }
            }
        }
        h.succeed();
    }

    private static OtherModsProcessor.Swap swapBed(BlockPos at, String block, String facing, String part) {
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", facing);
        properties.putString("part", part);
        CompoundTag state = new CompoundTag();
        state.putString("Name", block);
        state.put("Properties", properties);
        return new OtherModsProcessor.Swap(at, state);
    }

    private static OtherModsProcessor.Swap swap(BlockPos at, String block, String facing) {
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", facing);
        CompoundTag state = new CompoundTag();
        state.putString("Name", block);
        state.put("Properties", properties);
        return new OtherModsProcessor.Swap(at, state);
    }

    private static void assertPowered(GameTestHelper h, BlockPos origin, boolean on) {
        for (BlockPos panel : BlockPos.betweenClosed(7, 1, 2, 8, 2, 2)) {
            var gate = h.getBlockState(origin.offset(panel));
            h.assertTrue(gate.is(FacilityBlocks.SAFEHOUSE_GATE.get()) && gate.getValue(SafehouseGateBlock.OPEN) != on
                    && gate.getValue(SafehouseGateBlock.TOP) == (panel.getY() == 2), "power " + on + ", the gate at " + panel + " is " + gate);
        }
        for (BlockPos fence : List.of(new BlockPos(3, 1, 2), new BlockPos(20, 2, 19), new BlockPos(1, 2, 5), new BlockPos(21, 1, 18))) {
            var state = h.getBlockState(origin.offset(fence));
            h.assertTrue(state.is(MilitaryBlocks.WIRE_MESH_FENCE.get()) && state.getValue(WireMeshFenceBlock.LIVE) == on,
                    "power " + on + ", the fence at " + fence + " is " + state);
        }
        var repeller = h.getBlockState(origin.offset(14, 7, 8));
        h.assertTrue(repeller.is(FacilityBlocks.INFECTED_REPELLER.get()) && repeller.getValue(RepellerBlock.POWERED) == on,
                "power " + on + ", the repeller is " + repeller);
    }

    private static void validateVariant(
            GameTestHelper h, String variant, String structureName, Block groundFill, Block expectedCamo) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(structureName));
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
        var bedHead = h.getBlockState(origin.offset(17, 2, 8));
        var bedFoot = h.getBlockState(origin.offset(16, 2, 8));
        h.assertTrue(bedHead.is(MilitaryBlocks.MILITARY_HOSPITAL_BED_HEAD.get())
                && bedHead.getValue(HorizontalPropBlock.FACING) == Direction.EAST
                && bedFoot.is(MilitaryBlocks.MILITARY_HOSPITAL_BED_FOOT.get())
                && bedFoot.getValue(HorizontalPropBlock.FACING) == Direction.EAST,
                "Hospital bed pair at (16..17,2,8) must both face EAST: head=" + bedHead + " foot=" + bedFoot);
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

        // The gate stands open, and the fence and the repeller are dead, until the generator is started
        assertPowered(h, origin, false);
        h.setBlock(origin.offset(GENERATOR_POS), genState.setValue(PowerStateBlock.STATE, PowerState.ON));
        assertPowered(h, origin, true);
        h.setBlock(origin.offset(GENERATOR_POS), genState);
        assertPowered(h, origin, false);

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
