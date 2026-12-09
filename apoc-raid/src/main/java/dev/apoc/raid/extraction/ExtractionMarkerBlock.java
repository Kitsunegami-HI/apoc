package dev.apoc.raid.extraction;

import com.mojang.serialization.MapCodec;
import dev.apoc.raid.RaidConfig;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A fixed extraction point's marker (design doc: landmarks or marker blocks). Its block entity keeps the circle's
 * radius; the point is registered in {@link ExtractionPoints} as the block is placed and as its chunk loads, and
 * breaking the block takes it out.
 */
public class ExtractionMarkerBlock extends BaseEntityBlock {
    public static final MapCodec<ExtractionMarkerBlock> CODEC = simpleCodec(ExtractionMarkerBlock::new);

    public ExtractionMarkerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<ExtractionMarkerBlock> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ExtractionMarkerBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        // At once, not only when the block entity loads (NeoForge does that on the next tick); it may give its own radius then.
        if (!oldState.is(state.getBlock()) && level instanceof ServerLevel server) {
            ExtractionMarkerBlockEntity marker = level.getBlockEntity(pos) instanceof ExtractionMarkerBlockEntity m ? m : null;
            ExtractionPoints.of(server.getServer()).putMarker(GlobalPos.of(level.dimension(), pos.immutable()),
                    marker != null ? marker.radius() : RaidConfig.pointRadius(), marker != null ? marker.requires() : Requirement.NONE);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server) {
            ExtractionPoints.of(server.getServer()).removeMarker(GlobalPos.of(level.dimension(), pos.immutable()));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
