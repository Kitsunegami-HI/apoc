package dev.apoc.facility.land;

import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.ContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import dev.apoc.facility.spring.SpringStoneBlock;
import dev.apoc.facility.town.TownGroundBlock;
import dev.apoc.facility.town.TownLeavesBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * The open country between the towns: ash, burnt earth and dried mud, grass gone to seed, dead bushes and trees. apoc-land
 * lays whole landscapes of them, by their ids. Drawn by {@code tools/art/apoc_art/kits/land.py}.
 */
public final class LandBlocks {
    public static final BlockSet LAND = new BlockSet();

    // --- Ground (3) ---
    public static final DeferredBlock<TownGroundBlock> ASH_GROUND = LAND.add("ash_ground",
            () -> new TownGroundBlock(earth(MapColor.COLOR_LIGHT_GRAY, 0.5f, SoundType.SAND), null, true));
    public static final DeferredBlock<TownGroundBlock> BURNT_SOIL = LAND.add("burnt_soil",
            () -> new TownGroundBlock(earth(MapColor.TERRACOTTA_BLACK, 0.5f, SoundType.GRAVEL), null, true));
    public static final DeferredBlock<TownGroundBlock> CRACKED_MUD = LAND.add("cracked_mud",
            () -> new TownGroundBlock(earth(MapColor.TERRACOTTA_WHITE, 0.8f, SoundType.PACKED_MUD), null, false));

    // --- What grows, or grew, and what lies about (6) ---
    public static final DeferredBlock<TallPlantBlock> TALL_DRY_GRASS = LAND.add("tall_dry_grass", () -> new TallPlantBlock(BlockSet.plant()));
    public static final DeferredBlock<PlantBlock> DRY_GRASS = LAND.plant("dry_grass", false, null);
    public static final DeferredBlock<TallPlantBlock> DEAD_REEDS = LAND.add("dead_reeds", () -> new TallPlantBlock(BlockSet.plant().mapColor(MapColor.WOOD)));
    public static final DeferredBlock<PlantBlock> DRY_BUSH = LAND.plant("dry_bush", false, null);
    public static final DeferredBlock<PlantBlock> ASH_COVER = LAND.add("ash_cover",
            () -> new PlantBlock("ash_cover", false, null, BlockSet.plant().mapColor(MapColor.COLOR_LIGHT_GRAY).sound(SoundType.SAND)));
    public static final DeferredBlock<PlantBlock> TWIGS = LAND.add("twigs",
            () -> new PlantBlock("twigs", false, null, BlockSet.plant().mapColor(MapColor.WOOD).sound(SoundType.WOOD)));

    // --- Trees, dead but for the last, which is a living branch for the towns' trunk (5) ---
    public static final DeferredBlock<BareTrunkBlock> BARE_TRUNK = LAND.add("bare_trunk", () -> new BareTrunkBlock("bare_trunk", BlockSet.yielding(Stuff.TIMBER, MapColor.STONE)));
    public static final DeferredBlock<BranchBlock> BARE_BRANCH = LAND.add("bare_branch", () -> new BranchBlock(BlockSet.yielding(Stuff.WOOD, MapColor.STONE).forceSolidOff()));
    public static final DeferredBlock<BareTrunkBlock> CHARRED_TRUNK = LAND.add("charred_trunk", () -> new BareTrunkBlock("charred_trunk", BlockSet.yielding(Stuff.TIMBER, MapColor.COLOR_BLACK)));
    public static final DeferredBlock<BranchBlock> CHARRED_BRANCH = LAND.add("charred_branch", () -> new BranchBlock(BlockSet.yielding(Stuff.WOOD, MapColor.COLOR_BLACK).forceSolidOff()));
    public static final DeferredBlock<BranchBlock> TOWN_BRANCH = LAND.add("town_branch", () -> new BranchBlock(BlockSet.yielding(Stuff.WOOD, MapColor.PODZOL).forceSolidOff()));

