package dev.apoc.raid.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * A place: a column of {@code radius} blocks around {@code from} through every height, or (radius 0) the box between
 * {@code from} and {@code to}. In a no-spawn zone the director spawns nothing; in a spawn zone it may, whatever no-spawn
 * zone that lies in ({@link SpawnZones}). Set in the server config or with {@code /apoc_raid nospawn} and
 * {@code spawnzone}.
 */
public record SpawnZone(String name, ResourceKey<Level> dimension, BlockPos from, BlockPos to, int radius) {
    public static final Codec<SpawnZone> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(SpawnZone::name),
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(SpawnZone::dimension),
            BlockPos.CODEC.fieldOf("from").forGetter(SpawnZone::from),
            BlockPos.CODEC.fieldOf("to").forGetter(SpawnZone::to),
            Codec.INT.fieldOf("radius").forGetter(SpawnZone::radius)
    ).apply(i, SpawnZone::new));

    /** Every height within {@code radius} blocks (horizontally) of {@code centre}. */
    public static SpawnZone column(String name, ResourceKey<Level> dimension, BlockPos centre, int radius) {
        return new SpawnZone(name, dimension, centre, centre, Math.max(radius, 1));
    }

    /** The box between two corners, both included. */
    public static SpawnZone box(String name, ResourceKey<Level> dimension, BlockPos a, BlockPos b) {
        return new SpawnZone(name, dimension, BlockPos.min(a, b), BlockPos.max(a, b), 0);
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

    /** Whether some of it lies within {@code reach} blocks of {@code pos} along x and along z. */
    boolean near(ResourceKey<Level> where, BlockPos pos, int reach) {
        if (!dimension.equals(where)) return false;
        return pos.getX() + (long) reach >= (long) from.getX() - radius && pos.getX() - (long) reach <= (long) to.getX() + radius
                && pos.getZ() + (long) reach >= (long) from.getZ() - radius && pos.getZ() - (long) reach <= (long) to.getZ() + radius;
    }

    /**
     * Somewhere in it (or, for a column, in the square round it), any column within {@code reach} blocks of {@code pos} along
     * x and z alike, as near its height as the zone goes. It must be {@link #near}.
     */
    BlockPos somewhere(BlockPos pos, int reach, RandomSource random) {
        int x = between(pos.getX(), reach, from.getX(), to.getX(), random);
        int z = between(pos.getZ(), reach, from.getZ(), to.getZ(), random);
        return new BlockPos(x, radius > 0 ? pos.getY() : Mth.clamp(pos.getY(), from.getY(), to.getY()), z);
    }

    private int between(int middle, int reach, int low, int high, RandomSource random) {
        long least = Math.max((long) middle - reach, (long) low - radius);
        long most = Math.min((long) middle + reach, (long) high + radius);
        return Mth.randomBetweenInclusive(random, (int) least, (int) most);
    }

    /** As the command and the config describe it. */
    public String describe() {
        return radius > 0
                ? dimension.location() + " radius " + from.getX() + " " + from.getY() + " " + from.getZ() + " " + radius
                : dimension.location() + " box " + from.getX() + " " + from.getY() + " " + from.getZ() + " " + to.getX() + " "
                + to.getY() + " " + to.getZ();
    }

    /**
     * One line of the config's {@code noSpawnZones} or {@code spawnZones}: {@code <dimension> radius <x> <y> <z> <r>} (y is ignored: every
     * height) or {@code <dimension> box <x1> <y1> <z1> <x2> <y2> <z2>}.
     */
    public static Optional<SpawnZone> parse(String line) {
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
