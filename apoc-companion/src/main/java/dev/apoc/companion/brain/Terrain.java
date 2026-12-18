package dev.apoc.companion.brain;

import dev.apoc.companion.squad.Sightings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the ground about the squad is like, read from the blocks: open, a narrow way, or indoors (which formation); a
 * doorway (where no one stops); where one can stand; how far one sees one way; whether a spot is under a roof.
 */
public final class Terrain {
    /** Up to this much open space across the way he goes (blocks, both sides together) is a narrow way. */
    static final double NARROW = 5.5;
    /** How far up a roof is looked for (blocks over the feet). */
    static final int ROOF = 6;

    private Terrain() {}

    /** The ground about one standing at {@code feet} and going {@code travel}. */
    public static Formation.Ground ground(Level level, Vec3 feet, Vec3 travel) {
        int roofed = 0, tried = 0;
        for (int dx = -3; dx <= 3; dx += 3) {
            for (int dz = -3; dz <= 3; dz += 3) {
                BlockPos at = BlockPos.containing(feet.x + dx, feet.y, feet.z + dz);
                tried++;
                if (roofed(level, at)) roofed++;
            }
        }
        if (roofed * 10 >= tried * 6) return Formation.Ground.INDOOR;
        Vec3 right = Formation.right(travel);
        double across = 0;
        for (double along : new double[] {-3, 0, 3}) {
            Vec3 from = feet.add(travel.scale(along)).add(0, 0.6, 0);
            across += clear(level, from, right, 6) + clear(level, from, right.scale(-1), 6);
        }
        return across / 3 <= NARROW ? Formation.Ground.NARROW : Formation.Ground.OPEN;
    }

    /** Whether the wider field of fire about {@code feet} is to the right of {@code travel}. */
    public static boolean wideOnRight(Level level, Vec3 feet, Vec3 travel) {
        Vec3 eye = feet.add(0, 1.5, 0), right = Formation.right(travel);
        double r = 0, l = 0;
        for (double turn : new double[] {-0.4, 0, 0.4}) {
            r += clear(level, eye, right.add(travel.scale(turn)).normalize(), 16);
            l += clear(level, eye, right.scale(-1).add(travel.scale(turn)).normalize(), 16);
        }
        return r >= l;
    }

    /** How far from {@code from} one sees along {@code dir} (length 1) before a block, up to {@code most}. */
    public static double clear(Level level, Vec3 from, Vec3 dir, double most) {
        Vec3 to = from.add(dir.scale(most));
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? most : hit.getLocation().distanceTo(from);
    }

    /** Whether there is a roof over {@code feet}: something solid within {@link #ROOF} blocks above the head. */
    public static boolean roofed(BlockGetter level, BlockPos feet) {
        for (int up = 2; up <= ROOF; up++) if (solid(level, feet.above(up))) return true;
        return false;
    }

    /**
     * Whether {@code feet} is a doorway, where no one is to stop: a door, trapdoor or gate there, or a gap one block wide in
     * a wall, open in front and behind, that is not the inside of a corridor.
     */
    public static boolean doorway(BlockGetter level, BlockPos feet) {
        if (Sightings.door(level.getBlockState(feet)) || Sightings.door(level.getBlockState(feet.above()))) return true;
        // A wall is no doorway, though there is a wall either side of it.
        if (!passable(level, feet)) return false;
        for (Direction.Axis axis : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            if (!walled(level, feet, axis)) continue;
            Direction across = Direction.fromAxisAndDirection(axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X, Direction.AxisDirection.POSITIVE);
            BlockPos front = feet.relative(across), back = feet.relative(across.getOpposite());
            if (!passable(level, front) || !passable(level, back)) continue;
            if (!walled(level, front, axis) || !walled(level, back, axis)) return true;
        }
        return false;
    }

    /**
     * Whether {@code feet} is right in front of a doorway or right behind it, on its way through ({@link #doorway}): the
     * fatal funnel, where no one waits in a stack or stops going in.
     */
    public static boolean beforeDoorway(BlockGetter level, BlockPos feet) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = feet.relative(d);
            boolean door = Sightings.door(level.getBlockState(n)) || Sightings.door(level.getBlockState(n.above()));
            // A wall is no doorway, though there is a wall either side of it.
            if (!door && !passable(level, n) || !doorway(level, n)) continue;
            if (solid(level, n.relative(d.getClockWise())) && solid(level, n.relative(d.getCounterClockWise()))) return true;
            // A door between two blocks that are not walls (a gate in a fence): on its way through all the same.
            if (door) return true;
        }
        return false;
    }

    /** Whether there is a wall both sides of {@code feet} along {@code axis}, at the feet and the head. */
    private static boolean walled(BlockGetter level, BlockPos feet, Direction.Axis axis) {
        Direction a = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), b = a.getOpposite();
        return solid(level, feet.relative(a)) && solid(level, feet.relative(a).above()) && solid(level, feet.relative(b)) && solid(level, feet.relative(b).above());
    }

    /** Whether one can stand at {@code feet}: the way a mob's paths have it, walkable. */
    public static boolean standable(Mob mob, BlockPos feet) {
        return WalkNodeEvaluator.getPathTypeStatic(mob, feet) == PathType.WALKABLE;
    }

    static boolean solid(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.getCollisionShape(level, pos).isEmpty() && !Sightings.door(state);
    }

    /** Whether one can be at {@code feet}, feet and head: nothing solid, no liquid. */
    static boolean passable(BlockGetter level, BlockPos feet) {
        for (BlockPos p : new BlockPos[] {feet, feet.above()}) {
            BlockState state = level.getBlockState(p);
            if (!state.getCollisionShape(level, p).isEmpty() && !Sightings.door(state) || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }
}
