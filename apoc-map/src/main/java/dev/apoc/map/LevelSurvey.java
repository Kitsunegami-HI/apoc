package dev.apoc.map;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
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
 * chunk that was never generated, or is still part-way, is left alone: the survey never generates anything.
 */
final class LevelSurvey {
    private static final Logger LOG = LogUtils.getLogger();
    /** Saved chunks being read at once, per dimension. */
    private static final int MAX_IN_FLIGHT = 32;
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
    private volatile boolean closed;

    LevelSurvey(ServerLevel level) {
        this.level = level;
        this.store = new ShardStore(DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT))
                .resolve("data").resolve(ApocMap.MODID).resolve("terrain"));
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

    int pending() {
        return queue.size() + inFlight.size();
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
                ChunkSample sample = ChunkSampler.sample(ChunkColumns.of(loaded), level);
                finish(key, Outcome.LOADED, sample);
            } else if (inFlight.contains(key)) {
                // Already being read: its result answers this request too.
                queue.removeFirstLong();
            } else if (inFlight.size() < MAX_IN_FLIGHT) {
                queue.removeFirstLong();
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
        if (sample != null) store.get(ShardPos.ofChunk(sample.chunkX(), sample.chunkZ()), true).apply(sample);
        for (Job job : jobs) {
            if (job.remaining.remove(key)) job.count(outcome);
        }
    }

    private void completeJobs() {
        jobs.removeIf(job -> {
            if (!job.remaining.isEmpty()) return false;
            int shards = 0;
            long bytes = 0;
            for (long s : job.shards) {
                TerrainShard shard = store.get(ShardPos.fromLong(s), false);
                if (shard == null) continue;
                shards++;
                bytes += shard.encoded(0).length;
            }
            job.future.complete(new SurveyReport(job.chunks, job.counts[0], job.counts[1], job.counts[2], job.counts[3],
                    job.counts[4], job.counts[5], System.nanoTime() - job.start, shards, bytes));
            return true;
        });
    }

    /** The server is stopping: write what changed, drop what is still coming, and fail the surveys left open. */
    void close() {
        closed = true;
        store.saveAll();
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
