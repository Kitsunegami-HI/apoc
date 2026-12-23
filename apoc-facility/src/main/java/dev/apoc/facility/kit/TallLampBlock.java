package dev.apoc.facility.kit;

import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.TallPowerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A machine two blocks high that is on, off or broken ({@link TallPowerBlock}) and holds nothing, with the shape its painter gave it. */
public class TallLampBlock extends TallPowerBlock {
    private final Shapes shapes;

    public TallLampBlock(String id, Properties properties) {
        super(HorizontalPropBlock.ShapePreset.FULL, false, properties);
        this.shapes = Shapes.of(id);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.outline(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.collision(state);
    }
}
