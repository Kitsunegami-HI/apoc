package dev.apoc.raid.nest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** Where a nest's veins go, in houses of stone drawn by hand. */
class GrowthTest {
    private static final int WHOLE = 63, AIR = Growth.OPEN | Growth.AIR;
    private static final Growth.Shape SHAPE = new Growth.Shape(4000, 6, 8, 1);

    /** Stone all through, but what is dug out of it. */
    private static final class House implements Growth.Space {
        final Map<BlockPos, Integer> cells = new HashMap<>();

        House room(int x1, int y1, int z1, int x2, int y2, int z2) {
            for (BlockPos p : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) cells.put(p.immutable(), AIR);
            return this;
        }

        House put(int x, int y, int z, int cell) {
            cells.put(new BlockPos(x, y, z), cell);
            return this;
        }

        @Override
        public int cell(BlockPos pos) {
            return cells.getOrDefault(pos, WHOLE);
        }

        @Override
        public long door(BlockPos pos) {
            return ((cell(pos.below()) & Growth.DOOR) != 0 ? pos.below() : pos).asLong();
        }
    }

    private static Growth.Plan grow(House house, BlockPos root, int reach, long seed, Growth.Shape shape) {
        Growth growth = new Growth(house, root, reach, seed);
        while (!growth.search(100)) {}
        return growth.lay(shape);
    }

    /** Two rooms, a door two high between them at x 11. */
    private static House rooms() {
        return new House().room(0, 0, 0, 10, 3, 10).room(12, 0, 0, 22, 3, 10).put(11, 0, 5, Growth.DOOR).put(11, 1, 5, Growth.DOOR);
    }

    private static final BlockPos ROOT = new BlockPos(3, 0, 5);

    @Test
    void veinsLieInAirOnWhatHoldsThem() {
        House house = rooms();
        List<Growth.Vein> veins = grow(house, ROOT, 32, 1, SHAPE).veins();
        assertTrue(veins.size() > 60, "only " + veins.size());
        for (Growth.Vein v : veins) {
            BlockPos pos = BlockPos.of(v.pos());
            assertEquals(AIR, house.cell(pos), "a vein in no air at " + pos);
            assertNotEquals(0, v.faces(), "a vein on nothing at " + pos);
            for (Direction d : Direction.values()) {
                if ((v.faces() >> d.ordinal() & 1) != 0) assertEquals(WHOLE, house.cell(pos.relative(d)), "on nothing at " + pos + " " + d);
            }
        }
    }

    /** The door is held, and the veins go on behind it. */
    @Test
    void theyGoThroughDoors() {
        Growth.Plan plan = grow(rooms(), ROOT, 32, 1, SHAPE);
        assertEquals(List.of(new BlockPos(11, 0, 5).asLong()), plan.doors().stream().map(Growth.Door::pos).toList());
        assertTrue(plan.veins().stream().anyMatch(v -> BlockPos.getX(v.pos()) > 11), "none behind the door");
        // None is to be held: none is.
        assertTrue(grow(rooms(), ROOT, 32, 1, new Growth.Shape(4000, 6, 8, 0)).doors().isEmpty());
    }

    /** With no door between them the other room is not reached: a wall is a wall, and so is a floor of slabs. */
    @Test
    void notThroughWalls() {
        House shut = new House().room(0, 0, 0, 10, 3, 10).room(12, 0, 0, 22, 3, 10);
        assertTrue(grow(shut, ROOT, 32, 1, SHAPE).veins().stream().allMatch(v -> BlockPos.getX(v.pos()) < 11));
        House slabs = new House().room(0, 0, 0, 10, 3, 10).room(0, -5, 0, 10, -2, 10);
        for (int x = 0; x <= 10; x++) for (int z = 0; z <= 10; z++) slabs.put(x, -1, z, Growth.OPEN | 1 << Direction.DOWN.ordinal());
        assertTrue(grow(slabs, ROOT, 32, 1, SHAPE).veins().stream().allMatch(v -> BlockPos.getY(v.pos()) >= 0));
    }

