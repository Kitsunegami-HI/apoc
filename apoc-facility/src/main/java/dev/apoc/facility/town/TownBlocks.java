package dev.apoc.facility.town;

import dev.apoc.facility.commercial.DirectionalFullBlock;
import dev.apoc.facility.crossing.CrossingSignalBlock;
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
import dev.apoc.facility.kit.SixWayBlock;
import dev.apoc.facility.kit.Stuff;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * A small Japanese town in ruins, out of doors: its walls and roofs, roads, fronts, signs, what stands along the street, its
 * vehicles, what has grown over it. Each is made by {@link BlockSet}; what it looks like and its shape are its painter's.
 */
public final class TownBlocks {
    public static final BlockSet TOWN = new BlockSet();

    // Doors people lived behind: of metal or glass, yet they open by hand, and to mobs that open doors.
    public static final BlockSetType METAL_DOOR = byHand("metal_door", SoundType.METAL);
    private static final BlockSetType GLASS_DOOR = byHand("glass_door", SoundType.GLASS);

    private static BlockSetType byHand(String name, SoundType sound) {
        BlockSetType iron = BlockSetType.IRON;
        return BlockSetType.register(new BlockSetType("apoc_facility:" + name, true, true, true, iron.pressurePlateSensitivity(), sound,
                iron.doorClose(), iron.doorOpen(), iron.trapdoorClose(), iron.trapdoorOpen(), iron.pressurePlateClickOff(), iron.pressurePlateClickOn(),
                iron.buttonClickOff(), iron.buttonClickOn()));
    }

