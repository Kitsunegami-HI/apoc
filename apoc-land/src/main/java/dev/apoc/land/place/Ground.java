package dev.apoc.land.place;

import java.util.function.IntBinaryOperator;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/** The land as the noise of its world has it, before a chunk of it is made: before caves are cut, and with nothing on it. Heights are of the highest block there. For the thread that asked for it, which keeps what it was told. */
public interface Ground {
    /** The highest block of the ground, be it under water. */
    int floor(int x, int z);

    /** The highest block, water too. */
    int surface(int x, int z);

    default boolean wet(int x, int z) {
        return surface(x, z) > floor(x, z);
    }

    /** What the biome is there, as from the sky. */
    Holder<Biome> biome(int x, int z);

    /** The height by the climate alone, for next to nothing: in nine of ten columns the floor is from 3 lower to 8 higher. */
    int about(int x, int z);

    /** The highest block of the sea. */
    int sea();

    /** That of a world. */
    static Ground of(Source source) {
        Heights heights = source.known();
        return new Ground() {
            @Override
            public int floor(int x, int z) {
                return (heights != null ? heights.floor(x, z) : source.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, source.heights(), source.noise())) - 1;
            }

            @Override
            public int surface(int x, int z) {
                return (heights != null ? heights.surface(x, z) : source.generator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, source.heights(), source.noise())) - 1;
            }

            @Override
            public Holder<Biome> biome(int x, int z) {
                return source.biome(x, z);
            }

            @Override
            public int about(int x, int z) {
                return heights != null ? Heights.about(source.noise().router(), x, z) - 1 : floor(x, z);
            }

            @Override
            public int sea() {
                return source.generator().getSeaLevel() - 1;
            }
        };
    }

    /** One made up for a test: so high there, under water up to {@code sea}, and of no biome. */
    static Ground made(IntBinaryOperator height, int sea) {
        return new Ground() {
            @Override
            public int floor(int x, int z) {
                return height.applyAsInt(x, z);
            }

            @Override
            public int surface(int x, int z) {
                return Math.max(floor(x, z), sea);
            }

            @Override
            public Holder<Biome> biome(int x, int z) {
                return null;
            }

            @Override
            public int about(int x, int z) {
                return floor(x, z);
            }

            @Override
            public int sea() {
                return sea;
            }
        };
    }
}
