package dev.apoc.fx.atmosphere;

import dev.apoc.fx.ApocFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** How far indoors a place is to the atmosphere: 0 out of doors, 1 indoors. */
public final class Indoors {
    /** What trees are made of; other mods add theirs. */
    private static final TagKey<Block> TREES = TagKey.create(Registries.BLOCK, ApocFx.id("trees"));
    /** The sky's light at which a place counts as indoors (fully up to the first, not at all from the second). */
    private static final float INDOOR_LIGHT = 8, OUTDOOR_LIGHT = 14;

    private Indoors() {}

    /** By the light of the sky alone. */
    public static float byLight(Level level, BlockPos at) {
        return 1 - Mth.clamp((level.getBrightness(LightLayer.SKY, at) - INDOOR_LIGHT) / (OUTDOOR_LIGHT - INDOOR_LIGHT), 0, 1);
    }

    /** For the haze: by the light, but under trees it lies as it does in the open, however dark it is there. */
    public static float forHaze(Level level, BlockPos at) {
        float indoors = byLight(level, at);
        return indoors > 0 && underTrees(level, at) ? 0 : indoors;
    }

    /** Whether trees, and no roof, are between {@code at} and the sky. What lets the rain through (a branch, snow, a vine) is neither. */
    private static boolean underTrees(Level level, BlockPos at) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        boolean trees = false;
        for (BlockPos.MutableBlockPos p = at.mutable(); p.getY() < top; p.move(Direction.UP)) {
            BlockState state = level.getBlockState(p);
            if (state.is(TREES)) trees = true;
            else if (Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state)) return false;
        }
        return trees;
    }
}
