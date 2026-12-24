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
import dev.apoc.facility.town.TownGroundBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * What stands and lies in the country away from the towns: a shrine in the woods and its stairs, old trees as thick as a
 * room, a row of pylons, the slopes one walks up. apoc-land's places are built of them. A section is a file of painters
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

    // --- forest: old trees and what grows about them (7) ---
    public static final DeferredBlock<BigBlock> GREAT_TRUNK = WILD.big("great_trunk", 3, 4, 3, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT);
    public static final DeferredBlock<BigBlock> GREAT_TRUNK_TOP = WILD.big("great_trunk_top", 3, 4, 3, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT_END);
    public static final DeferredBlock<BigBlock> GREAT_ROOTS = WILD.big("great_roots", 5, 3, 5, Stuff.TIMBER, MapColor.PODZOL, Look.GIANT_END);
    /** {@code run}: it comes in at its front; it goes out behind, on its right (facing north: to the east), on both, or not at all. */
    public static final DeferredBlock<PropBlock> TREE_ROOT = WILD.prop("tree_root", Stuff.WOOD, MapColor.PODZOL, Look.ROOT_RUN);
    public static final DeferredBlock<BigBlock> GREAT_LOG = WILD.big("great_log", 2, 2, 4, Stuff.TIMBER, MapColor.PODZOL, Look.LOG);
    public static final DeferredBlock<PlantBlock> FERN = WILD.plant("fern", false, Look.VARIANT);
    public static final DeferredBlock<BigBlock> GREAT_STUMP = WILD.big("great_stump", 3, 1, 3, Stuff.TIMBER, MapColor.PODZOL);

    // --- things: what people left (4), all but the drum walked through ---
    public static final DeferredBlock<PropBlock> LEFT_BEHIND = WILD.loose("left_behind", false, Stuff.CLOTH, MapColor.NONE, Look.THING);
    /** Knotted round a post or a branch: this way up. */
    public static final DeferredBlock<PropBlock> WHITE_STRIP = WILD.loose("white_strip", false, Stuff.CLOTH, MapColor.NONE);
    public static final DeferredBlock<PropBlock> OFFERING_SET = WILD.loose("offering_set", false, Stuff.CERAMIC, MapColor.NONE, Look.OFFERING);
    /** An oil drum somebody had a fire in. */
    public static final DeferredBlock<PropBlock> BURNT_DRUM = WILD.prop("burnt_drum", Stuff.TIN, MapColor.TERRACOTTA_BROWN);

    // --- mast: pylons and their ropes (6) ---
    public static final DeferredBlock<BigBlock> PYLON_BASE = WILD.big("pylon_base", 7, 8, 7, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_BODY = WILD.big("pylon_body", 3, 4, 3, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_HEAD = WILD.big("pylon_head", 9, 5, 3, Stuff.STEEL, MapColor.COLOR_BROWN);
    /** It says itself how it goes and where on a mast it begins. */
    public static final DeferredBlock<RopeBlock> STEEL_CABLE = WILD.add("steel_cable", () -> new RopeBlock(BlockSet.thing(Stuff.LIGHT, MapColor.NONE).noCollission()));
    /** The mast leans away from its feet, which are at the front; the head half goes on behind it, 12 back and 8 up. */
    public static final DeferredBlock<BigBlock> PYLON_FALLEN_FOOT = WILD.big("pylon_fallen_foot", 9, 8, 12, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> PYLON_FALLEN_HEAD = WILD.big("pylon_fallen_head", 9, 8, 12, Stuff.STEEL, MapColor.COLOR_BROWN);

    // --- ground: the earth that lies against a step of one (5) ---
    public static final DeferredBlock<BankBlock> TURF_BANK = WILD.add("turf_bank", () -> new BankBlock(bank(MapColor.TERRACOTTA_LIGHT_GREEN, SoundType.GRASS)));
    public static final DeferredBlock<BankBlock> SOIL_BANK = WILD.add("soil_bank", () -> new BankBlock(bank(MapColor.COLOR_BROWN, SoundType.GRAVEL)));
    public static final DeferredBlock<BankBlock> MUD_BANK = WILD.add("mud_bank", () -> new BankBlock(bank(MapColor.TERRACOTTA_WHITE, SoundType.PACKED_MUD)));
    public static final DeferredBlock<BankBlock> ASH_BANK = WILD.add("ash_bank", () -> new BankBlock(bank(MapColor.COLOR_LIGHT_GRAY, SoundType.SAND)));
    public static final DeferredBlock<BankBlock> BURNT_BANK = WILD.add("burnt_bank", () -> new BankBlock(bank(MapColor.TERRACOTTA_BLACK, SoundType.GRAVEL)));

    // --- village (1) ---
    /** {@code variant}: which boards are gone. Where one is, it is open to what falls or is shot; a gap is too narrow for anybody. */
    public static final DeferredBlock<BigBlock> WOODEN_FOOTBRIDGE = WILD.big("wooden_footbridge", 3, 3, 7, Stuff.TIMBER, MapColor.WOOD, Look.VARIANT2);

    /** Earth, but no block's worth of it: whatever measures the land sees the ground under it. */
    private static BlockBehaviour.Properties bank(MapColor color, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(0.5f).sound(sound).noOcclusion().forceSolidOff().noLootTable()
                .isValidSpawn((state, level, pos, type) -> false);
    }

    private WildBlocks() {}
}
