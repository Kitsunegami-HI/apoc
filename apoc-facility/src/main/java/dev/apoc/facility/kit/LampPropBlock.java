package dev.apoc.facility.kit;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.PowerStateBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A lamp that is on, off or broken ({@link PowerStateBlock}), with the shape its painter gave it. */
public class LampPropBlock extends PowerStateBlock {
    private final Shapes shapes;

    /**
     * @param onWall    whether it is put on a wall
     * @param defaultOn whether it shines when it is put down
     */
    public LampPropBlock(String id, boolean onWall, boolean defaultOn, Properties properties) {
        super(HorizontalPropBlock.ShapePreset.FULL, onWall, defaultOn, properties);
        this.shapes = Shapes.of(id);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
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
