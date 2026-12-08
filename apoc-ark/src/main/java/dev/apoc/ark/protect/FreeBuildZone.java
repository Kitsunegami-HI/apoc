package dev.apoc.ark.protect;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * A free-build zone on the ark: the round city in the middle, which the community builds as it likes. Inside, block
 * protection does nothing, as in any other world; the hull around it stays protected. A vertical cylinder, from the
 * bottom of the world to the top.
 *
 * <p>A block column is inside when its horizontal distance from the centre column is at most {@code radius}, counted
 * in whole blocks: {@code (x - centerX)² + (z - centerZ)² <= radius²}.
 *
 * <p>Written in the config as {@code "<dimension> <centerX> <centerZ> <radius>"}, such as
 * {@code "apoc_ark:ark 0 0 160"}.
 */
public record FreeBuildZone(ResourceKey<Level> dimension, int centerX, int centerZ, int radius) {
    public boolean contains(ResourceKey<Level> dimension, BlockPos pos) {
        if (!this.dimension.equals(dimension)) return false;
        long dx = pos.getX() - (long) centerX;
        long dz = pos.getZ() - (long) centerZ;
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    /** Reads the config form; empty if it is not one. */
    public static Optional<FreeBuildZone> parse(String text) {
        String[] parts = text.trim().split("\\s+");
        if (parts.length != 4) return Optional.empty();
        ResourceLocation dimension = ResourceLocation.tryParse(parts[0]);
        if (dimension == null) return Optional.empty();
        try {
            int x = Integer.parseInt(parts[1]);
            int z = Integer.parseInt(parts[2]);
            int radius = Integer.parseInt(parts[3]);
            if (radius < 0) return Optional.empty();
            return Optional.of(new FreeBuildZone(ResourceKey.create(Registries.DIMENSION, dimension), x, z, radius));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return dimension.location() + " " + centerX + " " + centerZ + " " + radius;
    }
}
