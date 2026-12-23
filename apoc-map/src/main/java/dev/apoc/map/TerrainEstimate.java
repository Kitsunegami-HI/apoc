package dev.apoc.map;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.common.Tags;
import org.slf4j.Logger;

/**
 * The terrain of land nobody has generated or surveyed, worked out from the level's own world generator without making
 * a chunk: so the terrain below the ark goes on to the horizon. Tiles of the {@link TerrainLayer#ESTIMATED} layer, in the
 * same form as surveyed ones, every sample known and no chunk surveyed; the client draws surveyed samples where there are
 * any and these elsewhere, blending the two where they meet.
 *
 * <p>How, by generator:
 * <ul>
 *     <li><b>noise</b> ({@link NoiseBasedChunkGenerator}, the overworld and anything built like it): per sample one
 *     column of the generator's final density, read straight from the level's {@link RandomState} as Mojang's own
 *     climate sampler does (markers unwrapped, no chunk; only the per-column parts kept per column), from about the
 *     height of the previous sample down
 *     (or up) in steps of the noise cell's height until the density changes sign; the surface is where linear
 *     interpolation puts the zero, as the generator itself interpolates between those corners. Below sea level the
 *     surface is water (ice where it is cold enough to snow). The colour comes from the biome there
 *     ({@link BiomeSource#getNoiseBiome} with the level's climate sampler, looked up on a 16-block grid on fine levels;
 *     each sample takes one of the four grid points round a place moved a little by a smooth noise, as likely as it is
 *     near, so the edge between two biomes wanders and frays instead of running along the grid): grass, sand, snow,
 *     stone, red sand, mycelium; forests get canopies scattered over them at the share of the ground their trees cover
 *     seen from above (the same share at every level), snow above the snow line. Structures, lakes above sea level and
 *     the surface rules' details are not there;</li>
 *     <li><b>flat</b> ({@link FlatLevelSource}): the layers' top, everywhere; nothing if there are no layers (the void);</li>
 *     <li>anything else (debug, other mods' own generators): nothing ({@link #available} false), the client draws only
 *     what was surveyed.</li>
 * </ul>
 * Every object read off the main thread is immutable or made for that: the density functions and noises (worldgen
 * evaluates the same ones from its worker threads at once), the climate sampler and the biome source (whose lookup keeps
 * its last result per thread), and a biome's temperature (its cache is per thread). Nothing touches the level.
 *
 * <p>Tiles are worked out when a client first asks, on one background thread ({@link Worker}) that takes at most the
 * config's share of a core ({@code estimateBudgetMicros} per tick), cheapest (coarsest) first, and kept encoded in memory
 * per level, least recently used going first past {@link #MAX_CACHED_BYTES}. The estimate never changes for a world, so
 * its version is fixed: a client's cached copy stays good. Level of detail 0 is not estimated: the noise has a corner
 * every 4 blocks, and the client stretches level 1 there.
 */
final class TerrainEstimate {
    private static final Logger LOG = LogUtils.getLogger();
    /** Changes whenever the rules below change, so clients drop their copies; what the data packs add to them counts by itself ({@link BiomeLooks#stamp}). */
    static final int FORMAT = 3;
    /** The finest level estimated: 4 blocks a sample, the noise's own horizontal step. */
    static final int FINEST_LOD = 1;
    /** Encoded tiles kept per level. */
    static final long MAX_CACHED_BYTES = 16L << 20;
    /** Tiles waiting to be worked out, per level; asks past it wait for the client to ask again. */
    static final int MAX_QUEUED = 4096;

    /** Works out a tile's samples. Called on the worker thread: must touch only what is safe there. */
    interface Columns {
        void fill(ShardPos pos, int lod, short[] heights, byte[] colours, byte[] depths, Stats stats);
    }

    /** What working out costs, for the log and the scenes. */
    static final class Stats {
        long columns, densities;
    }

    private record Key(long pos, int lod) {}

    @Nullable
    private final Columns columns;
    private final long version;
    private final String kind;
    // Main thread only.
    private final LinkedHashMap<Key, byte[]> cache = new LinkedHashMap<>(256, 0.75f, true);
    private final Set<Key> queued = new HashSet<>();
    private long cachedBytes;
    private volatile boolean closed;
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    // Measured on the worker.
    private final AtomicLong tiles = new AtomicLong(), columnsDone = new AtomicLong(), densities = new AtomicLong(), nanos = new AtomicLong();

