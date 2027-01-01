package dev.apoc.mystery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A thin, double-sided trade board hanging below the end of a shop beam. */
final class ShopBoard extends Block {
    static void register(IEventBus bus) {
        var boards = DeferredRegister.createBlocks(Mystery.ID);
        for (String trade : new String[]{"tea", "cloth", "wine", "books", "clay", "dye", "boat", "shoes"}) {
            boards.register("board_" + trade, ShopBoard::new);
        }
        boards.register(bus);
    }

    private ShopBoard() {
        super(BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS).strength(.6f).noOcclusion());
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_AXIS);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90, COUNTERCLOCKWISE_90 -> state.cycle(BlockStateProperties.HORIZONTAL_AXIS);
            default -> state;
        };
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.X
                ? box(0,0,7,16,16,9) : box(7,0,0,9,16,16);
    }
}
