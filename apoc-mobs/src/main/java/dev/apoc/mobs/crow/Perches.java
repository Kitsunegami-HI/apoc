package dev.apoc.mobs.crow;

import dev.apoc.mobs.ApocMobs;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Finds places for crows to sit: what they like ({@link #LIKED}, {@link Footholds}) wherever it is under the open sky or the
 * edge of a roof, and any other top that the land falls away from. Looks at a few dozen columns at a time and never loads a
 * chunk.
 */
public final class Perches {
    /** What crows like best to sit on: signs, poles, gates, lanterns, wrecks. Anything else will do if it is an edge. */
    public static final TagKey<Block> LIKED = TagKey.create(Registries.BLOCK, ApocMobs.id("crow_perch"));
    /** How far down from the top of a column it looks for a sign under the eaves. */
    private static final int DEEP = 14;
    /** So much light of the sky a thing under a roof must have: it hangs outside, not in the room. */
    private static final int OUTSIDE = 12;
    /** An edge: the land beside it is so many blocks lower. */
    private static final int DROP = 2;
    /** Half as wide as it is, and as high, as it sits. */
    private static final double HALF = 0.13, TALL = 0.45;

    private Perches() {}

    /** The perches in {@code columns} columns drawn at random, from {@code least} to {@code most} blocks off {@code middle}. */
    public static List<Perch> around(ServerLevel level, Vec3 middle, double least, double most, int columns, RandomSource random) {
        List<Perch> found = new ArrayList<>();
        for (int i = 0; i < columns; i++) {
            double far = Math.sqrt(Mth.lerp(random.nextDouble(), least * least, most * most)), angle = random.nextDouble() * Mth.TWO_PI;
            column(level, Mth.floor(middle.x + far * Math.cos(angle)), Mth.floor(middle.z + far * Math.sin(angle)), found::add);
        }
        return found;
    }

    /** Those of one column. */
    public static void column(ServerLevel level, int x, int z, Consumer<Perch> out) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        if (chunk == null) return;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = top; y > top - DEEP && y >= level.getMinBuildHeight(); y--) {
            BlockState state = chunk.getBlockState(pos.set(x, y, z));
            if (state.isAir()) continue;
            boolean liked = state.is(LIKED);
            if (!liked && !Footholds.has(state)) {
                if (y == top) edge(level, pos, state, out);
                continue;
            }
            if (y < top && level.getBrightness(LightLayer.SKY, pos.above()) < OUTSIDE) continue;
            on(level, pos, state, p -> {
                if (free(level, p.foot())) out.accept(p);
            });
        }
    }

    /** The top of the column at {@code pos}, if it is an edge: it sits right at it. */
    private static void edge(ServerLevel level, BlockPos pos, BlockState state, Consumer<Perch> out) {
        Perch middle = top(level, pos, state, false);
        if (middle == null || !free(level, middle.foot())) return;
        for (Direction side : Direction.Plane.HORIZONTAL.shuffledCopy(level.random)) {
            int beside = surface(level, pos.getX() + side.getStepX(), pos.getZ() + side.getStepZ());
            if (beside == Integer.MIN_VALUE || beside > pos.getY() + 1 - DROP) continue;
            Vec3 foot = middle.foot();
            AABB on = topBox(state.getShape(level, pos));
            if (on != null && middle.along() == null) {
                // The toes over it, not in the middle of the roof.
                double out2 = side.getAxis() == Direction.Axis.X ? on.getXsize() / 2 : on.getZsize() / 2;
                foot = foot.relative(side, Math.max(0, out2 - 0.17));
            }
            out.accept(new Perch(pos.immutable(), foot, middle.along(), false));
            return;
        }
    }

    /** The perches one block has: those of its file, else the top of its shape. */
    public static void on(ServerLevel level, BlockPos pos, BlockState state, Consumer<Perch> out) {
        if (Footholds.has(state)) {
            Footholds.of(pos, state, out);
            return;
        }
        Perch top = top(level, pos, state, state.is(LIKED));
        if (top != null) out.accept(top);
    }

    /** The middle of the highest top of what is at {@code pos}; null for what one walks through. */
    private static @Nullable Perch top(ServerLevel level, BlockPos pos, BlockState state, boolean liked) {
        if (!state.getFluidState().isEmpty() && !state.blocksMotion() || state.getCollisionShape(level, pos).isEmpty()) return null;
        // The outline, not what one bumps into: a fence stops one half a block over its top.
        AABB box = topBox(state.getShape(level, pos, CollisionContext.empty()));
        if (box == null) return null;
        double wide = box.getXsize(), deep = box.getZsize();
        Direction.Axis along = Math.min(wide, deep) > 0.45 || Math.max(wide, deep) < 1.3 * Math.min(wide, deep) ? null : wide > deep ? Direction.Axis.X : Direction.Axis.Z;
        return new Perch(pos.immutable(), new Vec3(pos.getX() + (box.minX + box.maxX) / 2, pos.getY() + box.maxY, pos.getZ() + (box.minZ + box.maxZ) / 2), along, liked);
    }

    /** The widest of the highest boxes of {@code shape}. */
    private static @Nullable AABB topBox(VoxelShape shape) {
        AABB best = null;
        for (AABB b : shape.toAabbs()) {
            if (best == null || b.maxY > best.maxY + 1e-6 || b.maxY > best.maxY - 1e-6 && b.getXsize() * b.getZsize() > best.getXsize() * best.getZsize()) best = b;
        }
        return best;
    }

    /** Whether there is room for one with its feet at {@code foot}. */
    static boolean free(ServerLevel level, Vec3 foot) {
        BlockPos at = BlockPos.containing(foot.add(0, 0.05, 0));
        return level.isLoaded(at) && level.getFluidState(at).isEmpty()
                && level.noBlockCollision(null, new AABB(foot.x - HALF, foot.y + 0.02, foot.z - HALF, foot.x + HALF, foot.y + TALL, foot.z + HALF));
    }

    /** Whether {@code perch} is still there: the same foothold on what stands there now. */
    static boolean stands(ServerLevel level, Perch perch) {
        BlockState state = level.getBlockState(perch.block());
        if (state.isAir()) return false;
        boolean[] same = {false};
        on(level, perch.block(), state, p -> {
            // Along an edge it sits off the middle of the top.
            if (Math.abs(p.foot().y - perch.foot().y) < 1e-3 && (!perch.liked() || p.foot().distanceToSqr(perch.foot()) < 1e-4)) same[0] = true;
        });
        return same[0] && free(level, perch.foot());
    }

    /** What one at {@code at} has under its feet, if it is a perch; null if it is in the air or on the ground. */
    static @Nullable Perch under(ServerLevel level, Vec3 at) {
        Perch[] found = {null};
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy >= -1; dy--) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            pos.set(Mth.floor(at.x) + dx, Mth.floor(at.y + 0.02) + dy, Mth.floor(at.z) + dz);
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || (dx != 0 || dz != 0) && !Footholds.has(state)) continue;
            on(level, pos, state, p -> {
                if (Math.abs(p.foot().y - at.y) < 0.02 && p.foot().distanceToSqr(at) < (p.along() == null ? 0.5 : 0.05) && found[0] == null) found[0] = new Perch(p.block(), at, p.along(), p.liked());
            });
        }
        return found[0];
    }

    /** The height of the first free block over what stops one at x, z, leaves and all; {@link Integer#MIN_VALUE} where nothing is loaded. */
    static int surface(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        return chunk == null ? Integer.MIN_VALUE : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    /** Where one stands on the ground at x, z, no more than {@code step} blocks over or under {@code near}; NaN if nowhere. */
    static double ground(ServerLevel level, double x, double z, double near, double step) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(bx), SectionPos.blockToSectionCoord(bz)) == null) return Double.NaN;
        for (int y = Mth.floor(near + step); y >= Mth.floor(near - step) - 1; y--) {
            BlockState state = level.getBlockState(pos.set(bx, y, bz));
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) {
                if (!state.getFluidState().isEmpty()) return Double.NaN;
                continue;
            }
            double inX = x - bx, inZ = z - bz, top = Double.NEGATIVE_INFINITY;
            for (AABB b : shape.toAabbs()) if (inX >= b.minX && inX <= b.maxX && inZ >= b.minZ && inZ <= b.maxZ) top = Math.max(top, b.maxY);
            if (top == Double.NEGATIVE_INFINITY) continue;
            double at = y + top;
            return Math.abs(at - near) <= step && free(level, new Vec3(x, at, z)) ? at : Double.NaN;
        }
        return Double.NaN;
    }
}
