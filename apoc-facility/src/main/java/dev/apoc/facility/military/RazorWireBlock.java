package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.service.MedicalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Functional concertina razor wire coil: slows entities moving through it and inflicts periodic damage + light-bleed
 * injury through {@link MedicalApi} (falling back to vanilla Slowness when apoc-medical is absent).
 */
public class RazorWireBlock extends Block implements SimpleWaterloggedBlock {
    public static final MapCodec<RazorWireBlock> CODEC = simpleCodec(RazorWireBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape SHAPE_NORTH = Block.box(0, 0, 2, 16, 12, 14);
    private static final ResourceLocation INJURY_LIGHT_BLEED = ResourceLocation.fromNamespaceAndPath("apoc_medical", "light_bleed");
    private static final Vec3 SLOW_FACTOR = new Vec3(0.35, 0.45, 0.35);

    public RazorWireBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VoxelShapes.rotateHorizontal(SHAPE_NORTH, state.getValue(FACING));
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        entity.makeStuckInBlock(state, SLOW_FACTOR);
        if (level instanceof ServerLevel server && entity instanceof LivingEntity living && !living.isSpectator()) {
            boolean moving = entity.xOld != entity.getX() || entity.zOld != entity.getZ();
            if (moving && (server.getGameTime() % 20 == 0 || entity.tickCount % 20 == 0)) {
                applyWireHarm(server, living);
            }
        }
    }

    /** Applies razor wire cut damage and light-bleed injury (exposed for direct deterministic GameTesting). */
    public static void applyWireHarm(ServerLevel level, LivingEntity living) {
        float dmg = FacilityConfig.razorWireDamage();
        if (dmg > 0f) {
            living.hurt(level.damageSources().cactus(), dmg);
        }
        float severity = FacilityConfig.razorWireInjurySeverity();
        if (severity > 0f) {
            MedicalApi.get().injure(living, INJURY_LIGHT_BLEED, severity,
                    new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0));
        }
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }
}
