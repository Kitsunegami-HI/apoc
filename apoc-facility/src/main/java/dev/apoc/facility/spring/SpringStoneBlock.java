package dev.apoc.facility.spring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The floor of a hot spring. All the water that stands on it, {@link #HIGH} blocks at most, is hot: it steams, bubbles rise
 * in it, and who is in it is warm ({@link Springs}). It does nothing else, and nothing without water.
 */
public class SpringStoneBlock extends Block {
    /** So many blocks of water it heats, one over another. */
    public static final int HIGH = 8;

    public SpringStoneBlock(Properties properties) {
        super(properties);
    }

    /** Whether there is hot water at {@code at}: water, and nothing but water between it and one of these. */
    public static boolean hot(BlockGetter level, BlockPos at) {
        BlockPos.MutableBlockPos down = at.mutable();
        for (int i = 0; i < HIGH && level.getFluidState(down).is(FluidTags.WATER); i++) if (level.getBlockState(down.move(0, -1, 0)).getBlock() instanceof SpringStoneBlock) return true;
        return false;
    }

    /** The first block over the water that stands on it; null if none does, or something lies on that. */
    public static BlockPos surface(BlockGetter level, BlockPos stone) {
        BlockPos.MutableBlockPos up = stone.mutable().move(0, 1, 0);
        if (!level.getFluidState(up).is(FluidTags.WATER)) return null;
        for (int i = 0; i < HIGH && level.getFluidState(up).is(FluidTags.WATER); i++) up.move(0, 1, 0);
        return level.getBlockState(up).isAir() ? up.immutable() : null;
    }

    /** Steam over the water, bubbles in it, and what one hears of them: in a pool of seventy stones some nine of them are asked a tick, so that is once in five seconds. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        BlockPos over = surface(level, pos);
        if (over == null) return;
        double x = pos.getX() + random.nextDouble(), z = pos.getZ() + random.nextDouble(), top = over.getY() - 1 + level.getFluidState(over.below()).getHeight(level, over.below());
        if (random.nextInt(6) == 0) level.addParticle(Springs.STEAM.get(), x, top + 0.05, z, 0, 0, 0);
        if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.BUBBLE, pos.getX() + random.nextDouble(), pos.getY() + 1.1, pos.getZ() + random.nextDouble(), 0, 0.04, 0);
        if (random.nextInt(900) == 0) level.playLocalSound(x, top, z, Springs.BUBBLE.get(), SoundSource.BLOCKS, 0.3f + 0.3f * random.nextFloat(), 0.8f + 0.4f * random.nextFloat(), false);
    }
}
