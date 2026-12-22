package dev.apoc.raid.nest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A nest's veins, over walls, floors and ceilings: nothing holds them up but what they are on, and nothing is kept in the
 * block; whose they are {@link Nests} knows by where they are. They do not grow or spread of themselves. Whatever takes
 * one away but the nest itself tears it ({@link Nests#torn}).
 */
public class VeinBlock extends MultifaceBlock {
    public static final MapCodec<VeinBlock> CODEC = simpleCodec(VeinBlock::new);
    private final MultifaceSpreader spreader = new MultifaceSpreader(this);

    public VeinBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<VeinBlock> codec() {
        return CODEC;
    }

    @Override
    public MultifaceSpreader getSpreader() {
        return spreader;
    }

    /** One on these sides (bits by {@link Direction#ordinal}). */
    public BlockState on(int faces) {
        BlockState state = defaultBlockState();
        for (Direction d : DIRECTIONS) if ((faces >> d.ordinal() & 1) != 0) state = state.setValue(getFaceProperty(d), true);
        return state;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel) Nests.tears(player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        super.onRemove(state, level, pos, now, moved);
        if (level instanceof ServerLevel server && !now.is(this)) Nests.torn(server, pos);
    }
}