    // --- 1. Walls, roofs and timbers (37) ---
    public static final DeferredBlock<Block> TOWN_PLASTER_GREY = TOWN.cube("town_plaster_grey", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<Block> TOWN_PLASTER_GREY_WORN = TOWN.cube("town_plaster_grey_worn", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<Block> TOWN_PLASTER_OCHRE = TOWN.cube("town_plaster_ochre", Stuff.WALL, MapColor.SAND);
    public static final DeferredBlock<Block> TOWN_PLASTER_OCHRE_WORN = TOWN.cube("town_plaster_ochre_worn", Stuff.WALL, MapColor.SAND);
    public static final DeferredBlock<Block> TOWN_PLASTER_WHITE = TOWN.cube("town_plaster_white", Stuff.WALL, MapColor.QUARTZ);
    public static final DeferredBlock<Block> TOWN_PLASTER_WHITE_WORN = TOWN.cube("town_plaster_white_worn", Stuff.WALL, MapColor.QUARTZ);
    public static final DeferredBlock<Block> TOWN_TILE_WHITE = TOWN.cube("town_tile_white", Stuff.WALL, MapColor.QUARTZ);
    public static final DeferredBlock<Block> TOWN_TILE_BROWN = TOWN.cube("town_tile_brown", Stuff.WALL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<Block> TOWN_BLOCK_WALL = TOWN.cube("town_block_wall", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<Block> TOWN_WOOD_SIDING = TOWN.cube("town_wood_siding", Stuff.TIMBER, MapColor.WOOD);
    public static final DeferredBlock<StairBlock> TOWN_WOOD_STAIRS = TOWN.stairs("town_wood_stairs", TOWN_WOOD_SIDING, Stuff.TIMBER, MapColor.WOOD);
    public static final DeferredBlock<SlabBlock> TOWN_WOOD_SLAB = TOWN.slab("town_wood_slab", Stuff.TIMBER, MapColor.WOOD);
    public static final DeferredBlock<Block> BURNT_SIDING = TOWN.cube("burnt_siding", Stuff.TIMBER, MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> TOWN_CORRUGATED_RUST = TOWN.cube("town_corrugated_rust", Stuff.TIN, MapColor.COLOR_BROWN);
    public static final DeferredBlock<Block> TOWN_CORRUGATED_BLUE = TOWN.cube("town_corrugated_blue", Stuff.TIN, MapColor.COLOR_BLUE);
    public static final DeferredBlock<Block> TOWN_ROOF_FELT = TOWN.cube("town_roof_felt", Stuff.WALL, MapColor.COLOR_GRAY);
    public static final DeferredBlock<Block> TOWN_FASCIA_STRIPES = TOWN.cube("town_fascia_stripes", Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<Block> TOWN_FASCIA_RED = TOWN.cube("town_fascia_red", Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<Block> ROOF_TILE_GREY = TOWN.cube("roof_tile_grey", Stuff.WALL, MapColor.COLOR_GRAY);
    public static final DeferredBlock<StairBlock> ROOF_TILE_GREY_STAIRS = TOWN.stairs("roof_tile_grey_stairs", ROOF_TILE_GREY, Stuff.WALL, MapColor.COLOR_GRAY);
    public static final DeferredBlock<SlabBlock> ROOF_TILE_GREY_SLAB = TOWN.slab("roof_tile_grey_slab", Stuff.WALL, MapColor.COLOR_GRAY);
    public static final DeferredBlock<Block> ROOF_TIN_RED = TOWN.cube("roof_tin_red", Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<StairBlock> ROOF_TIN_RED_STAIRS = TOWN.stairs("roof_tin_red_stairs", ROOF_TIN_RED, Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<SlabBlock> ROOF_TIN_RED_SLAB = TOWN.slab("roof_tin_red_slab", Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<Block> SIDEWALK_PAVER = TOWN.cube("sidewalk_paver", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<StairBlock> SIDEWALK_PAVER_STAIRS = TOWN.stairs("sidewalk_paver_stairs", SIDEWALK_PAVER, Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> SIDEWALK_PAVER_SLAB = TOWN.slab("sidewalk_paver_slab", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<Block> HIGHWAY_GIRDER = TOWN.cube("highway_girder", Stuff.STEEL, MapColor.COLOR_GREEN);
    public static final DeferredBlock<Block> HIGHWAY_SOFFIT = TOWN.cube("highway_soffit", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> HIGHWAY_PARAPET = TOWN.prop("highway_parapet", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> CONCRETE_CANOPY = TOWN.prop("concrete_canopy", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<PropBlock> PARAPET_CAP = TOWN.prop("parapet_cap", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<PropBlock> CONCRETE_PILASTER = TOWN.panel("concrete_pilaster", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<PropBlock> CORNICE = TOWN.panel("cornice", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<AxisBlock> BURNT_BEAM = TOWN.add("burnt_beam", () -> new AxisBlock("burnt_beam", BlockSet.thing(Stuff.TIMBER, MapColor.COLOR_BLACK)));
    public static final DeferredBlock<AxisBlock> TIMBER_POST = TOWN.add("timber_post", () -> new AxisBlock("timber_post", BlockSet.thing(Stuff.TIMBER, MapColor.WOOD)));
    public static final DeferredBlock<AxisBlock> STEEL_POST = TOWN.add("steel_post", () -> new AxisBlock("steel_post", BlockSet.thing(Stuff.STEEL, MapColor.METAL)));

    // --- 2. Roads (15) ---
    public static final DeferredBlock<SlabBlock> ASPHALT_SLAB = TOWN.slab("asphalt_slab", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> ROAD_CRACKED = TOWN.cube("road_cracked", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> ROAD_PATCHED = TOWN.cube("road_patched", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> ROAD_MANHOLE = TOWN.cube("road_manhole", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> ROAD_GRAVEL_SHOULDER = TOWN.cube("road_gravel_shoulder", Stuff.GRAVEL, MapColor.STONE);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_LINE_WHITE = TOWN.face("road_line_white", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_LINE_DASHED = TOWN.face("road_line_dashed", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_LINE_EDGE = TOWN.face("road_line_edge", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_LINE_YELLOW = TOWN.face("road_line_yellow", Stuff.ROAD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_CROSSING = TOWN.face("road_crossing", Stuff.ROAD, MapColor.COLOR_LIGHT_GRAY);
    public static final DeferredBlock<DirectionalFullBlock> ROAD_STOP_LINE = TOWN.face("road_stop_line", Stuff.ROAD, MapColor.COLOR_LIGHT_GRAY);
    public static final DeferredBlock<PropBlock> ROAD_CURB = TOWN.prop("road_curb", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<DirectionalFullBlock> GUTTER_GRATE = TOWN.face("gutter_grate", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<DirectionalFullBlock> TACTILE_BARS = TOWN.face("tactile_bars", Stuff.WALL, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<DirectionalFullBlock> TACTILE_DOTS = TOWN.face("tactile_dots", Stuff.WALL, MapColor.COLOR_YELLOW);

    // --- 3. Windows, doors and what is on a front (30) ---
    public static final DeferredBlock<PropBlock> WINDOW_SLIDING = TOWN.prop("window_sliding", Stuff.GLASS, MapColor.COLOR_LIGHT_BLUE, Look.WINDOW);
    public static final DeferredBlock<PropBlock> WINDOW_RIBBON = TOWN.prop("window_ribbon", Stuff.GLASS, MapColor.COLOR_LIGHT_BLUE, Look.WINDOW);
    public static final DeferredBlock<PropBlock> WINDOW_FROSTED = TOWN.prop("window_frosted", Stuff.GLASS, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<PropBlock> SHOPFRONT_GLASS = TOWN.prop("shopfront_glass", Stuff.GLASS, MapColor.COLOR_LIGHT_BLUE, Look.WINDOW);
    public static final DeferredBlock<PropBlock> ROLLER_SHUTTER = TOWN.prop("roller_shutter", Stuff.TIN, MapColor.METAL, Look.SHUTTER);
    public static final DeferredBlock<PropBlock> SHOJI_SCREEN = TOWN.prop("shoji_screen", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> BALCONY_RAILING = TOWN.panel("balcony_railing", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> BALCONY_PANEL = TOWN.panel("balcony_panel", Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> AWNING_RED = TOWN.panel("awning_red", Stuff.CLOTH, MapColor.COLOR_RED);
    public static final DeferredBlock<PropBlock> AWNING_GREEN = TOWN.panel("awning_green", Stuff.CLOTH, MapColor.COLOR_GREEN);
    public static final DeferredBlock<PropBlock> AWNING_BLUE = TOWN.panel("awning_blue", Stuff.CLOTH, MapColor.COLOR_BLUE);
    public static final DeferredBlock<PropBlock> DOWNPIPE = TOWN.panel("downpipe", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> WALL_VENT = TOWN.panel("wall_vent", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> GAS_METER = TOWN.panel("gas_meter", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> ELECTRIC_METER = TOWN.panel("electric_meter", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<ContainerBlock> MAILBOX_BANK = TOWN.container("mailbox_bank", true, Stuff.TIN, MapColor.METAL, null);
    public static final DeferredBlock<PropBlock> WINDOW_BOX_AC = TOWN.panel("window_box_ac", Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<DoorBlock> APARTMENT_DOOR = TOWN.door("apartment_door", METAL_DOOR, Stuff.TIN, MapColor.COLOR_CYAN);
    public static final DeferredBlock<DoorBlock> SHOP_DOOR_GLASS = TOWN.door("shop_door_glass", GLASS_DOOR, Stuff.GLASS, MapColor.COLOR_LIGHT_BLUE);
    public static final DeferredBlock<SlidingDoorBlock> SLIDING_DOOR_WOOD = TOWN.add("sliding_door_wood",
            () -> new SlidingDoorBlock(BlockSetType.OAK, BlockSet.thing(Stuff.WOOD, MapColor.WOOD).pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<DoorBlock> SHIP_DOOR = TOWN.door("ship_door", METAL_DOOR, Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> AC_OUTDOOR_UNIT = TOWN.prop("ac_outdoor_unit", Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> TV_ANTENNA = TOWN.prop("tv_antenna", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> SATELLITE_DISH = TOWN.prop("satellite_dish", Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> ROOF_VENT = TOWN.prop("roof_vent", Stuff.TIN, MapColor.METAL);
    public static final DeferredBlock<PropBlock> LAUNDRY_RACK = TOWN.prop("laundry_rack", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<BigBlock> ROOFTOP_WATER_TANK = TOWN.big("rooftop_water_tank", 2, 2, 2, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> ROOFTOP_AC_UNIT = TOWN.big("rooftop_ac_unit", 2, 2, 2, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<StairBlock> STEEL_STAIRS = TOWN.add("steel_stairs",
            () -> new StairBlock(HIGHWAY_GIRDER.get().defaultBlockState(), BlockSet.thing(Stuff.STEEL, MapColor.COLOR_BROWN)));
    public static final DeferredBlock<PropBlock> CAGED_LADDER = TOWN.panel("caged_ladder", Stuff.STEEL, MapColor.METAL);

    // --- 4. Signs (38) ---
    public static final DeferredBlock<BigBlock> SHOP_SIGN_CLEANING = TOWN.big("shop_sign_cleaning", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_LIGHT_BLUE);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_IZAKAYA = TOWN.big("shop_sign_izakaya", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_BOOKS = TOWN.big("shop_sign_books", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_PHARMACY = TOWN.big("shop_sign_pharmacy", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_RAMEN = TOWN.big("shop_sign_ramen", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_LIQUOR = TOWN.big("shop_sign_liquor", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_ELECTRIC = TOWN.big("shop_sign_electric", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_BLUE);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_CAFE = TOWN.big("shop_sign_cafe", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_CONBINI = TOWN.big("shop_sign_conbini", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_GAS = TOWN.big("shop_sign_gas", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_BARBER = TOWN.big("shop_sign_barber", 3, 1, 1, Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_GREENGROCER = TOWN.big("shop_sign_greengrocer", 3, 1, 1, Stuff.LIGHT, MapColor.SAND);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_IRONMONGER = TOWN.big("shop_sign_ironmonger", 3, 1, 1, Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_CLOTHES = TOWN.big("shop_sign_clothes", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_PURPLE);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_BUTCHER = TOWN.big("shop_sign_butcher", 3, 1, 1, Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> SHOP_SIGN_BATH = TOWN.big("shop_sign_bath", 3, 1, 1, Stuff.LIGHT, MapColor.COLOR_BLUE);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_SNACK = TOWN.big("blade_sign_snack", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_PURPLE);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_CLINIC = TOWN.big("blade_sign_clinic", 1, 3, 1, Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_HOTEL = TOWN.big("blade_sign_hotel", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_PACHINKO = TOWN.big("blade_sign_pachinko", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_CLEANING = TOWN.big("blade_sign_cleaning", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_CYAN);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_IZAKAYA = TOWN.big("blade_sign_izakaya", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_PHARMACY = TOWN.big("blade_sign_pharmacy", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_BOOKS = TOWN.big("blade_sign_books", 1, 3, 1, Stuff.LIGHT, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<BigBlock> KOBAN_SIGN = TOWN.big("koban_sign", 3, 1, 1, Stuff.LIGHT, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> BLADE_SIGN_TRADE = TOWN.big("blade_sign_trade", 1, 3, 1, Stuff.LIGHT, MapColor.QUARTZ, HouseSigns.TRADE);
    public static final DeferredBlock<BigBlock> NAME_BOARD = TOWN.big("name_board", 3, 1, 1, Stuff.LIGHT, MapColor.QUARTZ, HouseSigns.HOUSE);
    /** Paint on a wall, not worth a block to bump into. */
    public static final DeferredBlock<BigBlock> WALL_ADVERT_SOY = TOWN.big("wall_advert_soy", 4, 5, 1, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<BigBlock> WALL_ADVERT_RAMUNE = TOWN.big("wall_advert_ramune", 5, 3, 1, Stuff.LIGHT, MapColor.NONE);
    /** The name of a works, painted on the tin over its gate; and of a substation, screwed to its gatepost. */
    public static final DeferredBlock<BigBlock> WALL_ADVERT_IRONWORKS = TOWN.big("wall_advert_ironworks", 9, 2, 1, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<BigBlock> SUBSTATION_PLATE = TOWN.big("substation_plate", 1, 2, 1, Stuff.LIGHT, MapColor.QUARTZ);
    /** What joins a wire from above to the bushings of a {@code transformer_unit} under it. */
    public static final DeferredBlock<BigBlock> TRANSFORMER_LEADS = TOWN.big("transformer_leads", 2, 1, 1, Stuff.LIGHT, MapColor.NONE);
    /** A banner on a pole before a shop. */
    public static final DeferredBlock<BigBlock> NOBORI = TOWN.big("nobori", 1, 2, 1, Stuff.CLOTH, MapColor.COLOR_RED, Look.TEXT);
    public static final DeferredBlock<PropBlock> ROAD_SIGN = TOWN.prop("road_sign", Stuff.LIGHT, MapColor.METAL, Look.ROAD_SIGN);
    public static final DeferredBlock<PropBlock> BUS_STOP_SIGN = TOWN.prop("bus_stop_sign", Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> STANDING_BOARD = TOWN.prop("standing_board", Stuff.WOOD, MapColor.WOOD, Look.TEXT);
    public static final DeferredBlock<PropBlock> LANTERN_RED = TOWN.prop("lantern_red", Stuff.PAPER, MapColor.COLOR_RED, Look.TEXT);
    public static final DeferredBlock<LampPropBlock> BARBER_POLE = TOWN.wallLamp("barber_pole", Stuff.LIGHT, MapColor.QUARTZ, 7);
    public static final DeferredBlock<PropBlock> NOREN = TOWN.loose("noren", true, Stuff.CLOTH, MapColor.COLOR_BLUE, Look.TEXT4);
    public static final DeferredBlock<BigBlock> GANTRY_SIGN_GREEN = TOWN.big("gantry_sign_green", 3, 2, 1, Stuff.TIN, MapColor.COLOR_GREEN, Look.TEXT);
    public static final DeferredBlock<BigBlock> GANTRY_SIGN_BLUE = TOWN.big("gantry_sign_blue", 3, 2, 1, Stuff.TIN, MapColor.COLOR_BLUE, Look.TEXT);
    public static final DeferredBlock<BigBlock> CHECKPOINT_SIGN = TOWN.big("checkpoint_sign", 2, 1, 1, Stuff.LIGHT, MapColor.COLOR_YELLOW);
    /** One storey high: it hangs from its middle, and reaches a block up and down and half a one to each side. */
    public static final DeferredBlock<DecalBlock> WALL_NUMBER = TOWN.decal("wall_number", Look.NUMBER);

    // --- 5. Along the street (31) ---
    public static final DeferredBlock<PropBlock> UTILITY_POLE = TOWN.prop("utility_pole", Stuff.CONCRETE, MapColor.STONE, Look.SHEET);
    public static final DeferredBlock<PropBlock> UTILITY_POLE_BASE = TOWN.prop("utility_pole_base", Stuff.CONCRETE, MapColor.STONE, Look.BAND);
    public static final DeferredBlock<PropBlock> UTILITY_POLE_ARMS = TOWN.prop("utility_pole_arms", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> UTILITY_POLE_TRANSFORMER = TOWN.prop("utility_pole_transformer", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> OVERHEAD_WIRES = TOWN.loose("overhead_wires", false, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<PropBlock> SERVICE_DROP = TOWN.loose("service_drop", false, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<PropBlock> STREET_LAMP_HEAD = TOWN.prop("street_lamp_head", Stuff.LIGHT, MapColor.METAL);
    /** The horns of the municipal radio, on top of a pole of {@link #UTILITY_POLE}: what comes out of them is {@code broadcast.Broadcasts}'. */
    public static final DeferredBlock<BigBlock> VILLAGE_SPEAKER = TOWN.big("village_speaker", 1, 2, 1, Stuff.LIGHT, MapColor.METAL);
    public static final DeferredBlock<PropBlock> SIGNAL_ARM = TOWN.prop("signal_arm", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> TRAFFIC_LIGHT = TOWN.prop("traffic_light", Stuff.LIGHT, MapColor.COLOR_BLACK, Look.SIGNAL);
    public static final DeferredBlock<PropBlock> GUARDRAIL = TOWN.prop("guardrail", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> GUARD_PIPE = TOWN.prop("guard_pipe", Stuff.STEEL, MapColor.QUARTZ);
    public static final DeferredBlock<BigContainerBlock> DRINK_MACHINE_RED = TOWN.bigContainer("drink_machine_red", 1, 2, 1, 0, Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<BigContainerBlock> DRINK_MACHINE_WHITE = TOWN.bigContainer("drink_machine_white", 1, 2, 1, 0, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<BigContainerBlock> DRINK_MACHINE_BLUE = TOWN.bigContainer("drink_machine_blue", 1, 2, 1, 0, Stuff.TIN, MapColor.COLOR_BLUE);
    public static final DeferredBlock<BigBlock> FUEL_PUMP = TOWN.big("fuel_pump", 1, 2, 1, Stuff.TIN, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> PHONE_BOOTH = TOWN.big("phone_booth", 1, 3, 1, Stuff.GLASS, MapColor.COLOR_LIGHT_GREEN);
    public static final DeferredBlock<BigBlock> PRICE_SIGN = TOWN.big("price_sign", 1, 3, 1, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> GUARD_BOOTH = TOWN.big("guard_booth", 2, 3, 2, Stuff.TIN, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> TETRAPOD = TOWN.big("tetrapod", 2, 2, 2, Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> POST_BOX = TOWN.prop("post_box", Stuff.STEEL, MapColor.COLOR_RED);
    public static final DeferredBlock<PropBlock> STREET_BENCH = TOWN.prop("street_bench", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<PropBlock> TRAFFIC_CONE = TOWN.prop("traffic_cone", Stuff.LIGHT, MapColor.COLOR_ORANGE);
    public static final DeferredBlock<ContainerBlock> TRASH_BAGS = TOWN.container("trash_bags", false, Stuff.CLOTH, MapColor.COLOR_LIGHT_GRAY, null);
    public static final DeferredBlock<ContainerBlock> TRASH_CAGE = TOWN.container("trash_cage", false, Stuff.LIGHT, MapColor.COLOR_GREEN, null);
    public static final DeferredBlock<PropBlock> PLANTER = TOWN.prop("planter", Stuff.CERAMIC, MapColor.STONE);
    public static final DeferredBlock<PropBlock> BUS_SHELTER_SEAT = TOWN.prop("bus_shelter_seat", Stuff.LIGHT, MapColor.COLOR_BLUE);
    public static final DeferredBlock<BigBlock> BICYCLE = TOWN.big("bicycle", 2, 1, 1, Stuff.LIGHT, MapColor.METAL);
    /** Dead, but that it rings now and then ({@link dev.apoc.facility.crossing.Crossings}). */
    public static final DeferredBlock<CrossingSignalBlock> LEVEL_CROSSING_SIGNAL = TOWN.big("level_crossing_signal", 3, 3, 1, CrossingSignalBlock::new, Stuff.LIGHT, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<BigBlock> RAIL_TRACK = TOWN.big("rail_track", 3, 1, 1, Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<BigBlock> GREENHOUSE_HOOP = TOWN.big("greenhouse_hoop", 5, 3, 1, Stuff.LIGHT, MapColor.NONE);

    // --- 6. Vehicles (5) ---
    // What is in them is at the back of a small one, in the middle of a truck's bed, half way down the bus.
    public static final DeferredBlock<BigContainerBlock> KEI_CAR = TOWN.bigContainer("kei_car", 2, 2, 4, 12, Stuff.HULK, MapColor.QUARTZ, Look.PAINT);
    public static final DeferredBlock<BigContainerBlock> KEI_VAN = TOWN.bigContainer("kei_van", 2, 2, 4, 12, Stuff.HULK, MapColor.QUARTZ, Look.PAINT);
    public static final DeferredBlock<BigContainerBlock> KEI_TRUCK = TOWN.bigContainer("kei_truck", 2, 2, 4, 12, Stuff.HULK, MapColor.QUARTZ, Look.PAINT);
    public static final DeferredBlock<BigContainerBlock> ARMY_TRUCK = TOWN.bigContainer("army_truck", 3, 3, 7, 58, Stuff.HULK, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigContainerBlock> BUS_WRECK = TOWN.bigContainer("bus_wreck", 3, 3, 9, 40, Stuff.HULK, MapColor.COLOR_GREEN);

    // --- 7. What grows, and rubble (19) ---
    /** As vanilla's vine, but it does not grow. */
    public static final DeferredBlock<VineBlock> IVY = TOWN.add("ivy", () -> new IvyBlock(BlockSet.plant().sound(SoundType.VINE)));
    public static final DeferredBlock<PlantBlock> IVY_HANGING = TOWN.plant("ivy_hanging", true, null);
    public static final DeferredBlock<PlantBlock> MOSS_CARPET_PATCH = TOWN.plant("moss_carpet_patch", false, null);
    public static final DeferredBlock<PlantBlock> LEAF_LITTER = TOWN.add("leaf_litter", () -> new PlantBlock("leaf_litter", false, null, BlockSet.plant().mapColor(MapColor.COLOR_BROWN)));
    public static final DeferredBlock<PlantBlock> WEEDS = TOWN.plant("weeds", false, Look.VARIANT);
    public static final DeferredBlock<BigBlock> SILVER_GRASS = TOWN.add("silver_grass", () -> new BigBlock("silver_grass", 1, 2, 1, BlockSet.plant()));
    public static final DeferredBlock<PlantBlock> SHRUB = TOWN.plant("shrub", false, null);
    // Trees, hedges and the ground of yards (7): in place of vanilla's leaves, logs, grass and earth, which are too bright here;
    // on a map as well, where their colours are the nearest there are to what they look like, not those of grass and leaves.
    public static final DeferredBlock<TownLeavesBlock> TOWN_LEAVES = TOWN.add("town_leaves", () -> new TownLeavesBlock(MapColor.TERRACOTTA_GREEN));
    public static final DeferredBlock<TownLeavesBlock> TOWN_LEAVES_PINE = TOWN.add("town_leaves_pine", () -> new TownLeavesBlock(MapColor.TERRACOTTA_GREEN));
    public static final DeferredBlock<TownLeavesBlock> TOWN_LEAVES_WITHERED = TOWN.add("town_leaves_withered", () -> new TownLeavesBlock(MapColor.COLOR_BROWN));
    public static final DeferredBlock<TownLeavesBlock> GARDEN_HEDGE = TOWN.add("garden_hedge", () -> new TownLeavesBlock(MapColor.TERRACOTTA_GREEN));
    public static final DeferredBlock<AxisBlock> TOWN_TRUNK = TOWN.add("town_trunk", () -> new AxisBlock("town_trunk", BlockSet.yielding(Stuff.TIMBER, MapColor.TERRACOTTA_LIGHT_GRAY)));
    public static final DeferredBlock<TownGroundBlock> TOWN_TURF = TOWN.add("town_turf",
            () -> new TownGroundBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GREEN).strength(0.6f).sound(SoundType.GRASS), Blocks.DIRT, false));
    public static final DeferredBlock<TownGroundBlock> TOWN_SOIL = TOWN.add("town_soil",
            () -> new TownGroundBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(0.5f).sound(SoundType.GRAVEL), Blocks.DIRT, false));
    public static final DeferredBlock<PropBlock> CONCRETE_RUBBLE = TOWN.prop("concrete_rubble", Stuff.RUBBLE, MapColor.STONE, Look.SIZE);
    public static final DeferredBlock<SixWayBlock> REBAR_BURST = TOWN.add("rebar_burst",
            () -> new SixWayBlock("rebar_burst", BlockSet.thing(Stuff.STEEL, MapColor.COLOR_BROWN)));
    public static final DeferredBlock<BigBlock> BROKEN_SLAB = TOWN.big("broken_slab", 3, 2, 3, Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<PropBlock> ROOF_DEBRIS = TOWN.prop("roof_debris", Stuff.RUBBLE, MapColor.COLOR_GRAY);
    public static final DeferredBlock<PropBlock> WOOD_DEBRIS = TOWN.prop("wood_debris", Stuff.WOOD, MapColor.WOOD);

    private TownBlocks() {}
}
