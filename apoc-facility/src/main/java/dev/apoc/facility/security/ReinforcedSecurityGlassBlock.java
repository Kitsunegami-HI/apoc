package dev.apoc.facility.security;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;

/**
 * Panoramic indestructible laminated security glass for customs offices, port control towers,
 * and other non-military locked vaults. Adjacent glass blocks cull shared internal faces so a
 * double-layer enclosure remains clear to look through.
 */
public class ReinforcedSecurityGlassBlock extends TransparentBlock {
    public static final MapCodec<ReinforcedSecurityGlassBlock> CODEC = simpleCodec(ReinforcedSecurityGlassBlock::new);

    public ReinforcedSecurityGlassBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends TransparentBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}
