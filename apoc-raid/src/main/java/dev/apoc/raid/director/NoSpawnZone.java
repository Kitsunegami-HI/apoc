package dev.apoc.raid.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * A place where the director spawns nothing: a column of {@code radius} blocks around {@code from} through every height,
 * or (radius 0) the box between {@code from} and {@code to}. Set in the server config or with
 * {@code /apoc_raid nospawn}.
 */
public record NoSpawnZone(String name, ResourceKey<Level> dimension, BlockPos from, BlockPos to, int radius) {
    public static final Codec<NoSpawnZone> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(NoSpawnZone::name),
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(NoSpawnZone::dimension),
            BlockPos.CODEC.fieldOf("from").forGetter(NoSpawnZone::from),
            BlockPos.CODEC.fieldOf("to").forGetter(NoSpawnZone::to),
            Codec.INT.fieldOf("radius").forGetter(NoSpawnZone::radius)
    ).apply(i, NoSpawnZone::new));

    /** Every height within {@code radius} blocks (horizontally) of {@code centre}. */
    public static NoSpawnZone column(String name, ResourceKey<Level> dimension, BlockPos centre, int radius) {
        return new NoSpawnZone(name, dimension, centre, centre, Math.max(radius, 1));
    }

    /** The box between two corners, both included. */
    public static NoSpawnZone box(String name, ResourceKey<Level> dimension, BlockPos a, BlockPos b) {
        return new NoSpawnZone(name, dimension, BlockPos.min(a, b), BlockPos.max(a, b), 0);
    }

    public boolean covers(ResourceKey<Level> where, BlockPos pos) {
        if (!dimension.equals(where)) return false;
        if (radius > 0) {
            long dx = pos.getX() - from.getX();
            long dz = pos.getZ() - from.getZ();
            return dx * dx + dz * dz <= (long) radius * radius;
        }
        return pos.getX() >= from.getX() && pos.getX() <= to.getX() && pos.getY() >= from.getY() && pos.getY() <= to.getY()
                && pos.getZ() >= from.getZ() && pos.getZ() <= to.getZ();
    }

    /** As the command and the config describe it. */
    public String describe() {
        return radius > 0
                ? dimension.location() + " radius " + from.getX() + " " + from.getY() + " " + from.getZ() + " " + radius
                : dimension.location() + " box " + from.getX() + " " + from.getY() + " " + from.getZ() + " " + to.getX() + " "
                + to.getY() + " " + to.getZ();
    }

    /**
     * One line of the config's {@code noSpawnZones}: {@code <dimension> radius <x> <y> <z> <r>} (y is ignored: every
     * height) or {@code <dimension> box <x1> <y1> <z1> <x2> <y2> <z2>}.
     */
    public static Optional<NoSpawnZone> parse(String line) {
        String[] w = line.trim().split("\\s+");
        if (w.length < 2) return Optional.empty();
        ResourceLocation dim = ResourceLocation.tryParse(w[0]);
        if (dim == null) return Optional.empty();
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dim);
        try {
            if (w[1].equals("radius") && w.length == 6) {
                int r = Integer.parseInt(w[5]);
                if (r < 1) return Optional.empty();
                return Optional.of(column("config", key, new BlockPos(Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4])), r));
            }
            if (w[1].equals("box") && w.length == 8) {
                return Optional.of(box("config", key, new BlockPos(Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4])),
                        new BlockPos(Integer.parseInt(w[5]), Integer.parseInt(w[6]), Integer.parseInt(w[7]))));
            }
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
