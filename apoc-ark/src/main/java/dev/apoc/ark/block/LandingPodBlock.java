package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.landing.PodLaunches;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A landing pod in the pod bay: use it to launch. In M1 every pod is an emergency pod (a random site in the ark's
 * region); the standard pod, choosing a site on the map, comes with apoc-map's map widget. Everyone may use it on the
 * hull ({@code #apoc_ark:usable_by_non_builders}).
 */
public final class LandingPodBlock extends Block {
    public static final MapCodec<LandingPodBlock> CODEC = simpleCodec(LandingPodBlock::new);

    public LandingPodBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<LandingPodBlock> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) PodLaunches.launch(sp, PodLaunches.EMERGENCY);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
