package dev.apoc.facility.manor;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;

/** An abandoned house in the hills, drawn by {@code manor.py} and {@code manor_out.py}. */
public final class ManorBlocks {
    public static final BlockSet MANOR = new BlockSet();

    // --- Inside (14) ---
    public static final DeferredBlock<Block> MANOR_WALLPAPER = MANOR.cube("manor_wallpaper", Stuff.WALL, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<Block> MANOR_WALLPAPER_WORN = MANOR.cube("manor_wallpaper_worn", Stuff.WALL, MapColor.TERRACOTTA_CYAN);
    public static final DeferredBlock<Block> MANOR_FLOOR = MANOR.cube("manor_floor", Stuff.TIMBER, MapColor.COLOR_BROWN);
    public static final DeferredBlock<Block> MANOR_CEILING = MANOR.cube("manor_ceiling", Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_CEILING_BROKEN = MANOR.loose("manor_ceiling_broken", false, Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_WAINSCOT = MANOR.prop("manor_wainscot", Stuff.TIMBER, MapColor.TERRACOTTA_LIGHT_GREEN);
    public static final DeferredBlock<PropBlock> MANOR_CORNICE = MANOR.loose("manor_cornice", true, Stuff.TIMBER, MapColor.QUARTZ, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> MANOR_WINDOW = MANOR.big("manor_window", 3, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<BigBlock> MANOR_CURTAIN = MANOR.big("manor_curtain", 2, 4, 1, Stuff.CLOTH, MapColor.QUARTZ, Look.VARIANT);
    public static final DeferredBlock<PropBlock> MANOR_CURTAIN_ROD = MANOR.loose("manor_curtain_rod", true, Stuff.LIGHT, MapColor.GOLD);
    public static final DeferredBlock<BigBlock> MANOR_DOORWAY = MANOR.big("manor_doorway", 2, 4, 1, Stuff.TIMBER, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> MANOR_PORTRAIT = MANOR.big("manor_portrait", 2, 2, 1, Stuff.WOOD, MapColor.GOLD, Look.VARIANT2);
    public static final DeferredBlock<PropBlock> MANOR_SCRAPS = MANOR.loose("manor_scraps", false, Stuff.PAPER, MapColor.QUARTZ);
    public static final DeferredBlock<PropBlock> MANOR_PUDDLE = MANOR.loose("manor_puddle", false, Stuff.CLOTH, MapColor.WATER);

    // --- Outside (18) ---
    public static final DeferredBlock<Block> MANOR_STONE = MANOR.cube("manor_stone", Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<StairBlock> MANOR_STONE_STAIRS = MANOR.stairs("manor_stone_stairs", MANOR_STONE, Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<SlabBlock> MANOR_STONE_SLAB = MANOR.slab("manor_stone_slab", Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<Block> MANOR_TRIM = MANOR.cube("manor_trim", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<StairBlock> MANOR_TRIM_STAIRS = MANOR.stairs("manor_trim_stairs", MANOR_TRIM, Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<SlabBlock> MANOR_TRIM_SLAB = MANOR.slab("manor_trim_slab", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<Block> MANOR_TILE = MANOR.cube("manor_tile", Stuff.CERAMIC, MapColor.TERRACOTTA_ORANGE);
    public static final DeferredBlock<Block> MANOR_SLATE = MANOR.cube("manor_slate", Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<StairBlock> MANOR_SLATE_STAIRS = MANOR.stairs("manor_slate_stairs", MANOR_SLATE, Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<SlabBlock> MANOR_SLATE_SLAB = MANOR.slab("manor_slate_slab", Stuff.CERAMIC, MapColor.COLOR_GRAY);
    public static final DeferredBlock<BigBlock> MANOR_ARCH = MANOR.big("manor_arch", 4, 2, 1, Stuff.CONCRETE, MapColor.TERRACOTTA_GRAY);
    public static final DeferredBlock<PropBlock> MANOR_BALUSTRADE = MANOR.prop("manor_balustrade", Stuff.CONCRETE, MapColor.STONE, Look.VARIANT2);
    public static final DeferredBlock<PropBlock> MANOR_CHIMNEY_POTS = MANOR.prop("manor_chimney_pots", Stuff.CERAMIC, MapColor.WARPED_NYLIUM);
    public static final DeferredBlock<BigBlock> MANOR_FINIAL = MANOR.big("manor_finial", 1, 2, 1, Stuff.LIGHT, MapColor.COLOR_BLACK);
    public static final DeferredBlock<BigBlock> MANOR_SHUTTER = MANOR.big("manor_shutter", 1, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.VARIANT);
    public static final DeferredBlock<BigBlock> MANOR_SASH = MANOR.big("manor_sash", 2, 2, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<BigBlock> MANOR_GLASS_DOOR = MANOR.big("manor_glass_door", 2, 4, 1, Stuff.TIMBER, MapColor.QUARTZ, Look.PANE);
    public static final DeferredBlock<PlantBlock> MANOR_ROSE = MANOR.plant("manor_rose", false, Look.VARIANT);

    // --- What stands in its rooms (20) ---
    public static final DeferredBlock<StairBlock> MANOR_STAIRS = MANOR.stairs("manor_stairs", MANOR_FLOOR, Stuff.TIMBER, MapColor.COLOR_BROWN);
    public static final DeferredBlock<PropBlock> MANOR_BANISTER = MANOR.prop("manor_banister", Stuff.WOOD, MapColor.COLOR_BROWN, Look.VARIANT3);
    public static final DeferredBlock<PropBlock> MANOR_CARPET = MANOR.loose("manor_carpet", false, Stuff.CLOTH, MapColor.COLOR_RED);
    public static final DeferredBlock<BigBlock> MANOR_FIREPLACE = MANOR.big("manor_fireplace", 3, 3, 1, Stuff.CONCRETE, MapColor.QUARTZ);
    public static final DeferredBlock<BigBlock> MANOR_MIRROR = MANOR.big("manor_mirror", 2, 3, 1, Stuff.GLASS, MapColor.GOLD);
    public static final DeferredBlock<BigBlock> MANOR_CHANDELIER = MANOR.big("manor_chandelier", 3, 2, 3, Stuff.LIGHT, MapColor.GOLD, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> MANOR_DINING_TABLE = MANOR.big("manor_dining_table", 4, 1, 2, Stuff.WOOD, MapColor.COLOR_BROWN, Look.VARIANT2);
    public static final DeferredBlock<PropBlock> MANOR_CHAIR = MANOR.prop("manor_chair", Stuff.WOOD, MapColor.COLOR_BROWN, Look.VARIANT);
    public static final DeferredBlock<BigContainerBlock> MANOR_SIDEBOARD = MANOR.bigContainer("manor_sideboard", 3, 2, 1, 1, Stuff.WOOD, MapColor.COLOR_BROWN, Look.SHELF);
    public static final DeferredBlock<BigContainerBlock> MANOR_BOOKCASE = MANOR.bigContainer("manor_bookcase", 2, 4, 1, 0, Stuff.WOOD, MapColor.COLOR_BROWN, Look.SHELF);
    public static final DeferredBlock<BigContainerBlock> MANOR_DESK = MANOR.bigContainer("manor_desk", 2, 1, 1, 0, Stuff.WOOD, MapColor.COLOR_BROWN);
    public static final DeferredBlock<PropBlock> MANOR_ARMCHAIR = MANOR.prop("manor_armchair", Stuff.CLOTH, MapColor.COLOR_BROWN, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> MANOR_SOFA = MANOR.big("manor_sofa", 2, 1, 1, Stuff.CLOTH, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> MANOR_CLOCK = MANOR.big("manor_clock", 1, 3, 1, Stuff.WOOD, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> MANOR_BILLIARD_TABLE = MANOR.big("manor_billiard_table", 4, 1, 2, Stuff.WOOD, MapColor.COLOR_GREEN);
    public static final DeferredBlock<BigBlock> MANOR_CUE_RACK = MANOR.big("manor_cue_rack", 2, 3, 1, Stuff.WOOD, MapColor.COLOR_BROWN);
    public static final DeferredBlock<BigBlock> MANOR_FUSUMA = MANOR.big("manor_fusuma", 2, 3, 1, Stuff.PAPER, MapColor.GOLD, Look.VARIANT3);
    public static final DeferredBlock<BigBlock> MANOR_SCROLL = MANOR.big("manor_scroll", 1, 3, 1, Stuff.PAPER, MapColor.SAND);
    public static final DeferredBlock<BigBlock> MANOR_ALTAR = MANOR.big("manor_altar", 2, 3, 1, Stuff.WOOD, MapColor.COLOR_BLACK);
    public static final DeferredBlock<BigBlock> MANOR_PIANO_MARKS = MANOR.big("manor_piano_marks", 2, 1, 2, Stuff.CLOTH, MapColor.COLOR_BROWN);

    private ManorBlocks() {}
}
