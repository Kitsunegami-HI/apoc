package dev.apoc.land.place;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;

/**
 * How high the land is, as {@code NoiseBasedChunkGenerator.getBaseHeight} says it before there are chunks, for a tenth of its
 * time or less. The game works out a column from the top of the world to its bottom each time it is asked, 1.5 ms; here it is
 * only the few cells round the surface, and their corners are kept for the next column. For one thread at a time, and dear to
 * make: {@link Source} lends them.
 */
final class Heights {
    /** Under this much of the density without its noise nothing is solid, whatever the noise; and from this much of it on the game takes it for the top of the land. */
    private static final double AIR = -1.7, TOP = 0.390625;
    /** The least density there is in the thinnest caves. */
    private static final double THIN = -0.1;
    /** Water in the land, and so the walls round it, comes no higher over what the game takes for its top; and where that is so deep all over it is the sea's. */
    private static final int WALL = 3, DEEP = 16;
    /** Of more columns than this nothing is kept for the next who asks; and a map that is emptied has room for so many entries. */
    private static final int MUCH = 1024, FEW = 16;
    /** Where the land is jagged peaks stand so much higher than that knows of. */
    private static final int JAGGED = 96;

    private final int wide, high, sea, bottom, top;
    private final RandomState noise;
    private final NoiseRouter router;
    private final DensityFunction density, smooth;
    private final Map<DensityFunction, DensityFunction> mine = new HashMap<>();
    private final Long2IntOpenHashMap floors = new Long2IntOpenHashMap(), surfaces = new Long2IntOpenHashMap(), tops = new Long2IntOpenHashMap();
    /** By chunk: where water stands in the land, and the walls round it. */
    private final Long2ObjectOpenHashMap<Aquifer> waters = new Long2ObjectOpenHashMap<>();
    private final Aquifer.FluidPicker seas;
    private final NoiseChunk tellsTop;

