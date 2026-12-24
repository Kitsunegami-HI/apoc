package dev.apoc.facility.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

class ShapesTest {
    private static final BlockState FURNACE = Blocks.FURNACE.defaultBlockState();

    private static Shapes read(String json) {
        return Shapes.read(new StringReader(json));
    }

    private static void is(VoxelShape shape, double... box) {
        AABB b = shape.bounds();
        double[] have = {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
        for (int i = 0; i < 6; i++) assertEquals(box[i], 16 * have[i], 1e-6, "side " + i + " of " + b);
    }

    @Test
    void turnsWithTheBlock() {
        Shapes shapes = read("{\"\": [[2, 0, 0, 16, 8, 4]]}");
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.FACING, Direction.NORTH)), 2, 0, 0, 16, 8, 4);
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.FACING, Direction.EAST)), 12, 0, 2, 16, 8, 16);
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.FACING, Direction.SOUTH)), 0, 0, 12, 14, 8, 16);
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.FACING, Direction.WEST)), 0, 0, 0, 4, 8, 14);
    }

    @Test
    void goesByTheKeyThatSaysMost() {
        Shapes shapes = read("{\"lit=true,facing=west\": [[0, 0, 0, 1, 1, 1]], \"\": [[0, 0, 0, 16, 4, 16]], \"lit=true\": [[0, 0, 0, 16, 8, 16]]}");
        is(shapes.outline(FURNACE), 0, 0, 0, 16, 4, 16);
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.LIT, true)), 0, 0, 0, 16, 8, 16);
        // One that names the facing stands as it is given.
        is(shapes.outline(FURNACE.setValue(FurnaceBlock.LIT, true).setValue(FurnaceBlock.FACING, Direction.WEST)), 0, 0, 0, 1, 1, 1);
    }

    @Test
    void isWalkedThroughWithoutBoxes() {
        Shapes shapes = read("{\"\": [[0, 0, 6, 16, 16, 10]], \"lit=true\": []}");
        BlockState lit = FURNACE.setValue(FurnaceBlock.LIT, true);
        assertTrue(shapes.collision(lit).isEmpty());
        is(shapes.outline(lit), 0, 0, 0, 16, 16, 16);
        is(shapes.collision(FURNACE), 0, 0, 6, 16, 16, 10);
        assertFalse(shapes.through());
        assertTrue(read("{\"\": []}").through());
    }

    @Test
    void liesOnItsBackOrItsFace() {
        Shapes shapes = read("{\"\": [[0, 2, 0, 16, 8, 4]]}");
        BlockState dispenser = Blocks.DISPENSER.defaultBlockState();
        is(shapes.outline(dispenser.setValue(DispenserBlock.FACING, Direction.NORTH)), 0, 2, 0, 16, 8, 4);
        is(shapes.outline(dispenser.setValue(DispenserBlock.FACING, Direction.UP)), 0, 12, 2, 16, 16, 8);
        is(shapes.outline(dispenser.setValue(DispenserBlock.FACING, Direction.DOWN)), 0, 0, 8, 16, 4, 14);
    }

    @Test
    void runsAlongItsAxis() {
        Shapes shapes = read("{\"\": [[4, 0, 6, 12, 16, 10]]}");
        BlockState log = Blocks.OAK_LOG.defaultBlockState();
        is(shapes.outline(log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y)), 4, 0, 6, 12, 16, 10);
        is(shapes.outline(log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z)), 4, 6, 0, 12, 10, 16);
        is(shapes.outline(log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)), 0, 6, 4, 16, 10, 12);
    }

    @Test
    void aBigThingsBoxesAreItsBody() {
        assertEquals(List.of(new AABB(0, 0, 0, 32, 20, 48)), read("{\"\": [[0, 0, 0, 32, 20, 48]]}").body(FURNACE, 2, 2, 3));
        assertEquals(List.of(new AABB(0, 0, 0, 32, 32, 48)), read("{}").body(FURNACE, 2, 2, 3));
    }

    @Test
    void aBigThingsLookMayHaveABodyOfItsOwn() {
        Shapes shapes = read("{\"\": [[3, 0, 3, 13, 21, 13]], \"lit=true\": [[4, 0, 5, 12, 9, 13]]}");
        assertEquals(List.of(new AABB(3, 0, 3, 13, 21, 13)), shapes.body(FURNACE, 1, 2, 1));
        assertEquals(List.of(new AABB(4, 0, 5, 12, 9, 13)), shapes.body(FURNACE.setValue(FurnaceBlock.LIT, true), 1, 2, 1));
    }

    @Test
    void isAFullCubeWithoutAFile() {
        Shapes shapes = Shapes.of("no_such_block");
        is(shapes.outline(FURNACE), 0, 0, 0, 16, 16, 16);
        is(shapes.collision(FURNACE), 0, 0, 0, 16, 16, 16);
        assertTrue(Shapes.missing().contains("no_such_block"));
    }
}
