package dev.apoc.facility.light;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The lamps that light what is far from them, and where each would have its points of light. */
public enum LampKind implements StringRepresentable {
    /** Lights the patch its beam falls on, up to {@link #RANGE} blocks in front of it. */
    SEARCHLIGHT {
        @Override
        Plan plan(Level level, BlockPos lamp, Direction facing) {
            Beam beam = Beam.of(level, lamp, facing);
            LongSet points = new LongLinkedOpenHashSet();
            if (!beam.known()) return new Plan(points, false);
            if (beam.hit() == null) return new Plan(points, true);
            Vec3 from = Beam.lens(lamp);
            boolean known = add(level, from, beam.hit(), points);
            for (int side = -1; side <= 1; side += 2) {
                Vec3 to = from.add(beam.way().yRot((float) Math.toRadians(side * SPREAD)).scale(RANGE));
                LightRay ray = LightRay.cast(level, lamp, from, to);
                known &= ray.known();
                if (ray.hit() != null && ray.hit().getLocation().closerThan(from, Beam.LEAST)) continue;
                if (ray.hit() != null) known &= add(level, from, ray.hit(), points);
            }
            return new Plan(points, known);
        }

        /** In front of what was hit: two blocks off it if there is room, or one, or else back along the ray. */
        private boolean add(Level level, Vec3 from, BlockHitResult hit, LongSet points) {
            BlockPos one = hit.getBlockPos().relative(hit.getDirection()), two = one.relative(hit.getDirection());
            Vec3 back = from.subtract(hit.getLocation()).normalize();
            BlockPos at = null;
            boolean known = loaded(level, one) && loaded(level, two);
            if (free(level, one)) {
                at = free(level, two) ? two : one;
            } else {
                for (int step = 1; step <= 3 && at == null; step++) {
                    BlockPos p = BlockPos.containing(hit.getLocation().add(back.scale(step)));
                    if (free(level, p)) at = p;
                }
            }
            if (at != null) points.add(at.asLong());
            return known;
        }
    },

    /** Lights a round of ground below it. */
    MAST {
        /**
         * Its points are on every other crossing of a grid this wide, so less than six apart, and none under itself.
         * Light falls off along the axes, in diamonds: like this, no ground between them is darker than it need be.
         * Wider, and shader packs, whose light falls off faster than vanilla's, show it as so many spots.
         */
        private static final int GRID = 4;
        private static final int RADIUS = 24, DEPTH = 48, OVER_GROUND = 3;

        @Override
        Plan plan(Level level, BlockPos lamp, Direction facing) {
            LongSet points = new LongLinkedOpenHashSet();
            boolean known = true;
            Vec3 from = Vec3.atCenterOf(lamp);
            for (int i = -RADIUS / GRID; i <= RADIUS / GRID; i++) {
                for (int j = -RADIUS / GRID; j <= RADIUS / GRID; j++) {
                    int dx = i * GRID, dz = j * GRID;
                    if ((i + j & 1) == 0 || dx * dx + dz * dz > RADIUS * RADIUS) continue;
                    int x = lamp.getX() + dx, z = lamp.getZ() + dz;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk == null) {
                        known = false;
                        continue;
                    }
                    // The lowest block with nothing above it but leaves: the ground, or a roof.
                    int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
                    if (ground >= lamp.getY() || ground < lamp.getY() - DEPTH) continue;
                    for (int y = Math.min(ground + OVER_GROUND - 1, lamp.getY() - 1); y >= ground; y--) {
                        BlockPos at = new BlockPos(x, y, z);
                        if (!free(level, at)) continue;
                        LightRay ray = LightRay.cast(level, lamp, from, Vec3.atCenterOf(at));
                        known &= ray.known();
                        if (ray.known() && ray.hit() == null) points.add(at.asLong());
                        break;
                    }
                }
            }
            return new Plan(points, known);
        }
    };

    /** How far a searchlight shines. */
    public static final int RANGE = 32;
    /** No lamp's point of light is further than this from it, along x or z. */
    static final int REACH = RANGE + 2;
    /** Degrees between the middle of a searchlight's beam and its sides. */
    private static final int SPREAD = 8;

    public static final Codec<LampKind> CODEC = StringRepresentable.fromEnum(LampKind::values);

    /**
     * Where a lamp at {@code lamp}, lit, has its points; {@code known} false where that takes chunks that are not loaded.
     */
    record Plan(LongSet points, boolean known) {
        static final Plan DARK = new Plan(LongSet.of(), true);
    }

    abstract Plan plan(Level level, BlockPos lamp, Direction facing);

    private static boolean loaded(Level level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /** Whether a point of light could be there, or is. */
    static boolean free(Level level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) return false;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        BlockState state = chunk.getBlockState(pos);
        return state.isAir() || state.is(FacilityLights.LIGHT_POINT.get());
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * A searchlight's beam: which way it goes, and what it falls on (null for nothing in range). It points a little down,
     * or as much more, or less, as it takes to fall on something far off: on a tower it lights the ground some way out,
     * and on the ground what is in front of it, not its own feet.
     */
    public record Beam(Vec3 way, @Nullable BlockHitResult hit, boolean known) {
        /** What is nearer than this it lights anyway. */
        static final double LEAST = 4;
        /** How far down it may point, the likeliest first, which is also how it points with nothing in range. */
        private static final double[] SLOPES = {0.1, 0.06, 0.03, 0, 0.15, 0.2, 0.3, 0.4, 0.55, 0.75, 1};
        /** One that gets this much further out is better. */
        private static final double FURTHER = 1;

        /** The middle of the lamp, as high as its lens: the model's. */
        public static Vec3 lens(BlockPos lamp) {
            return new Vec3(lamp.getX() + 0.5, lamp.getY() + 16.6 / 16, lamp.getZ() + 0.5);
        }

        public static Beam of(Level level, BlockPos lamp, Direction facing) {
            Vec3 from = lens(lamp), best = null;
            BlockHitResult at = null;
            double furthest = LEAST - FURTHER;
            boolean known = true;
            for (double slope : SLOPES) {
                Vec3 way = new Vec3(facing.getStepX(), -slope, facing.getStepZ()).normalize();
                if (best == null) best = way;
                LightRay ray = LightRay.cast(level, lamp, from, from.add(way.scale(RANGE)));
                known &= ray.known();
                if (ray.hit() == null) continue;
                double far = ray.hit().getLocation().subtract(from).horizontalDistance();
                if (far <= furthest + FURTHER) continue;
                furthest = far;
                best = way;
                at = ray.hit();
            }
            return new Beam(best, at, known);
        }
    }
}
