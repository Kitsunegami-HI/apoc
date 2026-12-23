package dev.apoc.facility.land;

import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.kit.Stuff;
import dev.apoc.facility.town.TownGroundBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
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

    private static BlockBehaviour.Properties earth(MapColor color, float hardness, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(hardness).sound(sound);
    }

    private LandBlocks() {}
}