    private record Done(Key key, byte[] bytes) {}

    TerrainEstimate(@Nullable Columns columns, long seed, String kind) {
        this.columns = columns;
        this.kind = kind;
        // Fixed for a world and these rules; never 0 (a client that has nothing says 0).
        long v = seed * 0x9E3779B97F4A7C15L ^ (long) FORMAT << 48 ^ kind.hashCode() ^ (long) BiomeLooks.stamp() << 8;
        this.version = v == 0 ? 1 : v;
    }

    /** How the level's terrain can be estimated (main thread: it reads the level's generator once). */
    static TerrainEstimate of(ServerLevel level) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        long seed = level.getSeed();
        try {
            if (generator instanceof NoiseBasedChunkGenerator noise) {
                RandomState random = level.getChunkSource().randomState();
                NoiseGeneratorSettings settings = noise.generatorSettings().value();
                return new TerrainEstimate(new NoiseColumns(settings, settings.noiseSettings().clampToHeightAccessor(level), random,
                        generator.getBiomeSource(), seed), seed, "noise");
            }
            if (generator instanceof FlatLevelSource flat) {
                Columns c = FlatColumns.of(flat.settings().getLayers(), level.getMinBuildHeight());
                return new TerrainEstimate(c, seed, c == null ? "void" : "flat");
            }
        } catch (RuntimeException e) {
            LOG.warn("apoc-map: the terrain of {} cannot be estimated ({}); only surveyed terrain is drawn far away", level.dimension().location(), e.toString());
        }
        return new TerrainEstimate(null, seed, "none");
    }

    /** Whether this level's terrain can be estimated at all. */
    boolean available() {
        return columns != null && MapConfig.estimateBudgetNanos() > 0;
    }

    long version() {
        return version;
    }

    String kind() {
        return kind;
    }

    /**
     * A tile's bytes if worked out; otherwise null, and it is queued to be worked out (main thread). Only for levels this
     * estimates ({@link #available}) and {@link #FINEST_LOD} and coarser.
     */
    @Nullable
    byte[] encoded(ShardPos pos, int lod) {
        Key key = new Key(pos.asLong(), lod);
        byte[] bytes = cache.get(key);
        if (bytes != null || columns == null) return bytes;
        if (queued.size() < MAX_QUEUED && queued.add(key)) {
            Worker.submit(new Job(this, pos, lod, null));
        }
        return null;
    }

    /** Takes in what the worker finished (main thread, every tick). */
    void tick() {
        for (Done d; (d = done.poll()) != null; ) {
            queued.remove(d.key);
            if (d.bytes == null) continue;
            byte[] old = cache.put(d.key, d.bytes);
            cachedBytes += d.bytes.length - (old == null ? 0 : old.length);
            for (var it = cache.entrySet().iterator(); cachedBytes > MAX_CACHED_BYTES && it.hasNext(); ) {
                cachedBytes -= it.next().getValue().length;
                it.remove();
            }
        }
    }

    /** A tile worked out on the worker, whatever the queue holds (for tests and the scenes); completes on the worker. */
    CompletableFuture<TerrainTile> tile(ShardPos pos, int lod) {
        CompletableFuture<TerrainTile> future = new CompletableFuture<>();
        if (columns == null) future.completeExceptionally(new IllegalStateException("the terrain of this level is not estimated (" + kind + ")"));
        else Worker.submit(new Job(this, pos, lod, future));
        return future;
    }

    /** Works a tile out now, on the calling thread (any thread). */
    TerrainTile compute(ShardPos pos, int lod) {
        if (columns == null) throw new IllegalStateException("the terrain of this level is not estimated (" + kind + ")");
        if (lod < FINEST_LOD) throw new IllegalArgumentException("level of detail " + lod + " is not estimated");
        int side = TerrainTile.side(lod), n = side * side;
        short[] h = new short[n];
        byte[] c = new byte[n], d = new byte[n];
        Stats stats = new Stats();
        long start = System.nanoTime();
        columns.fill(pos, lod, h, c, d, stats);
        tiles.incrementAndGet();
        columnsDone.addAndGet(stats.columns);
        densities.addAndGet(stats.densities);
        nanos.addAndGet(System.nanoTime() - start);
        return new TerrainTile(pos, lod, version, h, c, d, new long[TerrainTile.SURVEY_LONGS]);
    }

    /** "n tiles, n columns, n density samples, n ms": what working out has cost so far. */
    String costs() {
        long cols = Math.max(1, columnsDone.get());
        return String.format(java.util.Locale.ROOT, "%d tiles, %d columns (%.1f density samples and %.1f us each), %d ms in all",
                tiles.get(), columnsDone.get(), densities.get() / (double) cols, nanos.get() / 1000.0 / cols, nanos.get() / 1_000_000);
    }

    void close() {
        closed = true;
    }

    private record Job(TerrainEstimate owner, ShardPos pos, int lod, @Nullable CompletableFuture<TerrainTile> future) {
        /** Cheaper first: a coarser tile has a quarter of the columns. */
        long priority(long sequence) {
            return (long) (TerrainTile.LEVELS - lod) << 40 | sequence & (1L << 40) - 1;
        }

        void run() {
            if (owner.closed) {
                if (future != null) future.cancel(false);
                return;
            }
            try {
                TerrainTile tile = owner.compute(pos, lod);
                if (future != null) future.complete(tile);
                else owner.done.add(new Done(new Key(pos.asLong(), lod), TileCodec.encode(tile)));
            } catch (RuntimeException e) {
                LOG.warn("apoc-map: the terrain of shard {} could not be estimated at level of detail {}", pos, lod, e);
                if (future != null) future.completeExceptionally(e);
                else owner.done.add(new Done(new Key(pos.asLong(), lod), null));
            }
        }
    }

    /**
     * The one background thread working estimates out, for every level: cheapest first, and resting after each tile
     * long enough to stay within the config's share of a core.
     */
    static final class Worker {
        private record Queued(long priority, Job job) {}

        private static final PriorityBlockingQueue<Queued> QUEUE = new PriorityBlockingQueue<>(64,
                (a, b) -> Long.compare(a.priority, b.priority));
        private static final AtomicLong SEQUENCE = new AtomicLong();
        private static volatile Thread thread;

        private Worker() {}

        static void submit(Job job) {
            QUEUE.add(new Queued(job.priority(SEQUENCE.getAndIncrement()), job));
            if (thread == null) start();
        }

        private static synchronized void start() {
            if (thread != null) return;
            Thread t = new Thread(Worker::loop, "apoc-map estimate");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            thread = t;
            t.start();
        }

        private static void loop() {
            while (true) {
                Queued q;
                try {
                    q = QUEUE.take();
                } catch (InterruptedException e) {
                    return;
                }
                long start = System.nanoTime();
                q.job.run();
                // A tick is 50 ms; working budget of it, resting the rest, on average.
                long spent = System.nanoTime() - start, budget = MapConfig.estimateBudgetNanos();
                if (budget > 0 && budget < 50_000_000L) LockSupport.parkNanos(spent * (50_000_000L - budget) / budget);
            }
        }
    }

    /** A hash of a column and the seed, 0–1: where trees stand, which grass is stone. */
    static float hash(long seed, int x, int z, int salt) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 40) / (float) (1L << 24);
    }

    /** A smooth noise 0–1 over blocks, its features about {@code scale} across. */
    static float smooth(long seed, int x, int z, int salt, int scale) {
        int x0 = Math.floorDiv(x, scale), z0 = Math.floorDiv(z, scale);
        float fx = (x - x0 * scale) / (float) scale, fz = (z - z0 * scale) / (float) scale;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        float a = hash(seed, x0, z0, salt), b = hash(seed, x0 + 1, z0, salt), c = hash(seed, x0, z0 + 1, salt), d = hash(seed, x0 + 1, z0 + 1, salt);
        float north = a + (b - a) * fx, south = c + (d - c) * fx;
        return north + (south - north) * fz;
    }

    /** Where in its square a sample's column is read: on the noise's 4-block grid, as near the middle as it goes. */
    static int column(int squareMin, int step) {
        return squareMin + (step / 2 & ~3);
    }

    /** The flat world's top layer, everywhere. */
    record FlatColumns(short height, byte colour, byte depth) implements Columns {
        /** The flat world's top (its layers bottom up; a layer may be null, as in vanilla's own list), or null for none. */
        @Nullable
        static FlatColumns of(List<BlockState> layers, int minY) {
            int top = -1;
            for (int i = layers.size() - 1; i >= 0; i--) {
                BlockState state = layers.get(i);
                if (state != null && !state.isAir()) {
                    top = i;
                    break;
                }
            }
            if (top < 0) return null;
            BlockState state = layers.get(top);
            MapColor colour = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            int depth = 0;
            for (int i = top; i >= 0 && layers.get(i) != null && !layers.get(i).getFluidState().isEmpty(); i--) depth++;
            return new FlatColumns((short) (minY + top + 1), (byte) colour.id, (byte) Math.min(255, depth));
        }

        @Override
        public void fill(ShardPos pos, int lod, short[] heights, byte[] colours, byte[] depths, Stats stats) {
            java.util.Arrays.fill(heights, height);
            java.util.Arrays.fill(colours, colour);
            java.util.Arrays.fill(depths, depth);
            stats.columns += heights.length;
        }
    }

    /** The noise generator's terrain: see the class comment. */
    static final class NoiseColumns implements Columns {
        private final DensityFunction density;
        private final int minY, height, cell, seaLevel;
        /** The sea's map colour (water; lava in the nether), or -1 if the generator's seas are air (the end). */
        private final int sea;
        private final BiomeSource biomes;
        private final Climate.Sampler sampler;
        private final long seed;
        private final Map<Holder<Biome>, Look> looks = new ConcurrentHashMap<>();
        /** Blocks between biome lookups, on fine levels. */
        static final int BIOME_SQUARE = 16;
        /**
         * How far a sample's place is moved, at most, before its biome is chosen, and over how many blocks the move
         * turns: biomes' edges wander by that much instead of running straight along the lookups' grid.
         */
        static final int BIOME_WARP = 16, BIOME_WARP_SCALE = 96;
        /** How wide the patches of ground of several kinds are, in blocks. */
        static final int GROUND_PATCH = 12;

        NoiseColumns(NoiseGeneratorSettings settings, NoiseSettings noise, RandomState random, BiomeSource biomes, long seed) {
            this.density = random.router().finalDensity();
            this.minY = noise.minY();
            this.height = noise.height();
            this.cell = noise.getCellHeight();
            this.seaLevel = settings.seaLevel();
            this.sea = settings.defaultFluid().isAir() ? -1 : settings.defaultFluid().getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).id;
            this.biomes = biomes;
            this.sampler = random.sampler();
            this.seed = seed;
        }

        /**
         * The final density as each thread evaluates it: as RandomState does for its climate sampler, holders and markers
         * (interpolation, caches) unwrapped, so it is evaluated directly at a point with no chunk round it; but the parts
         * the generator keeps per column ({@code flat_cache}, {@code cache_2d}: continentalness, erosion, the terrain
         * shaper's splines) keep their last column's value, as a chunk's noise does. The search reads one column at a
         * time, so these are worked out once a column instead of once a sample. One per thread: the caches change.
         */
        private final ThreadLocal<DensityFunction> wired = ThreadLocal.withInitial(this::wire);

        private DensityFunction wire() {
            Map<DensityFunction, DensityFunction> done = new HashMap<>();
            return density.mapAll(f -> done.computeIfAbsent(f, NoiseColumns::unwrap));
        }

        private static DensityFunction unwrap(DensityFunction f) {
            if (f instanceof DensityFunctions.HolderHolder holder) return holder.function().value();
            if (f instanceof DensityFunctions.MarkerOrMarked marker) {
                // The marker's type is not visible from here; its name in the data is (flat_cache, cache_2d, interpolated...).
                Object type = marker.type();
                String name = type instanceof net.minecraft.util.StringRepresentable named ? named.getSerializedName() : "";
                boolean perColumn = name.equals("flat_cache") || name.equals("cache_2d");
                return perColumn ? new ColumnCache(marker.wrapped()) : marker.wrapped();
            }
            return f;
        }

        /** A function of the column only, kept for the column last asked about. One thread's. */
        private static final class ColumnCache implements DensityFunction {
            private final DensityFunction wrapped;
            private int x = Integer.MIN_VALUE, z = Integer.MIN_VALUE;
            private double value;

            ColumnCache(DensityFunction wrapped) {
                this.wrapped = wrapped;
            }

            @Override
            public double compute(FunctionContext context) {
                if (context.blockX() != x || context.blockZ() != z) {
                    value = wrapped.compute(context);
                    x = context.blockX();
                    z = context.blockZ();
                }
                return value;
            }

            @Override
            public void fillArray(double[] values, ContextProvider provider) {
                provider.fillAllDirectly(values, this);
            }

            @Override
            public DensityFunction mapAll(Visitor visitor) {
                return visitor.apply(new ColumnCache(wrapped.mapAll(visitor)));
            }

            @Override
            public double minValue() {
                return wrapped.minValue();
            }

            @Override
            public double maxValue() {
                return wrapped.maxValue();
            }

            @Override
            public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> codec() {
                return wrapped.codec();
            }
        }

        /** A point to evaluate the density at, moved about rather than made anew, and the thread's density. One per thread. */
        private static final class Probe implements DensityFunction.FunctionContext {
            final DensityFunction density;
            int x, y, z;

            Probe(DensityFunction density) {
                this.density = density;
            }

            @Override
            public int blockX() {
                return x;
            }

            @Override
            public int blockY() {
                return y;
            }

            @Override
            public int blockZ() {
                return z;
            }
        }

        private double densityAt(Probe p, int x, int y, int z, Stats stats) {
            p.x = x;
            p.y = y;
            p.z = z;
            stats.densities++;
            return p.density.compute(p);
        }

        /**
         * One above the top solid block of a column, by the density's sign at the noise cell's corners, starting a little
         * above {@code guess}; {@link Integer#MIN_VALUE} if nothing in the column is solid.
         */
        int surface(Probe p, int x, int z, int guess, Stats stats) {
            int cells = height / cell;
            int k = Math.max(0, Math.min(cells, Math.floorDiv(guess - minY, cell) + 2));
            double d = densityAt(p, x, minY + k * cell, z, stats);
            if (d > 0) {
                for (int up = k + 1; up <= cells; up++) {
                    double above = densityAt(p, x, minY + up * cell, z, stats);
                    if (above <= 0) return crossing(minY + (up - 1) * cell, d, above);
                    d = above;
                }
                return minY + height;
            }
            for (int down = k - 1; down >= 0; down--) {
                double below = densityAt(p, x, minY + down * cell, z, stats);
                if (below > 0) return crossing(minY + down * cell, below, d);
                d = below;
            }
            // Nothing solid below the start: the ground may be above it (an island floating over the void, or a start
            // in a cave). Down from the top, then.
            double above = densityAt(p, x, minY + cells * cell, z, stats);
            if (above > 0) return minY + height;
            for (int down = cells - 1; down > k; down--) {
                double here = densityAt(p, x, minY + down * cell, z, stats);
                if (here > 0) return crossing(minY + down * cell, here, above);
                above = here;
            }
            return Integer.MIN_VALUE;
        }

        /** Solid below the zero between a corner with density {@code low} > 0 and the one a cell above with {@code high}. */
        private int crossing(int y, double low, double high) {
            return (int) Math.ceil(y + cell * low / (low - high));
        }

        /**
         * The biomes of one tile, looked up on a grid (every {@code spacing} blocks, at the height of the first sample
         * that asks) and shared by the samples round each grid point.
         */
        private final class BiomeGrid {
            private final int spacing, gx0, gz0, w;
            private final Holder<Biome>[] grid;

            @SuppressWarnings("unchecked")
            BiomeGrid(ShardPos pos, int size, int spacing) {
                this.spacing = spacing;
                gx0 = Math.floorDiv(pos.minBlockX() - BIOME_WARP, spacing);
                gz0 = Math.floorDiv(pos.minBlockZ() - BIOME_WARP, spacing);
                w = Math.floorDiv(pos.minBlockX() + size + BIOME_WARP, spacing) + 2 - gx0;
                int h = Math.floorDiv(pos.minBlockZ() + size + BIOME_WARP, spacing) + 2 - gz0;
                grid = new Holder[w * h];
            }

            /**
             * The biome of a sample: one of the four grid points round its place moved by a smooth noise, each as
             * likely as the place is near it.
             */
            Holder<Biome> at(int x, int y, int z) {
                float wx = x + BIOME_WARP * (2 * smooth(seed, x, z, 4, BIOME_WARP_SCALE) - 1);
                float wz = z + BIOME_WARP * (2 * smooth(seed, x, z, 5, BIOME_WARP_SCALE) - 1);
                int cx = Math.floorDiv((int) Math.floor(wx), spacing), cz = Math.floorDiv((int) Math.floor(wz), spacing);
                float fx = (wx - cx * spacing) / spacing, fz = (wz - cz * spacing) / spacing;
                float r = hash(seed, x, z, 6), w00 = (1 - fx) * (1 - fz), w10 = fx * (1 - fz), w01 = (1 - fx) * fz;
                if (r >= w00) {
                    if (r < w00 + w10) {
                        cx++;
                    } else if (r < w00 + w10 + w01) {
                        cz++;
                    } else {
                        cx++;
                        cz++;
                    }
                }
                int k = (cz - gz0) * w + cx - gx0;
                Holder<Biome> b = grid[k];
                if (b == null) {
                    b = biomes.getNoiseBiome(QuartPos.fromBlock(cx * spacing), QuartPos.fromBlock(y), QuartPos.fromBlock(cz * spacing), sampler);
                    grid[k] = b;
                }
                return b;
            }
        }

        /** What a place is of, where the ground is of several kinds: in patches with wandering edges, as many of each as there are of it. */
        private int ground(Mix ground, int x, int z) {
            int wx = x + Math.round(GROUND_PATCH * (smooth(seed, x, z, 8, GROUND_PATCH) - 0.5f)), wz = z + Math.round(GROUND_PATCH * (smooth(seed, x, z, 9, GROUND_PATCH) - 0.5f));
            return ground.at(hash(seed, Math.floorDiv(wx, GROUND_PATCH), Math.floorDiv(wz, GROUND_PATCH), 7));
        }

        @Override
        public void fill(ShardPos pos, int lod, short[] heights, byte[] colours, byte[] depths, Stats stats) {
            int side = TerrainTile.side(lod), step = TerrainTile.step(lod);
            Probe probe = new Probe(wired.get());
            // Biomes change over tens of blocks: on fine levels they are looked up on a 16-block grid and shared.
            BiomeGrid grid = new BiomeGrid(pos, side * step, Math.max(BIOME_SQUARE, step));
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            // The search starts near the last column's ground; a row starts near the ground at the start of the last row.
            int guess = seaLevel, rowStart = seaLevel;
            for (int sz = 0; sz < side; sz++) {
                for (int sx = 0; sx < side; sx++) {
                    int x = column(pos.minBlockX() + sx * step, step), z = column(pos.minBlockZ() + sz * step, step), i = sz * side + sx;
                    if (sx == 0) guess = rowStart;
                    int ground = surface(probe, x, z, guess, stats);
                    stats.columns++;
                    if (ground == Integer.MIN_VALUE) {
                        // Nothing solid: open to the void, drawn as nothing.
                        heights[i] = TerrainTile.UNKNOWN;
                        guess = seaLevel;
                        continue;
                    }
                    guess = ground;
                    if (sx == 0) rowStart = ground;
                    int y = sea >= 0 ? Math.max(ground, seaLevel) : ground;
                    Holder<Biome> biome = grid.at(x, y, z);
                    Look look = looks.computeIfAbsent(biome, Look::of);
                    if (ground < seaLevel && sea >= 0) {
                        heights[i] = (short) seaLevel;
                        depths[i] = (byte) Math.min(255, seaLevel - ground);
                        boolean frozen = sea == MapColor.WATER.id && biome.value().coldEnoughToSnow(at.set(x, seaLevel, z));
                        colours[i] = (byte) (frozen ? MapColor.ICE.id : sea);
                        continue;
                    }
                    int colour = look.ground.only() ? look.ground.at(0) : ground(look.ground, x, z);
                    // Above the snow line (a biome's temperature drops with height), snow lies on the ground.
                    if (look.snowCovers && biome.value().coldEnoughToSnow(at.set(x, ground, z))) colour = MapColor.SNOW.id;
                    else if (look.stony > 0 && hash(seed, x, z, 1) < look.stony) colour = MapColor.STONE.id;
                    int top = ground;
                    if (look.trees > 0) {
                        // Canopies: on as many samples as the trees cover at every level, so a forest looks the same near
                        // and far; a sample a few blocks across stands a tree high, a wider one by the average over it.
                        boolean canopy = hash(seed, x, z, 2) < look.trees;
                        top += step <= 8 ? canopy ? look.canopy : 0 : Math.round(look.canopy * look.trees);
                        if (canopy && colour != MapColor.SNOW.id) colour = look.leaves.at(hash(seed, x, z, 3));
                    }
                    heights[i] = (short) Math.min(Short.MAX_VALUE, top);
                    depths[i] = 0;
                    colours[i] = (byte) colour;
                }
            }
        }
    }

    /** Map colours, and up to where between 0 and 1 each of them goes. */
    record Mix(int[] colours, float[] upTo) {
        static Mix of(MapColor colour) {
            return of(List.of(colour), List.of(1));
        }

        static Mix of(List<MapColor> colours, List<Integer> weights) {
            float all = weights.stream().mapToInt(w -> w).sum(), sum = 0;
            int[] ids = new int[colours.size()];
            float[] upTo = new float[ids.length];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = colours.get(i).id;
                upTo[i] = (sum += weights.get(i)) / all;
            }
            return new Mix(ids, upTo);
        }

        boolean only() {
            return colours.length == 1;
        }

        /** The one {@code roll} (0-1) falls on. */
        int at(float roll) {
            for (int i = 0; i < upTo.length - 1; i++) if (roll < upTo[i]) return colours[i];
            return colours[colours.length - 1];
        }
    }

    /**
     * How a biome looks from far above: its ground's map colours, whether snow settles on it, how much of it is bare
     * stone, and its trees (how much of the ground their canopies cover, how high, of what colours). As the data packs say
     * ({@link BiomeLooks}); else vanilla's biomes by name where they differ from their kind, and the rest by the biome tags
     * of vanilla and NeoForge, so modded biomes tagged the usual way look right too.
     */
    record Look(Mix ground, boolean snowCovers, float stony, float trees, int canopy, Mix leaves) {
        /** Ground and canopies each all of one colour. */
        Look(int ground, boolean snowCovers, float stony, float trees, int canopy, int leaves) {
            this(Mix.of(MapColor.byId(ground)), snowCovers, stony, trees, canopy, Mix.of(MapColor.byId(leaves)));
        }

        // The share of the ground under leaves, and its colours, as surveyed ground shows them from above (the canopy
        // bench of the development scenes, a world of seed 1); a canopy's height a little over what the survey shows,
        // which is lower where leaves stand next to leaves.
        static Look of(Holder<Biome> b) {
            Look told = BiomeLooks.of(b);
            if (told != null) return told;
            boolean snowy = b.is(Tags.Biomes.IS_SNOWY) || b.is(Tags.Biomes.IS_ICY);
            int leaves = snowy ? MapColor.SNOW.id : MapColor.PLANT.id, grass = MapColor.GRASS.id;
            if (b.is(BiomeTags.IS_BADLANDS)) return new Look(MapColor.COLOR_ORANGE.id, false, 0, b.is(Biomes.WOODED_BADLANDS) ? 0.2f : 0, 5, leaves);
            if (b.is(Tags.Biomes.IS_DESERT) || (b.is(BiomeTags.IS_BEACH) && !snowy) || b.is(Tags.Biomes.IS_SANDY) && !b.is(BiomeTags.IS_SAVANNA)) {
                return new Look(MapColor.SAND.id, false, 0, 0, 0, leaves);
            }
            if (b.is(Tags.Biomes.IS_MUSHROOM)) return new Look(MapColor.COLOR_PURPLE.id, false, 0, 0.05f, 6, MapColor.COLOR_RED.id);
            if (b.is(Tags.Biomes.IS_STONY_SHORES)) return new Look(MapColor.STONE.id, false, 0, 0, 0, leaves);
            if (b.is(BiomeTags.IS_NETHER)) return new Look(MapColor.NETHER.id, false, 0, 0, 0, leaves);
            if (b.is(BiomeTags.IS_END)) return new Look(MapColor.SAND.id, false, 0, 0, 0, leaves);
            if (snowy) {
                // Spruces under snow show as snow standing over the ground.
                float trees = b.is(Biomes.GROVE) ? 0.6f : b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_FOREST) ? 0.5f : b.is(Tags.Biomes.IS_MOUNTAIN) ? 0 : 0.05f;
                return new Look(MapColor.SNOW.id, true, b.is(Tags.Biomes.IS_MOUNTAIN_PEAK) ? 0.15f : 0, trees, 8, leaves);
            }
            if (b.is(Tags.Biomes.IS_MOUNTAIN_PEAK)) return new Look(MapColor.STONE.id, true, 0, 0, 0, leaves);
            // Stone and gravel show through on the windswept hills, not under their forests and savannas.
            float stony = b.is(Tags.Biomes.IS_WINDSWEPT) && !b.is(Biomes.WINDSWEPT_FOREST) && !b.is(BiomeTags.IS_SAVANNA) ? 0.45f : 0;
            // Cherry trees: pink leaves and the green under and among them, about half and half.
            if (b.is(Biomes.CHERRY_GROVE)) return new Look(Mix.of(MapColor.GRASS), true, 0, 0.65f, 7, Mix.of(List.of(MapColor.PLANT, MapColor.COLOR_PINK), List.of(1, 1)));
            if (b.is(Biomes.SPARSE_JUNGLE)) return new Look(grass, true, stony, 0.42f, 7, leaves);
            if (b.is(Biomes.BAMBOO_JUNGLE)) return new Look(MapColor.PODZOL.id, true, stony, 0.8f, 10, leaves);
            if (b.is(BiomeTags.IS_JUNGLE)) return new Look(grass, true, stony, 0.95f, 10, leaves);
            if (b.is(Biomes.DARK_FOREST)) return new Look(grass, true, stony, 0.75f, 8, leaves);
            if (b.is(Biomes.OLD_GROWTH_BIRCH_FOREST)) return new Look(grass, true, stony, 0.5f, 9, leaves);
            // The old-growth taigas: tall spruces over podzol and coarse dirt.
            if (b.is(Tags.Biomes.IS_OLD_GROWTH)) return new Look(MapColor.PODZOL.id, true, stony, 0.68f, 12, leaves);
            if (b.is(Biomes.MANGROVE_SWAMP)) return new Look(MapColor.TERRACOTTA_CYAN.id, true, stony, 0.85f, 10, leaves);
            if (b.is(Tags.Biomes.IS_SWAMP)) return new Look(grass, true, stony, 0.33f, 6, leaves);
            if (b.is(Biomes.BIRCH_FOREST)) return new Look(grass, true, stony, 0.55f, 7, leaves);
            if (b.is(Biomes.WINDSWEPT_FOREST)) return new Look(grass, true, stony, 0.25f, 8, leaves);
            if (b.is(BiomeTags.IS_TAIGA)) return new Look(grass, true, stony, 0.5f, 8, leaves);
            if (b.is(BiomeTags.IS_FOREST)) return new Look(grass, true, stony, 0.45f, 6, leaves);
            if (b.is(Tags.Biomes.IS_DENSE_VEGETATION)) return new Look(grass, true, stony, 0.6f, 7, leaves);
            if (b.is(Biomes.WINDSWEPT_SAVANNA)) return new Look(grass, true, stony, 0.12f, 6, leaves);
            if (b.is(BiomeTags.IS_SAVANNA)) return new Look(grass, true, stony, 0.22f, 6, leaves);
            if (b.is(Biomes.MEADOW)) return new Look(grass, true, 0, 0.12f, 6, leaves);
            if (b.is(Tags.Biomes.IS_PLAINS) || b.is(Tags.Biomes.IS_SPARSE_VEGETATION)) return new Look(grass, true, stony, 0.05f, 6, leaves);
            return new Look(grass, true, stony, b.is(Tags.Biomes.IS_WINDSWEPT) ? 0.01f : 0.05f, 6, leaves);
        }
    }
}
