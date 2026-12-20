package dev.apoc.raid.collectible;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lightweight placeable collectible display block: no BlockEntity, no constant tick, non-full VoxelShape so
 * {@code PlacedBlocks.isStructural} ignores it and it consumes zero entity slots in Ark cabins.
 */
public class CollectibleBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private final CollectibleSpec spec;
    private final MapCodec<CollectibleBlock> codec;

    public CollectibleBlock(CollectibleSpec spec) {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.GOLD)
                .strength(0.3f)
                .sound(SoundType.METAL)
                .noOcclusion()
                .lightLevel(state -> state.getValue(ACTIVE) ? spec.activeLight() : spec.baseLight())
                .pushReaction(PushReaction.DESTROY));
        this.spec = spec;
        this.codec = MapCodec.unit(this);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    public CollectibleSpec spec() {
        return spec;
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return codec;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(ACTIVE, false);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return spec.shape();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!PlayerActionEvent.allowed(player, Collectibles.PLAY_ACTION)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel serverLevel) {
            boolean wasActive = state.getValue(ACTIVE);
            spec.trigger(serverLevel, Vec3.atCenterOf(pos), player, wasActive);
            if (spec.toggleable()) {
                serverLevel.setBlock(pos, state.setValue(ACTIVE, !wasActive), Block.UPDATE_ALL);
            } else if (spec.autoResetTicks() > 0) {
                serverLevel.setBlock(pos, state.setValue(ACTIVE, true), Block.UPDATE_ALL);
                serverLevel.scheduleTick(pos, this, spec.autoResetTicks());
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(ACTIVE) && !spec.toggleable()) {
            level.setBlock(pos, state.setValue(ACTIVE, false), Block.UPDATE_ALL);
        }
    }
}
