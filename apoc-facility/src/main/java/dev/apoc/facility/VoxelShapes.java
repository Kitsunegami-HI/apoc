package dev.apoc.facility;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Rotates north-facing VoxelShapes horizontally without allocating per-tick. */
public final class VoxelShapes {
    private VoxelShapes() {}

    public static VoxelShape rotateHorizontal(VoxelShape northShape, Direction facing) {
        if (facing == Direction.NORTH || facing.getAxis().isVertical()) return northShape;
        VoxelShape[] buffer = new VoxelShape[]{Shapes.empty()};
        northShape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            VoxelShape rotated = switch (facing) {
                case EAST -> Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX);
                case SOUTH -> Shapes.box(1.0 - maxX, minY, 1.0 - maxZ, 1.0 - minX, maxY, 1.0 - minZ);
                case WEST -> Shapes.box(minZ, minY, 1.0 - maxX, maxZ, maxY, 1.0 - minX);
                default -> Shapes.box(minX, minY, minZ, maxX, maxY, maxZ);
            };
            buffer[0] = Shapes.or(buffer[0], rotated);
        });
        return buffer[0];
    }
}
