package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.VoxelShapes;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A hatch in a ship's deck: a trapdoor that no water gets into, as it gets into none of the game's doors, whether it is open or
 * shut. So what is under it stays dry, and one can climb down out of the sea. In the upper half of its block its lid opens up
 * over the deck, not down into the way as a trapdoor's does. Open, it is climbed as a ladder is.
 */
public class WatertightHatchBlock extends TrapDoorBlock {
    /** The lid as it stands over the deck, and with it the rim round the hole: that one aims at too, but does not bump into. */
    private static final Map<Direction, VoxelShape> LID = new EnumMap<>(Direction.class), RIMMED = new EnumMap<>(Direction.class);

    static {
        VoxelShape lid = Block.box(1, 16, 13, 15, 28, 16), rim = Shapes.join(Block.box(0, 13, 0, 16, 16, 16), Block.box(2, 13, 2, 14, 16, 14), BooleanOp.ONLY_FIRST);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            LID.put(facing, VoxelShapes.rotateHorizontal(lid, facing));
            RIMMED.put(facing, Shapes.or(rim, LID.get(facing)));
        }
    }

    public WatertightHatchBlock(BlockSetType type, Properties properties) {
        super(type, properties);
    }

    @Override
    public MapCodec<? extends TrapDoorBlock> codec() {
        return MapCodec.unit(this);
    }

    private static boolean opensUp(BlockState state) {
        return state.getValue(OPEN) && state.getValue(HALF) == Half.TOP;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return opensUp(state) ? RIMMED.get(state.getValue(FACING)) : super.getShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return opensUp(state) ? LID.get(state.getValue(FACING)) : super.getCollisionShape(state, level, pos, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(WATERLOGGED, false);
    }

    @Override
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return false;
    }

    /** Structures ask this, and nothing else, of whatever they put down where there was water. */
    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return state.getValue(OPEN);
    }
}
