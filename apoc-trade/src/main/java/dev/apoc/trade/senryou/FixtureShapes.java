package dev.apoc.trade.senryou;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Shapes drawn facing north, turned the way a block state's {@code y} turns its model: clockwise seen from above. */
final class FixtureShapes {
    private FixtureShapes() {}

    static VoxelShape turned(VoxelShape north, Direction facing) {
        if (facing == Direction.NORTH) return north;
        VoxelShape[] out = {Shapes.empty()};
        north.forAllBoxes((x0, y0, z0, x1, y1, z1) -> out[0] = Shapes.or(out[0], switch (facing) {
            case EAST -> Shapes.box(1 - z1, y0, x0, 1 - z0, y1, x1);
            case SOUTH -> Shapes.box(1 - x1, y0, 1 - z1, 1 - x0, y1, 1 - z0);
            case WEST -> Shapes.box(z0, y0, 1 - x1, z1, y1, 1 - x0);
            default -> Shapes.box(x0, y0, z0, x1, y1, z1);
        }));
        return out[0].optimize();
    }
}
