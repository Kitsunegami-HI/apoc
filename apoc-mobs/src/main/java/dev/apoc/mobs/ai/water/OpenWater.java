package dev.apoc.mobs.ai.water;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Open water, as what comes out of it knows it: water with nothing solid on it, so neither under ice nor under a pier. All
 * of it is read from the level's heightmaps, which costs next to nothing.
 */
public final class OpenWater {
    /** How far off somebody it looks what there is round about them, in blocks, and in how many ways. */
    private static final double ROUND = 6;
    private static final int WAYS = 8;
    /** So much water between them hides one under it from whoever is out of it, in blocks. */
    private static final double HIDES = 4;
    /** How far one who is under water sees there, in blocks: half as far as the game shows them anything at all. */
    private static final double SEES = 48;
    /** The widest it looks across something for the brink of it, in blocks. */
    private static final int WIDEST = 40;

    private OpenWater() {}

    /** How deep the open water is at {@code at}, whatever its height, from its bed to its top, in blocks; 0 where there is none. */
    public static int deep(Level level, BlockPos at) {
        // The game counts water there, not only what is solid.
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        if (!level.getFluidState(at.atY(top - 1)).is(FluidTags.WATER)) return 0;
        return top - level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ());
    }

    /** How much of what lies round about {@code at}, and under it, is open water: 0 on land and on ice, 1 out at sea, and something between on a quay. */
    public static float about(Level level, Vec3 at) {
        int wet = deep(level, BlockPos.containing(at)) > 0 ? 1 : 0;
        for (int i = 0; i < WAYS; i++) {
            double way = i * Math.PI * 2 / WAYS;
            if (deep(level, BlockPos.containing(at.add(Math.cos(way) * ROUND, 0, Math.sin(way) * ROUND))) > 0) wet++;
        }
        return wet / (WAYS + 1F);
    }

    /** Where the open water nearest to {@code from} begins, straight towards {@code to}: the middle of its top block; null if there is none that way. */
    static @Nullable BlockPos brink(Level level, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from).multiply(1, 0, 1);
        double far = Math.min(way.length(), WIDEST);
        way = way.normalize();
        for (int off = 0; off <= far; off++) {
            BlockPos at = BlockPos.containing(from.add(way.scale(off)));
            if (deep(level, at) > 0) return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).below();
        }
        return null;
    }

    /**
     * Whether the water hides what is at {@code there}, under it, from {@code p}, whichever way they look: out of the water
     * nobody sees through several blocks of it, and under it one does not see for ever.
     *
     * @param top how high the water's top is there
     */
    public static boolean hides(ServerPlayer p, Vec3 there, double top) {
        Vec3 eye = p.getEyePosition();
        return p.level().getFluidState(BlockPos.containing(eye)).is(FluidTags.WATER) ? eye.distanceTo(there) > SEES : through(eye, there, top) >= HIDES;
    }

    /** How much of the straight way from {@code from}, over the water, to {@code to} is under its top, in blocks. */
    static double through(Vec3 from, Vec3 to, double top) {
        if (to.y >= top) return 0;
        return from.distanceTo(to) * (from.y <= top ? 1 : (top - to.y) / (from.y - to.y));
    }
}
