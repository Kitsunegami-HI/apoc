package dev.apoc.map;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/**
 * Surveying one dimension: a queue of chunks to read, worked through on the main thread within a time budget per tick.
 * A chunk that is loaded is read there and then; one that is not is read from its saved data (the chunk storage's own
 * IO thread) and decoded on a background thread, and its sample comes back to the main thread to be written in. A
 * chunk that was never generated, or is still part-way, is left alone: the survey never generates anything (nor makes
 * an empty region file by asking for one: a chunk whose region file does not exist is not read).
 *
 * <p>What is still queued when the level saves or the server stops is kept ({@link ShardStore#savePending}) and queued
 * again when the level next opens, so a change saved during shutdown is not lost.
 */
final class LevelSurvey {
    private static final Logger LOG = LogUtils.getLogger();
    /** Saved chunks being read at once, per dimension. */
    private static final int MAX_IN_FLIGHT = 32;
    /**
     * A chunk saved just now may not be in its region file yet (the storage writes on its own thread); if the region
     * file is missing, such a chunk is tried once more this many ticks later.
     */
    private static final int RETRY_TICKS = 40;
    private static final AtomicInteger THREADS = new AtomicInteger();
    private static final ExecutorService DECODER = Executors.newFixedThreadPool(
            Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() / 4)), task -> {
                Thread t = new Thread(task, "apoc-map survey " + THREADS.incrementAndGet());
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });

    enum Outcome { LOADED, SAVED, NOT_GENERATED, NOT_FULL, OTHER_VERSION, UNREADABLE }

    private record Done(long chunk, Outcome outcome, ChunkSample sample) {}

    private final ServerLevel level;
    private final ShardStore store;
    private final LongLinkedOpenHashSet queue = new LongLinkedOpenHashSet();
    private final LongOpenHashSet inFlight = new LongOpenHashSet();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private final List<Job> jobs = new ArrayList<>();
    /** Chunks queued because they were saved, until first tried. */
    private final LongOpenHashSet justSaved = new LongOpenHashSet();
    /** Chunks to queue again at a later tick (chunk → tick). */
    private final Long2LongOpenHashMap later = new Long2LongOpenHashMap();
    private final Path regions;
    private long ticks;
    private volatile boolean closed;

    LevelSurvey(ServerLevel level) {
        this.level = level;
        Path folder = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        this.store = new ShardStore(folder.resolve("data").resolve(ApocMap.MODID).resolve("terrain"));
        this.regions = folder.resolve("region");
        for (long chunk : store.takePending()) queue.add(chunk);
        for (long chunk : store.takeResurvey()) queue.add(chunk);
    }

    ServerLevel level() {
        return level;
    }

    ShardStore store() {
        return store;
    }

    void enqueue(ChunkPos chunk) {
        queue.add(chunk.toLong());
    }

    /** A chunk that was just saved (it may not have reached its region file yet). */
    void enqueueSaved(ChunkPos chunk) {
        queue.add(chunk.toLong());
        justSaved.add(chunk.toLong());
    }

    int pending() {
        return queue.size() + inFlight.size() + later.size();
    }

    /** Keeps what is still to be surveyed (level save, server stop). */
    void savePending() {
        LongOpenHashSet all = new LongOpenHashSet(queue);
        all.addAll(inFlight);
        all.addAll(later.keySet());
        store.savePending(all);
    }

    CompletableFuture<SurveyReport> survey(ChunkPos from, ChunkPos to) {
        int minX = Math.min(from.x, to.x), maxX = Math.max(from.x, to.x), minZ = Math.min(from.z, to.z), maxZ = Math.max(from.z, to.z);
        Job job = new Job();
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                long key = ChunkPos.asLong(x, z);
                job.remaining.add(key);
                job.shards.add(ShardPos.ofChunk(x, z).asLong());
                queue.add(key);
            }
        }
        job.chunks = job.remaining.size();
        jobs.add(job);
        return job.future;
    }

    /** One tick's share of the work. */
    void tick(long deadline) {
        ticks++;
        if (!later.isEmpty()) {
            for (var it = later.long2LongEntrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (e.getLongValue() <= ticks) {
                    queue.add(e.getLongKey());
                    it.remove();
                }
            }
        }
        for (Done d; (d = done.poll()) != null; ) {
            inFlight.remove(d.chunk);
            finish(d.chunk, d.outcome, d.sample);
        }
        while (!queue.isEmpty() && System.nanoTime() < deadline) {
            long key = queue.firstLong();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            LevelChunk loaded = level.getChunkSource().getChunkNow(x, z);
            if (loaded != null) {
                queue.removeFirstLong();
                justSaved.remove(key);
                // The chunk alone, not the level: a neighbour outside it must never be loaded for a map colour.
                ChunkColumns columns = ChunkColumns.of(loaded);
                finish(key, Outcome.LOADED, ChunkSampler.sample(columns, ChunkColumns.getter(columns)));
            } else if (inFlight.contains(key)) {
                // Already being read: its result answers this request too.
                queue.removeFirstLong();
            } else if (!Files.exists(regions.resolve("r." + (x >> 5) + "." + (z >> 5) + ".mca"))) {
                // Asking the storage for it would make an empty region file.
                queue.removeFirstLong();
                if (justSaved.remove(key)) later.put(key, ticks + RETRY_TICKS);
                else finish(key, Outcome.NOT_GENERATED, null);
            } else if (inFlight.size() < MAX_IN_FLIGHT) {
                queue.removeFirstLong();
                justSaved.remove(key);
                inFlight.add(key);
                readSaved(key, x, z);
            } else {
                break;
            }
        }
        completeJobs();
    }

    private void readSaved(long key, int x, int z) {
        int minY = level.getMinBuildHeight(), height = level.getHeight();
        CompletableFuture<Optional<CompoundTag>> read = level.getChunkSource().chunkMap.read(new ChunkPos(x, z));
        read.thenApplyAsync(tag -> decode(key, tag, x, z, minY, height), DECODER)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        LOG.debug("apoc-map: chunk {},{} could not be surveyed", x, z, error);
                        result = new Done(key, Outcome.UNREADABLE, null);
                    }
                    if (!closed) done.add(result);
                });
    }

    private static Done decode(long key, Optional<CompoundTag> tag, int x, int z, int minY, int height) {
        if (tag.isEmpty()) return new Done(key, Outcome.NOT_GENERATED, null);
        SavedChunk.Read read = SavedChunk.read(tag.get(), x, z, minY, height);
        if (read.chunk() == null) {
            Outcome outcome = read.refusal() == SavedChunk.Refusal.NOT_FULL ? Outcome.NOT_FULL
                    : read.refusal() == SavedChunk.Refusal.OTHER_VERSION ? Outcome.OTHER_VERSION
                    : Outcome.UNREADABLE;
            return new Done(key, outcome, null);
        }
        try {
            return new Done(key, Outcome.SAVED, ChunkSampler.sample(read.chunk(), ChunkColumns.getter(read.chunk())));
        } catch (RuntimeException e) {
            LOG.debug("apoc-map: saved chunk {},{} could not be decoded", x, z, e);
            return new Done(key, Outcome.UNREADABLE, null);
        }
    }

    private void finish(long key, Outcome outcome, ChunkSample sample) {
        if (sample != null) store.apply(sample);
        for (Job job : jobs) {
            if (job.remaining.remove(key)) job.count(outcome);
        }
    }

    private void completeJobs() {
        jobs.removeIf(job -> {
            if (!job.remaining.isEmpty()) return false;
            long nanos = System.nanoTime() - job.start;
            int shards = 0;
            long known = 0;
            List<TerrainTile> toEncode = new ArrayList<>();
            for (long s : job.shards) {
                ShardPos pos = ShardPos.fromLong(s);
                if (!store.has(pos)) continue;
                shards++;
                int size = store.storedSize(pos);
                if (size > 0) known += size;
                else {
                    TerrainShard shard = store.get(pos, false);
                    if (shard != null) toEncode.add(shard.tile(0));
                }
            }
            // Encoding every changed shard here would stall the tick: the tiles are immutable, so it happens off it.
            int counted = shards;
            long base = known;
            CompletableFuture.supplyAsync(() -> {
                long bytes = base;
                for (TerrainTile tile : toEncode) bytes += TileCodec.encode(tile).length;
                return bytes;
            }, DECODER).thenAcceptAsync(bytes -> job.future.complete(new SurveyReport(job.chunks, job.counts[0], job.counts[1],
                    job.counts[2], job.counts[3], job.counts[4], job.counts[5], nanos, counted, bytes)), level.getServer());
            return true;
        });
    }

    /** The server is stopping: write what changed, drop what is still coming, and fail the surveys left open. */
    void close() {
        closed = true;
        store.saveAll();
        savePending();
        for (Job job : jobs) job.future.cancel(false);
        jobs.clear();
        queue.clear();
    }

    private static final class Job {
        final LongOpenHashSet remaining = new LongOpenHashSet();
        final LongOpenHashSet shards = new LongOpenHashSet();
        final int[] counts = new int[Outcome.values().length];
        final CompletableFuture<SurveyReport> future = new CompletableFuture<>();
        final long start = System.nanoTime();
        int chunks;

        void count(Outcome outcome) {
            counts[outcome.ordinal()]++;
        }
    }
}
