package dev.apoc.land.place;

import java.util.function.IntBinaryOperator;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The land as the noise of its world has it, before a chunk of it is made: before caves and ravines are cut, and with nothing on
 * it. Heights are of the highest block there.
 *
 * <p>Nor do the heights know the puddles of swamps and mangrove swamps, which is all of {@code cracked_flats}: where the land is as
 * high as the sea the game's rules for the surface make its topmost block water, in half of the columns; in mangroves that of land
 * up to two blocks lower too. So the floor of such a column is a block lower than {@link #floor}; {@link #wet} takes all of them for water.
 *
 * <p>For one thread. It is closed once nothing is asked any more: another may use then what it knows.
 */
public interface Ground extends AutoCloseable {
    /** The highest block of the ground, be it under water. */
    int floor(int x, int z);

    /** The highest block, water too. */
    int surface(int x, int z);

    /** Whether water stands there, or may: between the puddles of a swamp there is no dry way. */
    default boolean wet(int x, int z) {
        int floor = floor(x, z);
        return surface(x, z) > floor || floor <= sea() && puddles(x, z);
    }

    private boolean puddles(int x, int z) {
        // The game's rules take the biome of a column from one of the four corners round it.
        for (int dx = -2; dx <= 2; dx += 4) for (int dz = -2; dz <= 2; dz += 4) {
            Holder<Biome> its = biome(x + dx, z + dz);
            if (its != null && (its.is(Biomes.SWAMP) || its.is(Biomes.MANGROVE_SWAMP))) return true;
        }
        return false;
    }

    /** What the biome is there, as from the sky. */
    Holder<Biome> biome(int x, int z);

    /** The height by the climate alone, for next to nothing: in nine of ten columns the floor is from 3 lower to 8 higher. */
    int about(int x, int z);

    /** The highest block of the sea. */
    int sea();

    @Override
    default void close() {}

    /** That of a world. */
    static Ground of(Source source) {
        return new Ground() {
            private Heights heights;

            /** Lent with the first question: before that others ask a good deal. */
            private Heights heights() {
                return heights != null ? heights : (heights = source.lend());
            }

            @Override
            public int floor(int x, int z) {
                return (heights() != null ? heights.floor(x, z) : source.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, source.heights(), source.noise())) - 1;
            }

            @Override
            public int surface(int x, int z) {
                return (heights() != null ? heights.surface(x, z) : source.generator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, source.heights(), source.noise())) - 1;
            }

            @Override
            public Holder<Biome> biome(int x, int z) {
                return source.biome(x, z);
            }

            @Override
            public int about(int x, int z) {
                return heights() != null ? Heights.about(source.noise().router(), x, z) - 1 : floor(x, z);
            }

            @Override
            public int sea() {
                return source.generator().getSeaLevel() - 1;
            }

            @Override
            public void close() {
                source.back(heights);
                heights = null;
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
