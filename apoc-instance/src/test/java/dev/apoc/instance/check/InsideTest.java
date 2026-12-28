package dev.apoc.instance.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.FluidState;
import org.junit.jupiter.api.Test;

/** Where one gets to in small rooms drawn here: {@link Walk} on foot, {@link Dig} through whatever breaks. Ladders are in the GameTests: they go by a tag. */
class InsideTest {
    private static final int FOOT = 64;

    /** A room 9 by 8 by 9 shut in by bedrock but for its top, its floor at 0. */
    private static final class Room implements BlockGetter {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();

        Room() {
            for (int x = 0; x < 9; x++) for (int y = 0; y < 8; y++) for (int z = 0; z < 9; z++) {
                if (y == 0 || x == 0 || x == 8 || z == 0 || z == 8) set(x, y, z, Blocks.BEDROCK.defaultBlockState());
            }
        }

        Room set(int x, int y, int z, BlockState state) {
            blocks.put(new BlockPos(x, y + FOOT, z), state);
            return this;
        }

        /** Right across the room at that z, so many blocks high. */
        Room wall(int z, int high, BlockState state) {
            for (int x = 1; x < 8; x++) for (int y = 1; y <= high; y++) set(x, y, z, state);
            return this;
        }

        Inside inside() {
            return new Inside(this, FOOT, 9, 8, 9);
        }

        Walk walk() {
            return new Walk(inside(), new BlockPos(4, 1, 1));
        }

        Dig dig(boolean sky) {
            return new Dig(inside(), new BlockPos(4, 1, 1), sky);
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }
    }

    private static final BlockPos FAR = new BlockPos(4, 1, 7);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    @Test
    void acrossAnEmptyRoom() {
        Walk walk = new Room().walk();
        assertTrue(walk.reaches(FAR));
        assertEquals(Optional.empty(), walk.out());
        assertTrue(walk.footing(new BlockPos(4, 4, 4)).isEmpty(), "one stands in the air");
    }

    @Test
    void overOneBlockButNotOverTwoOrAFence() {
        assertTrue(new Room().wall(4, 1, STONE).walk().reaches(FAR));
        assertFalse(new Room().wall(4, 2, STONE).walk().reaches(FAR));
        assertFalse(new Room().wall(4, 1, Blocks.OAK_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceBlock.EAST, true)
                .setValue(net.minecraft.world.level.block.FenceBlock.WEST, true)).walk().reaches(FAR));
        // Up by a slab, one gets over a block and a half.
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        Room steps = new Room().wall(4, 1, STONE).wall(5, 1, STONE);
        for (int x = 1; x < 8; x++) steps.set(x, 2, 5, slab);
        assertTrue(steps.walk().reaches(FAR));
        assertTrue(slab.hasProperty(SlabBlock.TYPE));
    }

    @Test
    void throughADoorThatIsShut() {
        BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        Room room = new Room().wall(4, 7, STONE).set(4, 1, 4, door).set(4, 2, 4, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        assertTrue(room.walk().reaches(FAR));
        assertFalse(new Room().wall(4, 7, STONE).walk().reaches(FAR));
        // Too low to go through upright.
        assertFalse(new Room().wall(4, 7, STONE).set(4, 1, 4, Blocks.AIR.defaultBlockState()).walk().reaches(FAR));
    }

    @Test
    void downThreeButNotBackUp() {
        Room room = new Room();
        for (int x = 1; x < 8; x++) for (int z = 1; z < 4; z++) for (int y = 1; y < 4; y++) room.set(x, y, z, STONE);
        assertTrue(new Walk(room.inside(), new BlockPos(4, 4, 1)).reaches(FAR), "three down");
        assertFalse(new Walk(room.inside(), FAR).reaches(new BlockPos(4, 4, 1)), "three up");
        for (int x = 1; x < 8; x++) for (int z = 1; z < 4; z++) room.set(x, 4, z, STONE);
        Walk high = new Walk(room.inside(), new BlockPos(4, 5, 1));
        assertFalse(high.reaches(FAR), "four down hurts");
        assertEquals(Optional.empty(), high.out(), "there is a floor below");
    }

    @Test
    void outThroughAGapAndDownAHole() {
        Room gap = new Room().set(8, 1, 4, Blocks.AIR.defaultBlockState()).set(8, 2, 4, Blocks.AIR.defaultBlockState());
        assertEquals(Optional.of(new BlockPos(8, 1, 4)), gap.walk().out());
        assertEquals(Optional.of(new BlockPos(4, 1, 5)), new Room().set(4, 0, 5, Blocks.AIR.defaultBlockState()).walk().out());
        // From high above as well: further than one would jump, but there is nothing to land on.
        Room high = new Room().set(4, 0, 5, Blocks.AIR.defaultBlockState());
        for (int x = 1; x < 8; x++) for (int z = 1; z < 8; z++) if (x != 4 || z != 5) high.set(x, 5, z, STONE);
        assertEquals(Optional.of(new BlockPos(4, 6, 5)), new Walk(high.inside(), new BlockPos(4, 6, 1)).out());
    }

    @Test
    void nothingBreaksBedrock() {
        assertEquals(Set.of(), new Room().dig(true).holes.keySet());
        assertEquals(Set.of(Direction.UP), new Room().dig(false).holes.keySet());
        Room weak = new Room().set(8, 3, 4, STONE).set(2, 0, 2, Blocks.OBSIDIAN.defaultBlockState());
        assertEquals(Map.of(Direction.EAST, new BlockPos(8, 3, 4), Direction.DOWN, new BlockPos(2, 0, 2)), weak.dig(true).holes);
        // Not a whole block: one gets past it.
        assertEquals(Set.of(Direction.WEST), new Room().set(0, 1, 4, Blocks.END_PORTAL_FRAME.defaultBlockState()).dig(true).holes.keySet());
    }
}
