package dev.apoc.guns.bench;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** Where rounds are pressed by hand ({@link BenchMenu}). It keeps nothing: what is on it is its user's. */
public final class ReloadingBenchBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private static final MapCodec<ReloadingBenchBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Tier.CODEC.fieldOf("tier").forGetter(ReloadingBenchBlock::tier),
            propertiesCodec()
    ).apply(i, ReloadingBenchBlock::new));

    private final Tier tier;

    public ReloadingBenchBlock(Tier tier, Properties properties) {
        super(properties);
        this.tier = tier;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public Tier tier() {
        return tier;
    }

    @Override
    protected MapCodec<ReloadingBenchBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos at, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer user) BenchMenu.open(user, at, this);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    // --- its lever

    @Override
    public BlockEntity newBlockEntity(BlockPos at, BlockState state) {
        return new BenchBlockEntity(at, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return !level.isClientSide() ? null : (l, at, s, bench) -> ((BenchBlockEntity) bench).tick();
    }

    @Override
    protected boolean triggerEvent(BlockState state, Level level, BlockPos at, int event, int is) {
        return level.getBlockEntity(at) instanceof BenchBlockEntity bench && bench.triggerEvent(event, is);
    }
}
