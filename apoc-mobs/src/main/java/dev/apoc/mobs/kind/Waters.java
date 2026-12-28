package dev.apoc.mobs.kind;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * In what water one comes ({@link Instead.Entry}, {@link dev.apoc.mobs.horde.HordeMix.Entry}).
 *
 * @param open     only in the open: at sea or where a river runs into it, nothing over it but the sky, water to all sides
 * @param shallow  the least it may be deep there, from its bed to its top, in blocks
 * @param deep     the most
 */
public record Waters(boolean open, int shallow, int deep) {
    public static final Waters ANY = new Waters(false, 0, Integer.MAX_VALUE);
    public static final Codec<Waters> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("open", false).forGetter(Waters::open),
            Codec.intRange(0, 4096).optionalFieldOf("shallow", 0).forGetter(Waters::shallow),
            Codec.INT.optionalFieldOf("deep", Integer.MAX_VALUE).forGetter(Waters::deep)
    ).apply(i, Waters::new));

    /** How far to all sides there is water, and from how far up a river the sea is near, in blocks. */
    private static final int ROOM = 6, MOUTH = 48;

    /** Whether the water at {@code at} is so. */
    public boolean are(ServerLevel level, BlockPos at) {
        if (equals(ANY)) return true;
        if (!wet(level, at)) return false;
        BlockPos.MutableBlockPos top = at.mutable(), bed = at.mutable();
        while (wet(level, top.above())) top.move(Direction.UP);
        while (wet(level, bed.below())) bed.move(Direction.DOWN);
        int depth = top.getY() - bed.getY() + 1;
        return depth >= shallow && depth <= deep && (!open || inTheOpen(level, top.immutable()));
    }

    private static boolean inTheOpen(ServerLevel level, BlockPos top) {
        // The highest thing there is that would stop anybody is the water itself.
        if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, top.getX(), top.getZ()) != top.getY() + 1) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos off = top.relative(d, ROOM);
            if (!level.isLoaded(off) || !wet(level, off)) return false;
        }
        if (level.getBiome(top).is(BiomeTags.IS_OCEAN)) return true;
        if (!level.getBiome(top).is(BiomeTags.IS_RIVER)) return false;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos off = top.offset(x * MOUTH, 0, z * MOUTH);
                if (level.isLoaded(off) && level.getBiome(off).is(BiomeTags.IS_OCEAN)) return true;
            }
        }
        return false;
    }

    private static boolean wet(Level level, BlockPos at) {
        return level.getFluidState(at).is(FluidTags.WATER);
    }
}
