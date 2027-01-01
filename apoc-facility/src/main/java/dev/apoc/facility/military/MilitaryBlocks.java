package dev.apoc.facility.military;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.light.LampBlock;
import dev.apoc.facility.light.LampKind;
import dev.apoc.facility.manor.ManorBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.facility.weapon.BallTurretBlock;
import dev.apoc.facility.weapon.BallTurretItem;
import dev.apoc.facility.weapon.BallTurretPartBlock;
import dev.apoc.facility.weapon.EmplacementBlock;
import dev.apoc.facility.weapon.EmplacementKind;
import dev.apoc.facility.weapon.HeavyMachineGunBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Separate registry for Phase-1 military fortifications, four military container props, camp/ventilation,
 * power/comms/lighting, interiors, and overrun decals. Kept isolated from {@code FacilityBlocks} so security and
 * military PRs do not conflict.
 */
public final class MilitaryBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocFacility.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocFacility.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocFacility.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);
    private static final List<DeferredBlock<? extends Block>> TAB_ORDER = new ArrayList<>();

    public static final DeferredHolder<SoundEvent, SoundEvent> RAIL_MOTOR_SHUTOFF =
            SOUNDS.register("rail_motor.shutoff", () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("rail_motor.shutoff")));
    public static final DeferredHolder<SoundEvent, SoundEvent> RAIL_MOTOR_BREAK =
            SOUNDS.register("rail_motor.break", () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("rail_motor.break")));
    public static final DeferredHolder<SoundEvent, SoundEvent> CEILING_RAIL_BREAK =
            SOUNDS.register("ceiling_rail.break", () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("ceiling_rail.break")));

    // --- 1. Field fortifications & checkpoints (13 blocks; ONLY sandbag drops itself) ------------------------------
    public static final DeferredBlock<SandbagBlock> SANDBAG = reg("sandbag",
            () -> new SandbagBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND).strength(1.5f, 6.0f).sound(SoundType.SAND).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> GABION_BARRIER = reg("gabion_barrier",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.GABION,
                    prop(MapColor.SAND, 4.0f, 12.0f, SoundType.GRAVEL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> JERSEY_BARRIER = reg("jersey_barrier",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.JERSEY_BARRIER,
                    prop(MapColor.STONE, 3.5f, 10.0f, SoundType.STONE).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CZECH_HEDGEHOG = reg("czech_hedgehog",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CZECH_HEDGEHOG,
                    prop(MapColor.METAL, 4.5f, 10.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<RazorWireBlock> RAZOR_WIRE = reg("razor_wire",
            () -> new RazorWireBlock(prop(MapColor.METAL, 1.0f, 2.0f, SoundType.CHAIN).noCollission().noOcclusion()));
    public static final DeferredBlock<WireMeshFenceBlock> WIRE_MESH_FENCE = reg("wire_mesh_fence",
            () -> new WireMeshFenceBlock(prop(MapColor.METAL, 2.0f, 4.0f, SoundType.CHAIN).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WIRE_MESH_TOP = reg("wire_mesh_top",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WIRE_MESH_TOP,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.CHAIN).noOcclusion()));
    public static final DeferredBlock<BarrierGateBlock> BARRIER_GATE = reg("barrier_gate",
            () -> new BarrierGateBlock(prop(MapColor.COLOR_YELLOW, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<BarrierGatePoleBlock> BARRIER_GATE_POLE = reg("barrier_gate_pole",
            () -> new BarrierGatePoleBlock(prop(MapColor.COLOR_RED, 1.0f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> TRAFFIC_BARRIER = reg("traffic_barrier",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TRAFFIC_BARRIER,
                    prop(MapColor.COLOR_YELLOW, 1.0f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<Block> WARNING_BLOCK = reg("warning_block",
            () -> new Block(material(MapColor.COLOR_YELLOW, 2.5f, 6.0f, SoundType.STONE)));
    public static final DeferredBlock<HorizontalPropBlock> BALLISTIC_SHIELD_WALL = reg("ballistic_shield_wall",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BALLISTIC_SHIELD,
                    prop(MapColor.METAL, 2.5f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WARNING_POST = reg("warning_post",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WARNING_POST,
                    prop(MapColor.COLOR_ORANGE, 0.5f, 2.0f, SoundType.METAL).noOcclusion()));

    // --- 2. Military containers (appearance & facing only; 2-long weapon_case uses 2 distinct IDs) -------------------
    public static final DeferredBlock<ContainerPropBlock> EQUIPMENT_CRATE = reg("equipment_crate",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> AMMO_CRATE = reg("ammo_crate",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.AMMO_CRATE,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> WEAPON_CASE_LEFT = reg("weapon_case_left",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.WEAPON_CASE,
                    prop(MapColor.COLOR_BLACK, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> WEAPON_CASE_RIGHT = reg("weapon_case_right",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.WEAPON_CASE,
                    prop(MapColor.COLOR_BLACK, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> TRANSIT_CASE = reg("transit_case",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.TRANSIT_CASE,
                    prop(MapColor.COLOR_BLACK, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));

    // --- 3. Camp, shelter, cladding & ventilation (canopy & tents carry solid collision for ash-storm shelter) ------
    public static final DeferredBlock<HorizontalPropBlock> CAMOUFLAGE_NET = reg("camouflage_net",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CANOPY_THIN,
                    prop(MapColor.COLOR_GREEN, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MILITARY_TENT_ROOF = reg("military_tent_roof",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TENT_ROOF,
                    prop(MapColor.COLOR_GREEN, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<TentWallBlock> MILITARY_TENT_WALL = reg("military_tent_wall",
            () -> new TentWallBlock(prop(MapColor.COLOR_GREEN, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> DESERT_CAMOUFLAGE_NET = reg("desert_camouflage_net",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CANOPY_THIN,
                    prop(MapColor.SAND, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> DESERT_TENT_ROOF = reg("desert_tent_roof",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TENT_ROOF,
                    prop(MapColor.SAND, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<TentWallBlock> DESERT_TENT_WALL = reg("desert_tent_wall",
            () -> new TentWallBlock(prop(MapColor.SAND, 0.8f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CORRUGATED_SHEET = reg("corrugated_sheet",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.METAL, 1.5f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<Block> WEATHERED_CONCRETE = reg("weathered_concrete",
            () -> new Block(material(MapColor.STONE, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<SlabBlock> WEATHERED_CONCRETE_SLAB = reg("weathered_concrete_slab",
            () -> new SlabBlock(material(MapColor.STONE, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> WEATHERED_CONCRETE_STAIRS = reg("weathered_concrete_stairs",
            () -> new StairBlock(WEATHERED_CONCRETE.get().defaultBlockState(),
                    material(MapColor.STONE, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<WallBlock> WEATHERED_CONCRETE_WALL = reg("weathered_concrete_wall",
            () -> new WallBlock(material(MapColor.STONE, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<HorizontalPropBlock> METAL_CATWALK = reg("metal_catwalk",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CATWALK,
                    prop(MapColor.METAL, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CATWALK_RAILING = reg("catwalk_railing",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CATWALK_RAILING,
                    prop(MapColor.METAL, 1.5f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<BoardedWindowBlock> BOARDED_WINDOW = reg("boarded_window",
            () -> new BoardedWindowBlock(prop(MapColor.WOOD, 1.5f, 3.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> VENT_DUCT = reg("vent_duct",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL)));
    public static final DeferredBlock<HorizontalPropBlock> VENT_GRATE = reg("vent_grate",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_PLATE, true,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> EXHAUST_FAN = reg("exhaust_fan",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_PLATE, true, false,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<Block> BUNKER_DADO_CONCRETE = reg("bunker_dado_concrete",
            () -> new Block(material(MapColor.COLOR_CYAN, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<StairBlock> BUNKER_DADO_CONCRETE_STAIRS = reg("bunker_dado_concrete_stairs",
            () -> new StairBlock(BUNKER_DADO_CONCRETE.get().defaultBlockState(),
                    material(MapColor.COLOR_CYAN, 3.0f, 8.0f, SoundType.STONE)));
    public static final DeferredBlock<WireMeshFenceBlock> RUSTED_IRON_GRATE = reg("rusted_iron_grate",
            () -> new WireMeshFenceBlock(prop(MapColor.COLOR_BROWN, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HeavyBunkerDoorBlock> HEAVY_BUNKER_DOOR = reg("heavy_bunker_door",
            () -> new HeavyBunkerDoorBlock(prop(MapColor.METAL, 4.0f, 12.0f, SoundType.NETHERITE_BLOCK).noOcclusion()));
    public static final DeferredBlock<BulkheadDoorBlock.TwoByThree> HERMETIC_BLAST_DOOR = reg("hermetic_blast_door",
            () -> new BulkheadDoorBlock.TwoByThree(bulkheadDoor(MapColor.COLOR_CYAN)));
    public static final DeferredBlock<BulkheadDoorBlock.ThreeByThree> HEAVY_BULKHEAD_DOOR = reg("heavy_bulkhead_door",
            () -> new BulkheadDoorBlock.ThreeByThree(bulkheadDoor(MapColor.METAL)));
    public static final DeferredBlock<HorizontalPropBlock> BUNKER_WALL_PIPES = reg("bunker_wall_pipes",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_PIPES, true,
                    prop(MapColor.METAL, 1.2f, 3.0f, SoundType.METAL).noCollission().noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BUNKER_CABLE_TRAY = reg("bunker_cable_tray",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.CABLE_TRAY, false,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noCollission().noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BLAST_VENT_CLUSTER = reg("blast_vent_cluster",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL, false,
                    prop(MapColor.STONE, 3.0f, 8.0f, SoundType.METAL)));

    // --- 4. Power, comms, sensors & lighting (unified on/off/broken; zero NoiseEvent; constant light on beacon) ---
    public static final DeferredBlock<PowerStateBlock> FIELD_GENERATOR = reg("field_generator",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.GENERATOR, false, false,
                    prop(MapColor.COLOR_GREEN, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> TRAILER_GENERATOR = reg("trailer_generator",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.FULL, false, false,
                    prop(MapColor.COLOR_GREEN, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> RADIO_STATION = reg("radio_station",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CONSOLE, false, true,
                    litProp(MapColor.METAL, 1.5f, 4.0f, SoundType.METAL, 3).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> COMMS_ANTENNA = reg("comms_antenna",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.ANTENNA,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> BROADCAST_SPEAKER = reg("broadcast_speaker",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.SPEAKER, true, false,
                    prop(MapColor.METAL, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> FLOODLIGHT = reg("floodlight",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.FLOODLIGHT, false, true,
                    litProp(MapColor.COLOR_YELLOW, 0.5f, 2.0f, SoundType.METAL, 15).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> INDUSTRIAL_LAMP = reg("industrial_lamp",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CEILING_LAMP, false, true,
                    flickeringProp(MapColor.METAL, 0.5f, 2.0f, SoundType.METAL, 13).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> EMERGENCY_BEACON = reg("emergency_beacon",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.BEACON, true, true,
                    flickeringProp(MapColor.COLOR_RED, 0.5f, 2.0f, SoundType.GLASS, 10).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> EXIT_SIGN = reg("exit_sign",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_SIGN, true, true,
                    litProp(MapColor.COLOR_GREEN, 0.5f, 2.0f, SoundType.METAL, 6).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> SECURITY_CAMERA = reg("security_camera",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CAMERA, true, true,
                    prop(MapColor.METAL, 0.5f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> INFRARED_SENSOR = reg("infrared_sensor",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.SENSOR, true, true,
                    prop(MapColor.COLOR_BLACK, 0.5f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> ELECTRIC_BREAKER = reg("electric_breaker",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.BREAKER, true, true,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> SOVIET_GAUGE_PANEL = reg("soviet_gauge_panel",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true, true,
                    litProp(MapColor.COLOR_GREEN, 1.5f, 3.0f, SoundType.METAL, 3).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> BUNKER_WALL_CLOCK = reg("bunker_wall_clock",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.WALL_SIGN, true, true,
                    prop(MapColor.METAL, 0.8f, 2.0f, SoundType.METAL).noCollission().noOcclusion()));
    public static final DeferredBlock<CeilingRailBlock> CEILING_RAIL = reg("ceiling_rail",
            () -> new CeilingRailBlock(prop(MapColor.METAL, 50.0f, 1200.0f, SoundType.NETHERITE_BLOCK)
                    .requiresCorrectToolForDrops().noCollission().noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<RailMotorBlock> RAIL_MOTOR = reg("rail_motor",
            () -> new RailMotorBlock(prop(MapColor.COLOR_YELLOW, 50.0f, 1200.0f, SoundType.NETHERITE_BLOCK)
                    .requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK)
                    .lightLevel(s -> s.getValue(RailMotorBlock.POWERED) && !s.getValue(RailMotorBlock.BROKEN) ? 7 : 0)));

    // --- 5. Command, barracks, storage & field medical (2-tall locker uses 2 distinct IDs) --------------------------
    public static final DeferredBlock<HorizontalPropBlock> TACTICAL_MAP_TABLE = reg("tactical_map_table",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.COLOR_GREEN, 1.5f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BRIEFING_BOARD = reg("briefing_board",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true,
                    prop(MapColor.WOOD, 1.0f, 2.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> RUGGED_TERMINAL = reg("rugged_terminal",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.TERMINAL, false, true,
                    litProp(MapColor.COLOR_GREEN, 1.5f, 4.0f, SoundType.METAL, 5).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> SERVER_RACK = reg("server_rack",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.FULL, false, true,
                    litProp(MapColor.COLOR_BLACK, 2.5f, 6.0f, SoundType.METAL, 3)));
    public static final DeferredBlock<HorizontalPropBlock> BUNK_BED_FRAME = reg("bunk_bed_frame",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.LOW_FRAME,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FOLDING_TABLE = reg("folding_table",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.METAL, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<FoldingChairBlock> FOLDING_CHAIR = reg("folding_chair",
            () -> new FoldingChairBlock(prop(MapColor.METAL, 0.8f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<WeaponRackBlock> WEAPON_RACK = reg("weapon_rack",
            () -> new WeaponRackBlock(prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<IndustrialShelfBlock> INDUSTRIAL_SHELF = reg("industrial_shelf",
            () -> new IndustrialShelfBlock(prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> TALL_LOCKER_BOTTOM = reg("tall_locker_bottom",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> TALL_LOCKER_TOP = reg("tall_locker_top",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> OIL_DRUM = reg("oil_drum",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.BARREL,
                    prop(MapColor.COLOR_RED, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> SUPPLY_PALLET = reg("supply_pallet",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.PALLET,
                    prop(MapColor.WOOD, 1.0f, 2.0f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FIRE_EXTINGUISHER = reg("fire_extinguisher",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.EXTINGUISHER,
                    prop(MapColor.COLOR_RED, 0.8f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<MilitarySignBlock> MILITARY_SIGN = reg("military_sign",
            () -> new MilitarySignBlock(prop(MapColor.COLOR_YELLOW, 0.5f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> MAGITECH_CONDUIT = reg("magitech_conduit",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.CONDUIT, false, true,
                    litProp(MapColor.COLOR_PURPLE, 2.5f, 6.0f, SoundType.COPPER, 4).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FIELD_STRETCHER = reg("field_stretcher",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.STRETCHER,
                    prop(MapColor.COLOR_GREEN, 0.8f, 2.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MEDICAL_SCREEN = reg("medical_screen",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.THIN_WALL,
                    prop(MapColor.QUARTZ, 0.8f, 2.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> HAZMAT_RACK = reg("hazmat_rack",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.HAZMAT_RACK, true,
                    prop(MapColor.COLOR_YELLOW, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> IV_STAND = reg("iv_stand",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.IV_STAND,
                    prop(MapColor.METAL, 0.8f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> RATION_BOX = reg("ration_box",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.RATION_BOX,
                    prop(MapColor.WOOD, 0.6f, 1.5f, SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WATER_JERRYCAN = reg("water_jerrycan",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.JERRYCAN,
                    prop(MapColor.COLOR_GREEN, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FUEL_JERRYCAN = reg("fuel_jerrycan",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.JERRYCAN,
                    prop(MapColor.COLOR_RED, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> SLEEPING_BAG = reg("sleeping_bag",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.SLEEPING_BAG,
                    prop(MapColor.COLOR_GREEN, 0.5f, 1.0f, SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> FIRST_AID_KIT = reg("first_aid_kit",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FIRST_AID_KIT,
                    prop(MapColor.QUARTZ, 0.8f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> STEEL_FOOTLOCKER = reg("steel_footlocker",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FOOTLOCKER,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));

    // --- 5a. Fixed weapons & searchlight (4 IDs; multipart mount/head split) ---------------------------------------
    public static final DeferredBlock<FixedWeaponBlock> HEAVY_MACHINE_GUN = reg("heavy_machine_gun",
            () -> new HeavyMachineGunBlock(prop(MapColor.METAL, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<BallTurretBlock> ARK_AA_TURRET = regWithItem("ark_aa_turret",
            () -> new BallTurretBlock(false, turretProp()), b -> new BallTurretItem(b, new Item.Properties()));
    public static final DeferredBlock<BallTurretBlock> ARK_AA_TURRET_UNDERSLUNG = regWithItem("ark_aa_turret_underslung",
            () -> new BallTurretBlock(true, turretProp()), b -> new BallTurretItem(b, new Item.Properties()));
    public static final DeferredBlock<BallTurretPartBlock> ARK_AA_TURRET_PART = regBlockOnly("ark_aa_turret_part",
            () -> new BallTurretPartBlock(turretProp()));
    public static final DeferredBlock<FixedWeaponBlock> GRENADE_LAUNCHER = reg("grenade_launcher",
            () -> new EmplacementBlock(EmplacementKind.GRENADE_LAUNCHER, prop(MapColor.METAL, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<FixedWeaponBlock> MORTAR = reg("mortar",
            () -> new EmplacementBlock(EmplacementKind.MORTAR, prop(MapColor.METAL, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<FixedWeaponBlock> RECOILLESS_RIFLE = reg("recoilless_rifle",
            () -> new EmplacementBlock(EmplacementKind.RECOILLESS_RIFLE, prop(MapColor.METAL, 3.0f, 8.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<FixedWeaponBlock> AUTO_TURRET = reg("auto_turret",
            () -> new FixedWeaponBlock(HorizontalPropBlock.ShapePreset.AUTO_TURRET,
                    prop(MapColor.METAL, 3.5f, 9.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<LampBlock> SEARCHLIGHT = reg("searchlight",
            () -> new LampBlock(LampKind.SEARCHLIGHT, litProp(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL, 15).noOcclusion()));
    public static final DeferredBlock<MastPoleBlock> MAST_POLE = reg("mast_pole",
            () -> new MastPoleBlock(prop(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<LampBlock> MAST_HEAD = reg("mast_head",
            () -> new LampBlock(LampKind.MAST, litProp(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL, 15).noOcclusion()));

    // --- 5b. Armory / ordnance warehouse props (4 IDs) --------------------------------------------------------------
    public static final DeferredBlock<ContainerPropBlock> AMMO_SHELF = reg("ammo_shelf",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.COLOR_GREEN, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> ORDNANCE_RACK = reg("ordnance_rack",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.ORDNANCE_RACK,
                    prop(MapColor.METAL, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> GUN_WORKBENCH = reg("gun_workbench",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.METAL, 2.5f, 6.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> ARMOR_STAND_MILITARY = reg("armor_stand_military",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.ARMOR_STAND,
                    prop(MapColor.COLOR_GREEN, 1.5f, 4.0f, SoundType.METAL).noOcclusion()));

    // --- 5c. Military field hospital props (7 IDs; no red-cross symbols) --------------------------------------------
    public static final DeferredBlock<HorizontalPropBlock> MILITARY_HOSPITAL_BED_HEAD = reg("military_hospital_bed_head",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.HOSPITAL_BED,
                    prop(MapColor.COLOR_GREEN, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MILITARY_HOSPITAL_BED_FOOT = reg("military_hospital_bed_foot",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.HOSPITAL_BED,
                    prop(MapColor.COLOR_GREEN, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> FIELD_OPERATING_TABLE = reg("field_operating_table",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.OPERATING_TABLE,
                    prop(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> SURGICAL_LAMP = reg("surgical_lamp",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.SURGICAL_LAMP, false, true,
                    litProp(MapColor.METAL, 1.0f, 3.0f, SoundType.METAL, 14).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> MEDICINE_CABINET = reg("medicine_cabinet",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.LOCKER,
                    prop(MapColor.COLOR_GREEN, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> VITAL_MONITOR = reg("vital_monitor",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.VITAL_MONITOR, false, true,
                    litProp(MapColor.COLOR_GREEN, 1.5f, 3.0f, SoundType.METAL, 4).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> AUTOCLAVE_STERILIZER = reg("autoclave_sterilizer",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.AUTOCLAVE,
                    prop(MapColor.METAL, 2.0f, 5.0f, SoundType.METAL).noOcclusion()));

    // --- 5d. Military barracks living / mess / sanitation (9 IDs) ---------------------------------------------------
    public static final DeferredBlock<HorizontalPropBlock> MESS_TABLE = reg("mess_table",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TABLE,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MESS_BENCH = reg("mess_bench",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.MESS_BENCH,
                    prop(MapColor.METAL, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> CANTEEN_COUNTER = reg("canteen_counter",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FULL,
                    prop(MapColor.METAL, 2.5f, 5.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> WATER_DISPENSER_MILITARY = reg("water_dispenser_military",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WATER_DISPENSER,
                    prop(MapColor.COLOR_GREEN, 1.5f, 3.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<PowerStateBlock> FIELD_STOVE = reg("field_stove",
            () -> new PowerStateBlock(HorizontalPropBlock.ShapePreset.FIELD_STOVE, false, false,
                    litProp(MapColor.COLOR_BLACK, 2.5f, 6.0f, SoundType.METAL, 10).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BARRACKS_WASHBASIN = reg("barracks_washbasin",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WASHBASIN,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> BARRACKS_TOILET = reg("barracks_toilet",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.TOILET,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<HorizontalPropBlock> MILITARY_BULLETIN_BOARD = reg("military_bulletin_board",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.WALL_BOARD, true,
                    prop(MapColor.COLOR_GREEN, 1.0f, 2.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ContainerPropBlock> STEEL_WARDROBE = reg("steel_wardrobe",
            () -> new ContainerPropBlock(HorizontalPropBlock.ShapePreset.WARDROBE,
                    prop(MapColor.COLOR_GREEN, 2.0f, 6.0f, SoundType.METAL).noOcclusion()));

    // --- 6. Overrun / fallen damage & decals (all decals are noCollission + replaceable + noLootTable) ---------------
    public static final DeferredBlock<HorizontalPropBlock> FALLEN_DOOR = reg("fallen_door",
            () -> new HorizontalPropBlock(HorizontalPropBlock.ShapePreset.FALLEN_DOOR,
                    prop(MapColor.METAL, 2.0f, 4.0f, SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<SurfaceDecalBlock> BULLET_HOLES = reg("bullet_holes",
            () -> new SurfaceDecalBlock(decalProp()));
    public static final DeferredBlock<SurfaceDecalBlock> SURFACE_CRACKS = reg("surface_cracks",
            () -> new SurfaceDecalBlock(decalProp()));
    public static final DeferredBlock<FloorDecalBlock> BROKEN_GLASS_DEBRIS = reg("broken_glass_debris",
            () -> new FloorDecalBlock(decalProp()));
    public static final DeferredBlock<FloorDecalBlock> SCATTERED_PAPERS = reg("scattered_papers",
            () -> new FloorDecalBlock(decalProp()));
    public static final DeferredBlock<FloorDecalBlock> ASH_SCORCH_DECAL = reg("ash_scorch_decal",
            () -> new FloorDecalBlock(decalProp()));

    /**
     * The containers' block entity ({@link ContainerShellBlockEntity}): the props other mods search (apoc-raid, by its
     * data in {@code apoc_raid/searchable_block/}), and the industrial shelf.
     */
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<ContainerShellBlockEntity>> CONTAINER_ENTITY = BLOCK_ENTITIES.register("container",
            () -> BlockEntityType.Builder.of(ContainerShellBlockEntity::new, containers(EQUIPMENT_CRATE.get(), AMMO_CRATE.get(), WEAPON_CASE_LEFT.get(),
                    WEAPON_CASE_RIGHT.get(), TRANSIT_CASE.get(), TALL_LOCKER_BOTTOM.get(), TALL_LOCKER_TOP.get(), RATION_BOX.get(),
                    FIRST_AID_KIT.get(), STEEL_FOOTLOCKER.get(), AMMO_SHELF.get(), MEDICINE_CABINET.get(), STEEL_WARDROBE.get(),
                    INDUSTRIAL_SHELF.get(),
                    MedicalBlocks.PHARMACY_GLASS_CABINET.get(), MedicalBlocks.MEDICAL_REFRIGERATOR.get(),
                    MedicalBlocks.CRASH_CART.get(), MedicalBlocks.MEDICAL_FILE_CABINET.get(),
                    CommercialBlocks.SUPERMARKET_SHELF.get(), CommercialBlocks.HARDWARE_SHELF.get(),
                    CommercialBlocks.ELECTRONICS_SHELF.get(), CommercialBlocks.DISPLAY_COOLER.get(),
                    CommercialBlocks.VENDING_MACHINE.get(), CommercialBlocks.CHEST_FREEZER.get(),
                    CommercialBlocks.CASH_REGISTER_COUNTER.get(), CommercialBlocks.COMMERCIAL_SAFE.get(),
                    CommercialBlocks.PALLET_CARGO.get(),
                    CoastalBlocks.INDUSTRIAL_TOOLBOX.get(), CoastalBlocks.MECHANICAL_PARTS_CRATE.get(),
                    CoastalBlocks.MARINE_JUNCTION_CABINET.get(), CoastalBlocks.SHIPPING_CRATE.get(),
                    CoastalBlocks.EXPORT_SUPPLY_PALLET.get(), CoastalBlocks.CARGO_RACK.get(),
                    CoastalBlocks.CREW_LOCKER.get(), CoastalBlocks.CUSTOMS_FILE_CABINET.get(),
                    CoastalBlocks.CONTRABAND_CASE.get())).build(null));

    /** {@code named}, and those of the sets that know their own. */
    private static Block[] containers(Block... named) {
        return Stream.of(Stream.of(named), TownBlocks.TOWN.containers(), InteriorBlocks.INTERIOR.containers(), ManorBlocks.MANOR.containers(), LandBlocks.LAND.containers(), WildBlocks.WILD.containers(), SeaBlocks.SEA.containers()).flatMap(all -> all).toArray(Block[]::new);
    }

    private MilitaryBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }

    /** Those registered from {@code first} up to {@code end} (null: all the rest), for a creative mode tab. */
    public static void accept(CreativeModeTab.Output output, DeferredBlock<?> first, @Nullable DeferredBlock<?> end) {
        int to = end == null ? TAB_ORDER.size() : TAB_ORDER.indexOf(end);
        for (DeferredBlock<?> block : TAB_ORDER.subList(TAB_ORDER.indexOf(first), to)) output.accept(block.get());
    }

    /** What buildings are made of. */
    private static BlockBehaviour.Properties material(MapColor color, float hardness, float blast, SoundType sound) {
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .strength(hardness, blast)
                .sound(sound)
                .noLootTable();
    }

    /** What stands in them: nothing spawns on it, or the director would put infected on the crates in a locked room. */
    private static BlockBehaviour.Properties prop(MapColor color, float hardness, float blast, SoundType sound) {
        return material(color, hardness, blast, sound).isValidSpawn((state, level, pos, type) -> false);
    }

    /** A door of several blocks: a piston breaks the cell it pushes, and with it the whole door, rather than push one away. */
    private static BlockBehaviour.Properties bulkheadDoor(MapColor color) {
        return prop(color, 5.0f, 16.0f, SoundType.NETHERITE_BLOCK).noOcclusion().pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties litProp(
            MapColor color, float hardness, float blast, SoundType sound, int lightLevel) {
        return prop(color, hardness, blast, sound)
                .lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.ON ? lightLevel : 0);
    }

    /** A lamp that shines when it is broken too, if none too well: the client has it flicker. */
    private static BlockBehaviour.Properties flickeringProp(
            MapColor color, float hardness, float blast, SoundType sound, int lightLevel) {
        return litProp(color, hardness, blast, sound, lightLevel)
                .lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.OFF ? 0 : lightLevel);
    }

    private static BlockBehaviour.Properties decalProp() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.NONE)
                .noCollission()
                .replaceable()
                .noLootTable()
                .instabreak()
                .noOcclusion();
    }

    private static <T extends Block> DeferredBlock<T> reg(String name, Supplier<T> factory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        DeferredItem<BlockItem> ignored = ITEMS.registerSimpleBlockItem(block);
        TAB_ORDER.add(block);
        return block;
    }

    private static BlockBehaviour.Properties turretProp() {
        // Solid to fluids: with a shape that changes, a cell would count as not solid, and water would take it and the turret.
        return prop(MapColor.METAL, 4.0f, 12.0f, SoundType.COPPER).noOcclusion().dynamicShape().forceSolidOn().pushReaction(PushReaction.DESTROY);
    }

    private static <T extends Block> DeferredBlock<T> regWithItem(String name, Supplier<T> factory, Function<T, BlockItem> itemFactory) {
        DeferredBlock<T> block = BLOCKS.register(name, factory);
        DeferredItem<BlockItem> ignored = ITEMS.register(name, () -> itemFactory.apply(block.get()));
        TAB_ORDER.add(block);
        return block;
    }

    private static <T extends Block> DeferredBlock<T> regBlockOnly(String name, Supplier<T> factory) {
        return BLOCKS.register(name, factory);
    }
}
