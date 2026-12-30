package dev.apoc.facility.interior;

import dev.apoc.facility.commercial.DirectionalFullBlock;
import dev.apoc.facility.kit.AxisBlock;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.ContainerBlock;
import dev.apoc.facility.kit.DecalBlock;
import dev.apoc.facility.kit.LampPropBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import dev.apoc.facility.kit.TallLampBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * What is in the rooms: of offices, warehouses, homes and shops, of the port and its ships, and the hospital's scanner. Each
 * is made by {@link BlockSet}; what it looks like and its shape are its painter's.
 */
public final class InteriorBlocks {
    public static final BlockSet INTERIOR = new BlockSet();

    // --- 1. Offices and storage (15) ---
    public static final DeferredBlock<PropBlock> OFFICE_DESK = INTERIOR.prop("office_desk", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> CRT_MONITOR = INTERIOR.prop("crt_monitor", Stuff.LIGHT, MapColor.SAND);
    public static final DeferredBlock<PropBlock> SWIVEL_CHAIR = INTERIOR.prop("swivel_chair", Stuff.LIGHT, MapColor.COLOR_GRAY);
    public static final DeferredBlock<PropBlock> CUBICLE_PARTITION = INTERIOR.prop("cubicle_partition", Stuff.CLOTH, MapColor.COLOR_GRAY);
    public static final DeferredBlock<PropBlock> PHOTOCOPIER = INTERIOR.prop("photocopier", Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> PAPER_BOX_STACK = INTERIOR.prop("paper_box_stack", Stuff.CARDBOARD, MapColor.WOOD);
    public static final DeferredBlock<ContainerBlock> STEEL_BOOKSHELF = INTERIOR.container("steel_bookshelf", false, Stuff.TIN, MapColor.METAL, Look.SHELF);
    public static final DeferredBlock<PropBlock> CCTV_CONSOLE = INTERIOR.prop("cctv_console", Stuff.TIN, MapColor.COLOR_BLACK);
    public static final DeferredBlock<PropBlock> PALLET_RACK = INTERIOR.prop("pallet_rack", Stuff.STEEL, MapColor.COLOR_ORANGE, Look.RACK);
    public static final DeferredBlock<Block> CRATE_STACK = INTERIOR.cube("crate_stack", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> WORKBENCH_VISE = INTERIOR.prop("workbench_vise", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> CABLE_REEL = INTERIOR.prop("cable_reel", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<LampPropBlock> HIGH_BAY_LAMP = INTERIOR.lamp("high_bay_lamp", Stuff.LIGHT, MapColor.METAL, 15);
    public static final DeferredBlock<DecalBlock> STENCIL_DECAL = INTERIOR.decal("stencil_decal", Look.STENCIL);
    public static final DeferredBlock<DecalBlock> RUST_STAIN_DECAL = INTERIOR.decal("rust_stain_decal", null);

    // --- 2. Homes and shops (21) ---
    public static final DeferredBlock<DirectionalFullBlock> TATAMI = INTERIOR.face("tatami", Stuff.STRAW, MapColor.SAND);
    public static final DeferredBlock<BigBlock> FUTON = INTERIOR.big("futon", 1, 1, 2, Stuff.CLOTH, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> LOW_TABLE = INTERIOR.prop("low_table", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> FLOOR_CUSHION = INTERIOR.prop("floor_cushion", Stuff.CLOTH, MapColor.COLOR_PURPLE);
    public static final DeferredBlock<PropBlock> TV_OLD = INTERIOR.prop("tv_old", Stuff.LIGHT, MapColor.COLOR_BLACK);
    public static final DeferredBlock<ContainerBlock> TANSU = INTERIOR.container("tansu", false, Stuff.WOOD, MapColor.WOOD, null);
    public static final DeferredBlock<ContainerBlock> SHOE_RACK = INTERIOR.container("shoe_rack", false, Stuff.WOOD, MapColor.WOOD, null);
    public static final DeferredBlock<PropBlock> KITCHEN_COUNTER = INTERIOR.prop("kitchen_counter", Stuff.WOOD, MapColor.METAL);
    public static final DeferredBlock<PropBlock> KITCHEN_SINK = INTERIOR.prop("kitchen_sink", Stuff.TIN, MapColor.METAL);
    public static final DeferredBlock<PropBlock> KITCHEN_STOVE = INTERIOR.prop("kitchen_stove", Stuff.TIN, MapColor.METAL);
    public static final DeferredBlock<BigContainerBlock> HOME_FRIDGE = INTERIOR.bigContainer("home_fridge", 1, 2, 1, 0, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<ContainerBlock> WASHING_MACHINE = INTERIOR.container("washing_machine", false, Stuff.TIN, MapColor.QUARTZ, null);
    public static final DeferredBlock<ContainerBlock> CARDBOARD_BOXES = INTERIOR.container("cardboard_boxes", false, Stuff.CARDBOARD, MapColor.WOOD, null);
    public static final DeferredBlock<ContainerBlock> MAGAZINE_RACK = INTERIOR.container("magazine_rack", false, Stuff.PAPER, MapColor.METAL, null);
    public static final DeferredBlock<TallLampBlock> PACHINKO_MACHINE = INTERIOR.tallLamp("pachinko_machine", Stuff.TIN, MapColor.COLOR_RED, 8);
    public static final DeferredBlock<PropBlock> IZAKAYA_COUNTER = INTERIOR.prop("izakaya_counter", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> BAR_STOOL = INTERIOR.prop("bar_stool", Stuff.WOOD, MapColor.COLOR_RED);
    public static final DeferredBlock<PropBlock> BARBER_CHAIR = INTERIOR.prop("barber_chair", Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<PropBlock> BATHTUB_HOME = INTERIOR.prop("bathtub_home", Stuff.CERAMIC, MapColor.COLOR_LIGHT_BLUE);
    public static final DeferredBlock<PropBlock> TOILET_HOME = INTERIOR.prop("toilet_home", Stuff.CERAMIC, MapColor.QUARTZ);
    /** Paper bags of thirty kilos: in a rice shop, and in ships' stores. */
    public static final DeferredBlock<RiceSackBlock> RICE_SACK = INTERIOR.add("rice_sack", () -> new RiceSackBlock("rice_sack", BlockSet.thing(Stuff.SACK, MapColor.WOOD)));

    // --- 3. The port, ships and the hospital's scanner (23) ---
    public static final DeferredBlock<PropBlock> CONVEYOR_BELT = INTERIOR.prop("conveyor_belt", Stuff.STEEL, MapColor.METAL, Look.BEND);
    public static final DeferredBlock<BigBlock> XRAY_TUNNEL = INTERIOR.big("xray_tunnel", 3, 3, 3, Stuff.HULK, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> TRANSFORMER_UNIT = INTERIOR.big("transformer_unit", 2, 2, 1, Stuff.HULK, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> SWITCHGEAR_CABINET = INTERIOR.big("switchgear_cabinet", 1, 2, 1, Stuff.TIN, MapColor.METAL);
    public static final DeferredBlock<PropBlock> SUMP_PUMP = INTERIOR.prop("sump_pump", Stuff.STEEL, MapColor.COLOR_BLUE);
    public static final DeferredBlock<AxisBlock> PIPE_LARGE = INTERIOR.add("pipe_large", () -> new AxisBlock("pipe_large", BlockSet.thing(Stuff.STEEL, MapColor.METAL)));
    public static final DeferredBlock<PropBlock> PIPE_LARGE_ELBOW = INTERIOR.prop("pipe_large_elbow", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> PIPE_VALVE = INTERIOR.prop("pipe_valve", Stuff.STEEL, MapColor.COLOR_RED);
    public static final DeferredBlock<PropBlock> CHAIN_HOIST = INTERIOR.prop("chain_hoist", Stuff.LIGHT, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<BigBlock> REEFER_UNIT = INTERIOR.big("reefer_unit", 3, 3, 1, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<Block> TANK_SHELL = INTERIOR.cube("tank_shell", Stuff.STEEL, MapColor.QUARTZ);
    public static final DeferredBlock<Block> REEFER_WALL = INTERIOR.cube("reefer_wall", Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> BUFFER_STOP = INTERIOR.prop("buffer_stop", Stuff.STEEL, MapColor.COLOR_RED);
    public static final DeferredBlock<Block> HULL_PLATING = INTERIOR.cube("hull_plating", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<Block> DECK_PLATE = INTERIOR.cube("deck_plate", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> PORTHOLE = INTERIOR.prop("porthole", Stuff.STEEL, MapColor.METAL, Look.LID);
    public static final DeferredBlock<PropBlock> SHIP_CONSOLE = INTERIOR.prop("ship_console", Stuff.TIN, MapColor.METAL);
    public static final DeferredBlock<PropBlock> HELM_WHEEL = INTERIOR.prop("helm_wheel", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> ENGINE_CONTROL_PANEL = INTERIOR.prop("engine_control_panel", Stuff.TIN, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> MARINE_ENGINE = INTERIOR.big("marine_engine", 3, 3, 6, Stuff.HULK, MapColor.COLOR_GREEN);
    public static final DeferredBlock<PropBlock> CARGO_NET = INTERIOR.panel("cargo_net", Stuff.CLOTH, MapColor.COLOR_BROWN);
    public static final DeferredBlock<PropBlock> CRANE_SEAT = INTERIOR.prop("crane_seat", Stuff.LIGHT, MapColor.COLOR_BLACK);
    public static final DeferredBlock<BigBlock> CT_SCANNER = INTERIOR.big("ct_scanner", 3, 3, 3, Stuff.HULK, MapColor.QUARTZ);

    // --- 4. Factories and substations (8) ---
    public static final DeferredBlock<BigBlock> INDUSTRIAL_LATHE = INTERIOR.big("industrial_lathe", 2, 2, 1, Stuff.HULK, MapColor.COLOR_GREEN, Look.VARIANT3);
    public static final DeferredBlock<StampingPressBlock> STAMPING_PRESS = INTERIOR.big("stamping_press", 2, 3, 2, StampingPressBlock::new, Stuff.HULK, MapColor.COLOR_GREEN);
    public static final DeferredBlock<PropBlock> INSULATOR_FRAME = INTERIOR.prop("insulator_frame", Stuff.STEEL, MapColor.METAL, Look.BURST);
    public static final DeferredBlock<PropBlock> CABLE_TRENCH_GRATE = INTERIOR.prop("cable_trench_grate", Stuff.STEEL, MapColor.METAL, Look.TRENCH);
    public static final DeferredBlock<BigBlock> CHEMICAL_REACTOR = INTERIOR.big("chemical_reactor", 2, 3, 2, Stuff.HULK, MapColor.METAL, Look.VARIANT);
    public static final DeferredBlock<TankWagonBlock> RAIL_TANK_CAR = INTERIOR.big("rail_tank_car", 3, 3, 7, TankWagonBlock::new, Stuff.HULK, MapColor.COLOR_GRAY);
    public static final DeferredBlock<PropBlock> SAWTOOTH_SKYLIGHT = INTERIOR.prop("sawtooth_skylight", Stuff.GLASS, MapColor.COLOR_LIGHT_BLUE, Look.PANE);
    public static final DeferredBlock<PropBlock> FACTORY_SAFETY_SIGN = INTERIOR.loose("factory_safety_sign", true, Stuff.LIGHT, MapColor.COLOR_YELLOW, Look.SAFETY_SIGN);

    // --- 5. A western house in the hills ---
    public static final DeferredBlock<Block> MANOR_WALLPAPER = INTERIOR.cube("manor_wallpaper", Stuff.WALL, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<Block> MANOR_WALLPAPER_WORN = INTERIOR.cube("manor_wallpaper_worn", Stuff.WALL, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<Block> MANOR_FLOOR = INTERIOR.cube("manor_floor", Stuff.TIMBER, MapColor.COLOR_BROWN);
    public static final DeferredBlock<Block> MANOR_CEILING = INTERIOR.cube("manor_ceiling", Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_CEILING_BROKEN = INTERIOR.loose("manor_ceiling_broken", false, Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_WAINSCOT = INTERIOR.prop("manor_wainscot", Stuff.TIMBER, MapColor.TERRACOTTA_LIGHT_GREEN);
    public static final DeferredBlock<PropBlock> MANOR_CORNICE = INTERIOR.loose("manor_cornice", true, Stuff.TIMBER, MapColor.QUARTZ, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> MANOR_WINDOW = INTERIOR.big("manor_window", 3, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<BigBlock> MANOR_CURTAIN = INTERIOR.big("manor_curtain", 2, 4, 1, Stuff.CLOTH, MapColor.QUARTZ, Look.VARIANT);
    public static final DeferredBlock<PropBlock> MANOR_CURTAIN_ROD = INTERIOR.loose("manor_curtain_rod", true, Stuff.LIGHT, MapColor.GOLD);
    public static final DeferredBlock<BigBlock> MANOR_DOORWAY = INTERIOR.big("manor_doorway", 2, 4, 1, Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> MANOR_PORTRAIT = INTERIOR.big("manor_portrait", 2, 2, 1, Stuff.WOOD, MapColor.GOLD, Look.VARIANT2);
    public static final DeferredBlock<PropBlock> MANOR_SCRAPS = INTERIOR.loose("manor_scraps", false, Stuff.PAPER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_PUDDLE = INTERIOR.loose("manor_puddle", false, Stuff.CLOTH, MapColor.WATER);

    // Its outside
    public static final DeferredBlock<Block> MANOR_STONE = INTERIOR.cube("manor_stone", Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<StairBlock> MANOR_STONE_STAIRS = INTERIOR.stairs("manor_stone_stairs", MANOR_STONE, Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<SlabBlock> MANOR_STONE_SLAB = INTERIOR.slab("manor_stone_slab", Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<Block> MANOR_TRIM = INTERIOR.cube("manor_trim", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<StairBlock> MANOR_TRIM_STAIRS = INTERIOR.stairs("manor_trim_stairs", MANOR_TRIM, Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> MANOR_TRIM_SLAB = INTERIOR.slab("manor_trim_slab", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<Block> MANOR_TILE = INTERIOR.cube("manor_tile", Stuff.CERAMIC, MapColor.TERRACOTTA_ORANGE);
    public static final DeferredBlock<Block> MANOR_SLATE = INTERIOR.cube("manor_slate", Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<StairBlock> MANOR_SLATE_STAIRS = INTERIOR.stairs("manor_slate_stairs", MANOR_SLATE, Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<SlabBlock> MANOR_SLATE_SLAB = INTERIOR.slab("manor_slate_slab", Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<BigBlock> MANOR_ARCH = INTERIOR.big("manor_arch", 4, 2, 1, Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<PropBlock> MANOR_BALUSTRADE = INTERIOR.prop("manor_balustrade", Stuff.CONCRETE, MapColor.STONE, Look.VARIANT2);
    public static final DeferredBlock<PropBlock> MANOR_CHIMNEY_POTS = INTERIOR.prop("manor_chimney_pots", Stuff.CERAMIC, MapColor.WARPED_NYLIUM);
    public static final DeferredBlock<BigBlock> MANOR_FINIAL = INTERIOR.big("manor_finial", 1, 2, 1, Stuff.LIGHT, MapColor.COLOR_BLACK);
    public static final DeferredBlock<BigBlock> MANOR_SHUTTER = INTERIOR.big("manor_shutter", 1, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.VARIANT);
    public static final DeferredBlock<BigBlock> MANOR_SASH = INTERIOR.big("manor_sash", 2, 2, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<BigBlock> MANOR_GLASS_DOOR = INTERIOR.big("manor_glass_door", 2, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<PlantBlock> MANOR_ROSE = INTERIOR.plant("manor_rose", false, Look.VARIANT);

    private InteriorBlocks() {}
}
