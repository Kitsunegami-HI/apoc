package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Emplacement shell for heavy weapons ({@code heavy_machine_gun}, {@code mortar}, {@code auto_turret}). Exposes only
 * {@code facing} and {@code broken} with split multipart mount/barrel models so firing behavior can be wired later on
 * the same block ID without breaking placed structures. The machine gun fires:
 * {@link dev.apoc.facility.weapon.HeavyMachineGunBlock}.
 */
public class FixedWeaponBlock extends Block {
    public static final MapCodec<FixedWeaponBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            HorizontalPropBlock.ShapePreset.CODEC.fieldOf("preset").forGetter(b -> b.preset),
            propertiesCodec()
    ).apply(i, FixedWeaponBlock::new));

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");

    private final HorizontalPropBlock.ShapePreset preset;

    public FixedWeaponBlock(HorizontalPropBlock.ShapePreset preset, Properties properties) {
        super(properties);
        this.preset = preset;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(BROKEN, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return preset.shape(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(BROKEN, false);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Mobs should path around emplacements rather than walking into non-full-cube props. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BROKEN);
    }
}
