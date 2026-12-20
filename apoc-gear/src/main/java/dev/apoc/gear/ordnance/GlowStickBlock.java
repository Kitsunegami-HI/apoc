package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.GearConfig;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Placed chemical glowstick or burning road flare lying flat on the floor.
 * Visible chemlights emit local colored light (level 9); {@link GlowKind#IR} emits zero vanilla light
 * and only reveals its beacon silhouette when viewed under night vision; {@link GlowKind#FLARE}
 * burns intensely (level 14) for 60 seconds and is gone. A chemlight a player puts down or throws glows for
 * {@link GearConfig#chemlightTicks} (a scheduled tick, so counted only while it is loaded) and is gone; one a structure
 * or a command puts there is not timed, and glows for good.
 */
public class GlowStickBlock extends BaseEntityBlock {
    public enum GlowKind {
        GREEN("chemlight_green", 9, false),
        RED("chemlight_red", 9, false),
        BLUE("chemlight_blue", 9, false),
        IR("chemlight_ir", 0, false),
        FLARE("road_flare", 14, true);

        public final String id;
        public final int lightLevel;
        public final boolean burnsOut;

        GlowKind(String id, int lightLevel, boolean burnsOut) {
            this.id = id;
            this.lightLevel = lightLevel;
            this.burnsOut = burnsOut;
        }
    }

    public static final MapCodec<GlowStickBlock> CODEC = simpleCodec(p -> new GlowStickBlock(GlowKind.GREEN, p));
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    private static final VoxelShape SHAPE = Block.box(3.5, 0.0, 3.5, 12.5, 2.5, 12.5);

    private final GlowKind kind;

    public GlowStickBlock(GlowKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, true));
    }

    public GlowKind kind() {
        return kind;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    /** Put down by hand: its glow is timed. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        startGlow(level, pos);
    }

    /**
     * Times the glow of the chemlight a player has just put at {@code pos}, by hand or thrown; a road flare burns out
     * instead. Structures and commands do not call it, so theirs glow for good.
     */
    public void startGlow(Level level, BlockPos pos) {
        if (!level.isClientSide && kind != GlowKind.FLARE) level.scheduleTick(pos, this, GearConfig.chemlightTicks());
    }

    /** A chemlight's glow is spent: it is gone. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (kind != GlowKind.FLARE) level.removeBlock(pos, false);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        // Picked up or gone: its glow's tick goes too, else one put down there again would go out when this one would have.
        if (level instanceof ServerLevel server && !state.is(newState.getBlock())) {
            server.getBlockTicks().clearArea(new BoundingBox(pos));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        if (kind == GlowKind.IR) return 0;
        return state.getValue(LIT) ? kind.lightLevel : 0;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(LIT, true);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighborState,
            LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighborState, level, pos, neighborPos);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (kind == GlowKind.FLARE || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack drop = new ItemStack(asItem());
            if (!player.getInventory().add(drop)) {
                player.drop(drop, false);
            }
            level.removeBlock(pos, false);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.55F, 1.25F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        if (kind == GlowKind.FLARE || kind == GlowKind.IR) {
            return new GlowStickBlockEntity(pos, state);
        }
        return null;
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (kind != GlowKind.FLARE) return null;
        return createTickerHelper(type, Ordnance.GLOW_STICK_BE.get(),
                level.isClientSide ? GlowStickBlockEntity::tickClient : GlowStickBlockEntity::tickServer);
    }
}