    // --- The snow country (8): drawn by kits/snow.py, the birch by land.py. The game's own layer of snow lies on none of them (#minecraft:snow_layer_cannot_survive_on): they have theirs. ---
    public static final DeferredBlock<TownGroundBlock> SNOW_GROUND = LAND.add("snow_ground",
            () -> new TownGroundBlock(earth(MapColor.SNOW, 0.3f, SoundType.SNOW), null, true));
    public static final DeferredBlock<Block> SNOW_ROCK = LAND.cube("snow_rock", Stuff.CONCRETE, MapColor.DEEPSLATE);
    public static final DeferredBlock<BareTrunkBlock> BIRCH_TRUNK = LAND.add("birch_trunk", () -> new BareTrunkBlock("birch_trunk", BlockSet.yielding(Stuff.TIMBER, MapColor.QUARTZ)));
    public static final DeferredBlock<BranchBlock> BIRCH_BRANCH = LAND.add("birch_branch", () -> new BranchBlock(BlockSet.yielding(Stuff.WOOD, MapColor.QUARTZ).forceSolidOff()));
    public static final DeferredBlock<TownLeavesBlock> SNOWY_LEAVES = LAND.add("snowy_leaves", () -> new TownLeavesBlock(MapColor.SNOW));
    public static final DeferredBlock<PlantBlock> DWARF_BAMBOO = LAND.plant("dwarf_bamboo", false, null);
    public static final DeferredBlock<SnowDriftBlock> SNOW_DRIFT = LAND.add("snow_drift", () -> new SnowDriftBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
            .replaceable().forceSolidOff().strength(0.1f).sound(SoundType.SNOW).pushReaction(PushReaction.DESTROY).noLootTable()));
    /** What stands out from a bank over the water. It is no ice of the game's: nothing melts it. Dug out over water it leaves water. */
    public static final DeferredBlock<ShoreIceBlock> SHORE_ICE = LAND.add("shore_ice", () -> new ShoreIceBlock(BlockBehaviour.Properties.of().mapColor(MapColor.ICE).strength(0.5f).friction(0.98f).sound(SoundType.GLASS)));

    // --- Its railway (14): drawn by kits/train.py and railway.py, laid by apoc-land. The train is three pieces three blocks wide; what is in it is on the racks of a saloon. ---
    public static final DeferredBlock<BigBlock> RAILCAR_END = LAND.big("railcar_end", 3, 3, 4, Stuff.HULK, MapColor.SAND, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> RAILCAR_DOOR = LAND.big("railcar_door", 3, 3, 2, Stuff.HULK, MapColor.SAND, Look.VARIANT2);
    public static final DeferredBlock<BigContainerBlock> RAILCAR_SALOON = LAND.bigContainer("railcar_saloon", 3, 3, 4, 15, Stuff.HULK, MapColor.SAND, Look.VARIANT2);
    public static final DeferredBlock<BigBlock> RAIL_TRACK_SNOW = LAND.big("rail_track_snow", 3, 1, 1, Stuff.STEEL, MapColor.SNOW, Look.VARIANT3);
    public static final DeferredBlock<BigBlock> RAIL_BRIDGE = LAND.big("rail_bridge", 3, 2, 1, Stuff.STEEL, MapColor.TERRACOTTA_BROWN);
    public static final DeferredBlock<PropBlock> TELEGRAPH_POLE = LAND.prop("telegraph_pole", Stuff.TIMBER, MapColor.PODZOL);
    public static final DeferredBlock<PropBlock> TELEGRAPH_POLE_ARMS = LAND.prop("telegraph_pole_arms", Stuff.TIMBER, MapColor.PODZOL);
    public static final DeferredBlock<PropBlock> TELEGRAPH_WIRES = LAND.loose("telegraph_wires", false, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<BigBlock> SNOW_POLE = LAND.big("snow_pole", 1, 4, 1, Stuff.LIGHT, MapColor.COLOR_RED);
    /** As that of the towns, and it rings with them. */
    public static final DeferredBlock<CrossingSignalBlock> LEVEL_CROSSING_SIGNAL_SNOW = LAND.big("level_crossing_signal_snow", 3, 3, 1, CrossingSignalBlock::new, Stuff.LIGHT, MapColor.COLOR_YELLOW);
    public static final DeferredBlock<PropBlock> HALT_DECK = LAND.prop("halt_deck", Stuff.WOOD, MapColor.WOOD);
    /** The names of four halts; under the last, which is by the sea, no snow. */
    public static final DeferredBlock<BigBlock> STATION_BOARD = LAND.big("station_board", 3, 2, 1, Stuff.TIN, MapColor.QUARTZ, Look.VARIANT);
    public static final DeferredBlock<BigBlock> HALT_HOUSE = LAND.big("halt_house", 3, 3, 5, Stuff.HULK, MapColor.TERRACOTTA_RED);
    public static final DeferredBlock<ContainerBlock> LEFT_SUITCASE = LAND.container("left_suitcase", false, Stuff.CLOTH, MapColor.COLOR_BROWN, null);

    // --- Its hot springs (4): drawn by kits/spring.py. ---
    public static final DeferredBlock<SpringStoneBlock> SPRING_STONE = LAND.add("spring_stone", () -> new SpringStoneBlock(BlockSet.material(Stuff.CONCRETE, MapColor.WARPED_WART_BLOCK)));
    public static final DeferredBlock<Block> SPRING_ROCK = LAND.cube("spring_rock", Stuff.CONCRETE, MapColor.COLOR_BLACK);
    public static final DeferredBlock<PropBlock> BATH_BUCKET = LAND.prop("bath_bucket", Stuff.WOOD, MapColor.WOOD);
    public static final DeferredBlock<ContainerBlock> CLOTHES_BASKET = LAND.container("clothes_basket", false, Stuff.WOOD, MapColor.WOOD, null);

    private static BlockBehaviour.Properties earth(MapColor color, float hardness, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(hardness).sound(sound);
    }

    private LandBlocks() {}
}