    /** Round a corner that sticks out the way goes over one cell of open air, but not out over open air from there. */
    @Test
    void roundCornersNotOverOpenAir() {
        // A tall hall with a block in the middle of it standing clear of the walls.
        House hall = new House().room(0, 0, 0, 30, 14, 30);
        for (BlockPos p : BlockPos.betweenClosed(13, 0, 13, 17, 5, 17)) hall.cells.remove(p);
        Growth growth = new Growth(hall, new BlockPos(5, 0, 5), 32, 3);
        while (!growth.search(500)) {}
        List<Growth.Vein> veins = growth.lay(new Growth.Shape(100_000, 200, 0, 0)).veins();
        assertTrue(veins.stream().anyMatch(v -> BlockPos.getY(v.pos()) == 6 && BlockPos.getX(v.pos()) == 15 && BlockPos.getZ(v.pos()) == 15), "not on top of the block");
        for (Growth.Vein v : veins) assertNotEquals(new BlockPos(8, 7, 8).asLong(), v.pos());
    }

    /** Every vein hangs together with the core: from one to the next over neighbouring cells, doors, or one cell of air. */
    @Test
    void theyHangTogether() {
        House house = rooms();
        for (long seed = 0; seed < 20; seed++) {
            Growth.Plan plan = grow(house, ROOT, 32, seed, new Growth.Shape(250, 5, 10, 1));
            assertTrue(plan.veins().size() <= 250);
            Set<BlockPos> left = new HashSet<>(plan.veins().stream().map(v -> BlockPos.of(v.pos())).toList());
            Deque<BlockPos> at = new ArrayDeque<>(List.of(ROOT));
            Set<BlockPos> been = new HashSet<>(at);
            while (!at.isEmpty()) {
                BlockPos p = at.poll();
                left.remove(p);
                for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                    boolean on = left.contains(n) || (house.cell(n) & Growth.DOOR) != 0;
                    if (on && been.add(n.immutable())) at.add(n.immutable());
                }
            }
            assertTrue(left.isEmpty(), "seed " + seed + ": apart from the rest: " + left);
        }
    }

    /** The same nest grows the same each time; another otherwise. No further than its reach, and half as far up. */
    @Test
    void byItsSeedWithinItsReach() {
        House hall = new House().room(-60, 0, -60, 60, 40, 60);
        BlockPos root = new BlockPos(0, 0, 58);
        Growth.Plan plan = grow(hall, root, 20, 4, SHAPE);
        assertEquals(plan, grow(hall, root, 20, 4, SHAPE));
        assertNotEquals(plan, grow(hall, root, 20, 5, SHAPE));
        for (Growth.Vein v : plan.veins()) {
            BlockPos p = BlockPos.of(v.pos());
            assertFalse(Math.abs(p.getX()) > 20 || p.getZ() < 38 || p.getY() > 10, "out of reach: " + p);
        }
        // Thick about the core, thin far off.
        long near = plan.veins().stream().filter(v -> BlockPos.of(v.pos()).closerThan(root, 5)).count();
        assertTrue(near > 30, "only " + near + " about the core");
        assertTrue(plan.veins().size() - near > 40, "only " + (plan.veins().size() - near) + " beyond");
    }

    /** Not on what is worked or holds things. */
    @Test
    void notOnWhatIsBare() {
        House house = new House().room(0, 0, 0, 6, 2, 6).put(5, 0, 3, WHOLE | Growth.BARE);
        for (long seed = 0; seed < 10; seed++) {
            for (Growth.Vein v : grow(house, new BlockPos(1, 0, 3), 16, seed, new Growth.Shape(4000, 40, 8, 0)).veins()) {
                BlockPos p = BlockPos.of(v.pos());
                for (Direction d : Direction.values()) {
                    if ((v.faces() >> d.ordinal() & 1) != 0) assertNotEquals(new BlockPos(5, 0, 3), p.relative(d));
                }
            }
        }
    }
}
