package dev.apoc.facility.wild;

import dev.apoc.facility.kit.AxisBlock;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.ContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import dev.apoc.facility.kit.TallLampBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import dev.apoc.facility.military.TallPowerBlock;
import dev.apoc.facility.town.SlidingDoorBlock;
import dev.apoc.facility.town.TownGroundBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * What stands and lies in the country away from the towns: a shrine in the woods and its stairs, old trees as thick as a
 * room, a row of pylons. apoc-land's places are built of them. The ground itself is whole blocks, and a step of it stays a
 * step: nothing here slopes from one height to the next. A section is a file of painters
 * ({@code tools/art/apoc_art/kits/<its name>.py}).
 *
 * <p>The size of a big thing is that of its whole box; if it is hollow, its shape file says which of its cells there are
 * ({@link BigBlock}). Python reads the sizes from here ({@code tools/structures/nbt_writer.py}): the id, then width, height
 * and depth as plain numbers, and of a container the number of the cell that is searched.
 */
public final class WildBlocks {
    public static final BlockSet WILD = new BlockSet();

    // --- stone: rock, walls, ground (12) ---
    public static final DeferredBlock<Block> ROUGH_ROCK = WILD.cube("rough_rock", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<Block> DRY_STONE_WALL = WILD.cube("dry_stone_wall", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<StairBlock> DRY_STONE_WALL_STAIRS = WILD.stairs("dry_stone_wall_stairs", DRY_STONE_WALL, Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> DRY_STONE_WALL_SLAB = WILD.slab("dry_stone_wall_slab", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<Block> SHRINE_STONE = WILD.cube("shrine_stone", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<StairBlock> SHRINE_STONE_STAIRS = WILD.stairs("shrine_stone_stairs", SHRINE_STONE, Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> SHRINE_STONE_SLAB = WILD.slab("shrine_stone_slab", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<TownGroundBlock> FLAGSTONE_PATH = WILD.add("flagstone_path",
            () -> new TownGroundBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.5f, 7).sound(SoundType.STONE), null, true));
    public static final DeferredBlock<TownGroundBlock> MOSS_GROUND = WILD.add("moss_ground",
            () -> new TownGroundBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GREEN).strength(0.6f).sound(SoundType.MOSS), null, true));
    public static final DeferredBlock<TownGroundBlock> SLIP_EARTH = WILD.add("slip_earth",
            () -> new TownGroundBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(0.5f).sound(SoundType.GRAVEL), null, true));
    public static final DeferredBlock<BigBlock> BOULDER = WILD.big("boulder", 2, 2, 2, Stuff.CONCRETE, MapColor.STONE, Look.COVER);
    public static final DeferredBlock<PropBlock> STONE_RUBBLE = WILD.prop("stone_rubble", Stuff.RUBBLE, MapColor.STONE, Look.SIZE);

    // --- sacred: gate, lanterns, stone figures (7) ---
    public static final DeferredBlock<BigBlock> TORII = WILD.big("torii", 7, 7, 1, Stuff.TIMBER, MapColor.TERRACOTTA_RED, Look.GATE);
    public static final DeferredBlock<BigBlock> STONE_LANTERN = WILD.big("stone_lantern", 1, 2, 1, Stuff.WALL, MapColor.STONE, Look.PANE);
    public static final DeferredBlock<BigBlock> STONE_LANTERN_FALLEN = WILD.big("stone_lantern_fallen", 2, 1, 2, Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<ContainerBlock> OFFERING_BOX = WILD.container("offering_box", false, Stuff.WOOD, MapColor.WOOD, null);
    public static final DeferredBlock<BigBlock> EMA_RACK = WILD.big("ema_rack", 2, 2, 1, Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<BigBlock> JIZO = WILD.big("jizo", 1, 2, 1, Stuff.WALL, MapColor.STONE, Look.FIGURE);
    public static final DeferredBlock<PropBlock> CHOISHI = WILD.prop("choishi", Stuff.WALL, MapColor.STONE, Look.CHO);

    // --- shrine: its carpentry (6) ---
    public static final DeferredBlock<Block> BARK_ROOF = WILD.cube("bark_roof", Stuff.STRAW, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<StairBlock> BARK_ROOF_STAIRS = WILD.stairs("bark_roof_stairs", BARK_ROOF, Stuff.STRAW, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<SlabBlock> BARK_ROOF_SLAB = WILD.slab("bark_roof_slab", Stuff.STRAW, MapColor.TERRACOTTA_CYAN);
    /** {@code broken}: one climbs and shoots through it. */
    public static final DeferredBlock<PropBlock> LATTICE_PANEL = WILD.prop("lattice_panel", Stuff.WOOD, MapColor.TERRACOTTA_BROWN, Look.PANE);
    public static final DeferredBlock<AxisBlock> HEAVY_TIMBER = WILD.add("heavy_timber", () -> new AxisBlock("heavy_timber", BlockSet.thing(Stuff.TIMBER, MapColor.PODZOL)));
    /** Searched at cell [1, 1, 0]: its doors. {@code variant}: which corner of its roof has gone, facing it the left or the right. */
    public static final DeferredBlock<BigContainerBlock> HOKORA = WILD.bigContainer("hokora", 3, 4, 3, 4, Stuff.WOOD, MapColor.WOOD, Look.VARIANT2);

    // --- forest: old trees and what grows about them (7); those of wood leave some, once each ---
    public static final DeferredBlock<BigBlock> GREAT_TRUNK = WILD.big("great_trunk", 3, 4, 3, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT, true);
    public static final DeferredBlock<BigBlock> GREAT_TRUNK_TOP = WILD.big("great_trunk_top", 3, 4, 3, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT_END, true);
    public static final DeferredBlock<BigBlock> GREAT_ROOTS = WILD.big("great_roots", 5, 3, 5, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT_END, true);
    /** {@code run}: it comes in at its front; it goes out behind, on its right (facing north: to the east), on both, or not at all. */
    public static final DeferredBlock<PropBlock> TREE_ROOT = WILD.prop("tree_root", Stuff.WOOD, MapColor.PODZOL, Look.ROOT_RUN, true);
    public static final DeferredBlock<BigBlock> GREAT_LOG = WILD.big("great_log", 2, 2, 4, Stuff.TIMBER, MapColor.PODZOL, Look.LOG, true);
    public static final DeferredBlock<PlantBlock> FERN = WILD.plant("fern", false, Look.VARIANT);
    public static final DeferredBlock<BigBlock> GREAT_STUMP = WILD.big("great_stump", 3, 1, 3, Stuff.TIMBER, MapColor.PODZOL, null, true);

    // --- things: what people left (4), all but the drum walked through ---
    public static final DeferredBlock<PropBlock> LEFT_BEHIND = WILD.loose("left_behind", false, Stuff.CLOTH, MapColor.NONE, Look.THING);
    /** Knotted round a post or a branch: this way up. */
    public static final DeferredBlock<PropBlock> WHITE_STRIP = WILD.loose("white_strip", false, Stuff.CLOTH, MapColor.NONE);
    public static final DeferredBlock<PropBlock> OFFERING_SET = WILD.loose("offering_set", false, Stuff.CERAMIC, MapColor.NONE, Look.OFFERING);
    /** An oil drum somebody had a fire in. */
    public static final DeferredBlock<PropBlock> BURNT_DRUM = WILD.prop("burnt_drum", Stuff.TIN, MapColor.TERRACOTTA_BROWN);

    // --- graves: a family's, on a rise by the fields (3) ---
    public static final DeferredBlock<BigBlock> GRAVESTONE = WILD.big("gravestone", 1, 2, 1, Stuff.WALL, MapColor.STONE, Look.GRAVE);
    /** As thin as an arm: one walks past it, not into it. */
    public static final DeferredBlock<PropBlock> GRAVE_POST = WILD.loose("grave_post", false, Stuff.WOOD, MapColor.WOOD, Look.GRAVE_POST);
    /** They flower in the week of the dead, in September, when they have no leaves; people set them round graves. The one strong colour out here. */
    public static final DeferredBlock<PlantBlock> SPIDER_LILY = WILD.plant("spider_lily", false, Look.VARIANT);

    // --- mast: pylons and their ropes (6) ---
    public static final DeferredBlock<BigBlock> PYLON_BASE = WILD.big("pylon_base", 7, 8, 7, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_BODY = WILD.big("pylon_body", 3, 4, 3, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_HEAD = WILD.big("pylon_head", 9, 5, 3, Stuff.STEEL, MapColor.COLOR_BROWN);
    /** It says itself how it goes and where on a mast it begins. */
    public static final DeferredBlock<RopeBlock> STEEL_CABLE = WILD.add("steel_cable", () -> new RopeBlock(BlockSet.thing(Stuff.LIGHT, MapColor.NONE).noCollission()));
    /** The mast leans away from its feet, which are at the front; the head half goes on behind it, 12 back and 8 up. */
    public static final DeferredBlock<BigBlock> PYLON_FALLEN_FOOT = WILD.big("pylon_fallen_foot", 9, 8, 12, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_FALLEN_HEAD = WILD.big("pylon_fallen_head", 9, 8, 12, Stuff.STEEL, MapColor.COLOR_BROWN);

    // --- firetower: a village's fire watch (3) ---
    /** From the ground up to the platform; whichever way it faces, there is ivy on another of its legs. The column in its middle is free, for a ladder. */
    public static final DeferredBlock<BigBlock> FIRE_TOWER_LEGS = WILD.big("fire_tower_legs", 5, 11, 5, Stuff.STEEL, MapColor.COLOR_BROWN);
    /** Platform, rail and hat. The ladder comes up through its middle, and there the bell hangs, three over the platform's own row. */
    public static final DeferredBlock<BigBlock> FIRE_TOWER_TOP = WILD.big("fire_tower_top", 5, 7, 5, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BellBlock> FIRE_BELL = WILD.add("fire_bell", () -> new BellBlock("fire_bell", BlockSet.thing(Stuff.STEEL, MapColor.TERRACOTTA_BLACK)));

    // --- village (1) ---
    /** {@code variant}: which boards are gone. Where one is, it is open to what falls or is shot; a gap is too narrow for anybody. */
    public static final DeferredBlock<BigBlock> WOODEN_FOOTBRIDGE = WILD.big("wooden_footbridge", 3, 3, 7, Stuff.TIMBER, MapColor.WOOD, Look.VARIANT2);

    // --- inn: the timber houses of the hot springs, under snow (14): painters inn_roof, inn_walls, inn_wood, inn_front ---
    public static final DeferredBlock<Block> ROOF_SNOW = WILD.cube("roof_snow", Stuff.SNOWY_TILE, MapColor.SNOW);
    public static final DeferredBlock<StairBlock> ROOF_SNOW_STAIRS = WILD.stairs("roof_snow_stairs", ROOF_SNOW, Stuff.SNOWY_TILE, MapColor.SNOW);
    public static final DeferredBlock<SnowSlopeBlock> ROOF_SNOW_SLOPE = WILD.add("roof_snow_slope", () -> new SnowSlopeBlock("roof_snow_slope", BlockSet.material(Stuff.SNOWY_TILE, MapColor.SNOW).isValidSpawn((state, level, pos, type) -> false)));
    public static final DeferredBlock<Block> INN_WALL = WILD.cube("inn_wall", Stuff.WALL, MapColor.TERRACOTTA_WHITE);
    public static final DeferredBlock<Block> INN_WALL_WORN = WILD.cube("inn_wall_worn", Stuff.WALL, MapColor.TERRACOTTA_WHITE);
    public static final DeferredBlock<Block> VALLEY_STONE = WILD.cube("valley_stone", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<StairBlock> VALLEY_STONE_STAIRS = WILD.stairs("valley_stone_stairs", VALLEY_STONE, Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> VALLEY_STONE_SLAB = WILD.slab("valley_stone_slab", Stuff.WALL, MapColor.STONE);
    public static final DeferredBlock<PropBlock> TIMBER_RAIL = WILD.prop("timber_rail", Stuff.WOOD, MapColor.WOOD, InnLooks.RAIL);
    /** Of paper on a lattice; it slides as the wooden one of the towns does. */
    public static final DeferredBlock<SlidingDoorBlock> SHOJI_DOOR = WILD.add("shoji_door",
            () -> new SlidingDoorBlock(BlockSetType.BAMBOO, BlockSet.thing(Stuff.WOOD, MapColor.WOOD).pushReaction(PushReaction.DESTROY)));
    public static final DeferredBlock<PropBlock> BAMBOO_FENCE = WILD.prop("bamboo_fence", Stuff.WOOD, MapColor.WOOD, InnLooks.FENCE);
    public static final DeferredBlock<PlantBlock> ICICLES = WILD.add("icicles",
            () -> new PlantBlock("icicles", true, InnLooks.ICE, BlockSet.plant().mapColor(MapColor.ICE).sound(SoundType.GLASS)));
    public static final DeferredBlock<BigBlock> KARAHAFU_PORCH = WILD.big("karahafu_porch", 5, 4, 2, Stuff.TIMBER, MapColor.PODZOL, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> INN_SIGN = WILD.big("inn_sign", 3, 1, 1, Stuff.WOOD, MapColor.PODZOL, InnLooks.INN);

    // --- street: what the street of the hot springs has besides (4): painter spring_street ---
    public static final DeferredBlock<PropBlock> CHAIN_POST = WILD.prop("chain_post", Stuff.TIMBER, MapColor.PODZOL, InnLooks.KERB);
    /** Two mantles under one hood, on as many posts as one likes. Of gas there is none any more: broken it gives no light at all. */
    public static final DeferredBlock<TallLampBlock> GAS_LAMP = WILD.add("gas_lamp", () -> new TallLampBlock("gas_lamp", BlockSet.thing(Stuff.STEEL, MapColor.COLOR_BLACK)
            .lightLevel(s -> s.getValue(PowerStateBlock.STATE) == PowerState.ON && s.getValue(TallPowerBlock.HALF) == DoubleBlockHalf.UPPER ? 14 : 0)));
    public static final DeferredBlock<PropBlock> GAS_LAMP_POST = WILD.prop("gas_lamp_post", Stuff.STEEL, MapColor.COLOR_BLACK);
    /** A waterfall as the winter left it. No ice of the game's: nothing melts it, and none of its water comes free. */
    public static final DeferredBlock<Block> ICE_FALL = WILD.cube("ice_fall", Stuff.GLASS, MapColor.ICE);

    // --- farm: a dairy farm in the snow (13): painter farm ---
    public static final DeferredBlock<Block> BARN_BOARDS = WILD.cube("barn_boards", Stuff.WOOD, MapColor.TERRACOTTA_LIGHT_GRAY);
    /** The same where boards have come off: one looks through. */
    public static final DeferredBlock<Block> BARN_BOARDS_GAPS = WILD.add("barn_boards_gaps", () -> new Block(BlockSet.thing(Stuff.WOOD, MapColor.TERRACOTTA_LIGHT_GRAY)));
    public static final DeferredBlock<BigBlock> BARN_DOOR = WILD.big("barn_door", 3, 4, 1, Stuff.WOOD, MapColor.TERRACOTTA_LIGHT_GRAY, Look.VARIANT2);
    public static final DeferredBlock<Block> SILO_BRICK = WILD.cube("silo_brick", Stuff.WALL, MapColor.TERRACOTTA_RED);
    public static final DeferredBlock<BigBlock> SILO_DOME = WILD.big("silo_dome", 7, 4, 7, Stuff.TIN, MapColor.TERRACOTTA_BROWN, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> HAY_ROLL = WILD.big("hay_roll", 2, 2, 2, Stuff.STRAW, MapColor.SNOW, FarmLooks.HAY);
    public static final DeferredBlock<PlantBlock> LOOSE_HAY = WILD.add("loose_hay", () -> new PlantBlock("loose_hay", false, null, BlockSet.plant().mapColor(MapColor.COLOR_YELLOW)));
    public static final DeferredBlock<BigBlock> CATTLE_STALL = WILD.big("cattle_stall", 2, 2, 1, Stuff.STEEL, MapColor.METAL, FarmLooks.STALL);
    public static final DeferredBlock<PropBlock> COW_NAME = WILD.loose("cow_name", true, Stuff.WOOD, MapColor.NONE, FarmLooks.COW);
    public static final DeferredBlock<PropBlock> HALTER = WILD.loose("halter", true, Stuff.CLOTH, MapColor.NONE);
    public static final DeferredBlock<PropBlock> MILK_CAN = WILD.prop("milk_can", Stuff.TIN, MapColor.METAL, FarmLooks.CAN);
    public static final DeferredBlock<PropBlock> PASTURE_FENCE = WILD.prop("pasture_fence", Stuff.WOOD, MapColor.WOOD, FarmLooks.PASTURE);
    public static final DeferredBlock<BigBlock> FARM_TRACTOR = WILD.big("farm_tractor", 2, 2, 3, Stuff.HULK, MapColor.TERRACOTTA_RED);

    // --- snowroad: the road that is shut in winter, and what was left on it (7): painter snowroad ---
    public static final DeferredBlock<Block> SNOWED_ROAD = WILD.cube("snowed_road", Stuff.ROAD, MapColor.SNOW);
    public static final DeferredBlock<Block> SNOWED_ROAD_BARE = WILD.cube("snowed_road_bare", Stuff.ROAD, MapColor.COLOR_BLACK);
    /** With the stroke in the middle of the road, along {@code axis}. */
    public static final DeferredBlock<RotatedPillarBlock> SNOWED_ROAD_LINE = WILD.add("snowed_road_line", () -> new RotatedPillarBlock(BlockSet.material(Stuff.ROAD, MapColor.COLOR_BLACK)));
    /** The one that never came: its cab is searched. */
    public static final DeferredBlock<BigContainerBlock> SNOWPLOUGH = WILD.bigContainer("snowplough", 3, 4, 8, 40, Stuff.HULK, MapColor.COLOR_ORANGE);
    public static final DeferredBlock<BigContainerBlock> SNOWED_CAR = WILD.bigContainer("snowed_car", 2, 2, 4, 12, Stuff.HULK, MapColor.SNOW, FarmLooks.BURIED);
    public static final DeferredBlock<BigBlock> SNOW_FENCE = WILD.big("snow_fence", 2, 3, 1, Stuff.STEEL, MapColor.METAL, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> WINTER_SIGN = WILD.big("winter_sign", 3, 3, 1, Stuff.STEEL, MapColor.COLOR_BLUE, FarmLooks.WINTER);

    private WildBlocks() {}
}