    Heights(RandomState noise, NoiseBasedChunkGenerator generator) {
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        wide = settings.noiseSettings().getCellWidth();
        high = settings.noiseSettings().getCellHeight();
        sea = settings.seaLevel();
        bottom = settings.noiseSettings().minY();
        top = bottom + settings.noiseSettings().height();
        this.noise = noise;
        router = noise.router();
        density = router.finalDensity().mapAll(this::kept);
        smooth = router.initialDensityWithoutJaggedness().mapAll(this::kept);
        // As in the generator, which keeps its own to itself.
        Aquifer.FluidStatus deep = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState()), all = new Aquifer.FluidStatus(sea, settings.defaultFluid());
        seas = (x, y, z) -> y < Math.min(-54, sea) ? deep : all;
        tellsTop = !settings.isAquifersEnabled() ? null : new NoiseChunk(1, noise, 0, 0, NoiseSettings.create(0, 16, 1, 2), new Beardifier(new ObjectArrayList<Beardifier.Rigid>().iterator(), new ObjectArrayList<JigsawJunction>().iterator()), settings, seas, Blender.empty()) {
            @Override
            public int preliminarySurfaceLevel(int x, int z) {
                return Heights.this.top(x, z);
            }
        };
    }

    /** The first air or water over the ground; in deep water a wall between two waters is not looked for. */
    int floor(int x, int z) {
        return floors.computeIfAbsent(ChunkPos.asLong(x, z), k -> {
            int floor = dig(x, z), top = top(x, z);
            return top < sea - DEEP ? floor : first(x, z, Math.max(sea - 1, top) + WALL, floor, true);
        });
    }

    /** The first air over the ground, or over the water on it. */
    int surface(int x, int z) {
        return surfaces.computeIfAbsent(ChunkPos.asLong(x, z), k -> {
            int floor = floor(x, z);
            return floor >= sea ? floor : top(x, z) < sea - DEEP ? sea : first(x, z, sea - 1, floor, false);
        });
    }

    /** From {@code from} down to {@code floor}, over which the noise leaves everything open: the first block that is ground after all, for a wall between two waters; or, unless {@code dry}, water. What is over it. */
    private int first(int x, int z, int from, int floor, boolean dry) {
        for (int y = from; y >= floor; y--) {
            BlockState there = water(x, z).computeSubstance(at(x, y, z), density.compute(at(x, y, z)));
            if (there == null || !dry && !there.isAir()) return y + 1;
        }
        return floor;
    }

    private Aquifer water(int x, int z) {
        return waters.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), k -> tellsTop == null ? Aquifer.createDisabled(seas) : Aquifer.create(tellsTop, new ChunkPos(k), router, noise.aquiferRandom(), bottom, top - bottom, seas));
    }

    /** Forgets what it was asked, if that is much, and gives the room for it back: these maps do not when they are emptied. */
    void clear() {
        if (floors.size() < MUCH) return;
        for (Long2IntOpenHashMap map : List.of(floors, surfaces, tops)) {
            map.clear();
            map.trim(FEW);
        }
        waters.clear();
        waters.trim(FEW);
        for (DensityFunction f : mine.values()) if (f instanceof Kept kept) {
            kept.known.clear();
            kept.known.trim(FEW);
        }
    }

    /** What the climate alone says of the height, near enough to begin with. */
    static int about(NoiseRouter router, int x, int z) {
        return (int) (router.depth().compute(new DensityFunction.SinglePointContext(x, 0, z)) * 128) + 2;
    }

    /** What the game takes for the top of the land as it lays out the waters in it: {@code NoiseChunk.preliminarySurfaceLevel}. */
    private int top(int x, int z) {
        int qx = x & ~3, qz = z & ~3;
        return tops.computeIfAbsent(ChunkPos.asLong(qx, qz), k -> {
            int y = Math.clamp(Mth.roundToward(about(router, qx, qz) + high, high), bottom, top);
            while (y < top && smooth.compute(at(qx, y + high, qz)) > TOP) y += high;
            while (y >= bottom && smooth.compute(at(qx, y, qz)) <= TOP) y -= high;
            return y < bottom ? Integer.MAX_VALUE : y;
        });
    }

    private int dig(int x, int z) {
        int y = Math.clamp(Mth.roundToward(about(router, x, z) + high, high), bottom, top);
        while (y < top && (smooth.compute(at(x, y, z)) > AIR || density.compute(at(x, y, z)) > 0)) y += high;
        if (router.erosion().compute(at(x, 0, z)) < -0.2) y = Math.min(top, y + JAGGED);
        // Within a cell the density goes evenly from top to bottom: there is ground in it only if at its bottom, or if a thin cave runs through that.
        for (y -= high; y >= bottom; y -= high) {
            if (density.compute(at(x, y, z)) <= THIN) continue;
            for (int in = high - 1; in >= 0; in--) if (density.compute(at(x, y + in, z)) > 0) return y + in + 1;
        }
        return bottom;
    }

    private static DensityFunction.FunctionContext at(int x, int y, int z) {
        return new DensityFunction.SinglePointContext(x, y, z);
    }

    /** As {@code NoiseChunk.wrapNew}: what the noise marks to be kept is kept, and what is worked out at the corners of cells alone goes evenly between. */
    private DensityFunction kept(DensityFunction of) {
        return mine.computeIfAbsent(of, f -> {
            if (!(f instanceof DensityFunctions.MarkerOrMarked m)) return f instanceof DensityFunctions.HolderHolder h ? h.function().value() : f;
            Object type = m.type();
            return switch (type.toString()) {
                case "Interpolated" -> new Corners(m.wrapped());
                case "FlatCache" -> new Flat(m.wrapped());
                case "Cache2D", "CacheOnce" -> new Last(m.wrapped());
                default -> m.wrapped();
            };
        });
    }

    private abstract static class Kept implements DensityFunction.SimpleFunction {
        final DensityFunction of;
        final Long2DoubleOpenHashMap known = new Long2DoubleOpenHashMap();

        Kept(DensityFunction of) {
            this.of = of;
        }

        @Override
        public double minValue() {
            return of.minValue();
        }

        @Override
        public double maxValue() {
            return of.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException();
        }
    }

    private final class Corners extends Kept {
        Corners(DensityFunction of) {
            super(of);
        }

        private double corner(int x, int y, int z) {
            return known.computeIfAbsent(BlockPos.asLong(x, y, z), k -> of.compute(at(x, y, z)));
        }

        /** In the order of {@code Mth.lerp3}, for the last bit to be the same; a corner that counts for nothing is not worked out. */
        @Override
        public double compute(DensityFunction.FunctionContext c) {
            int x = Math.floorDiv(c.blockX(), wide) * wide, y = Math.floorDiv(c.blockY(), high) * high, z = Math.floorDiv(c.blockZ(), wide) * wide;
            double dx = (double) (c.blockX() - x) / wide, dy = (double) (c.blockY() - y) / high, dz = (double) (c.blockZ() - z) / wide;
            double near = face(x, y, z, dx, dy);
            return dz == 0 ? near : Mth.lerp(dz, near, face(x, y, z + wide, dx, dy));
        }

        private double face(int x, int y, int z, double dx, double dy) {
            double low = edge(x, y, z, dx);
            return dy == 0 ? low : Mth.lerp(dy, low, edge(x, y + high, z, dx));
        }

        private double edge(int x, int y, int z, double dx) {
            double west = corner(x, y, z);
            return dx == 0 ? west : Mth.lerp(dx, west, corner(x + wide, y, z));
        }
    }

    private static final class Flat extends Kept {
        Flat(DensityFunction of) {
            super(of);
        }

        @Override
        public double compute(DensityFunction.FunctionContext c) {
            int x = c.blockX() & ~3, z = c.blockZ() & ~3;
            return known.computeIfAbsent(ChunkPos.asLong(x, z), k -> of.compute(at(x, 0, z)));
        }
    }

    private static final class Last extends Kept {
        private int x, y = Integer.MIN_VALUE, z;
        private double value;

        Last(DensityFunction of) {
            super(of);
        }

        @Override
        public double compute(DensityFunction.FunctionContext c) {
            if (c.blockX() != x || c.blockY() != y || c.blockZ() != z) {
                value = of.compute(c);
                x = c.blockX();
                y = c.blockY();
                z = c.blockZ();
            }
            return value;
        }
    }
}
