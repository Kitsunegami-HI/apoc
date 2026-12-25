package dev.apoc.facility.land;

import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.Stuff;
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
    /** What stands out from a bank over the water. It is no ice of the game's: nothing melts it, and none of its water comes free. */
    public static final DeferredBlock<Block> SHORE_ICE = LAND.add("shore_ice", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.ICE).strength(0.5f).friction(0.98f).sound(SoundType.GLASS)));

    private static BlockBehaviour.Properties earth(MapColor color, float hardness, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(hardness).sound(sound);
    }

    private LandBlocks() {}
}
