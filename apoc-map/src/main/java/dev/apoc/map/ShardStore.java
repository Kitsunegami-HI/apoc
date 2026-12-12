package dev.apoc.map;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongCollection;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * One dimension's shards on the server. Main thread only.
 *
 * <ul>
 *     <li><b>Files</b>: one per shard, {@code <dimension folder>/data/apoc_map/terrain/<x>.<z>.shard}: a mark, the
 *     format, the version, then every level of detail in {@link TileCodec}'s format, each behind its length. A coarse
 *     level is read on its own, without decoding the finest.</li>
 *     <li><b>Index</b>: which shards exist and their versions, read from the files' headers when the store opens. A shard
 *     nobody surveyed is known absent without touching the disk, and "unchanged" is answered without loading anything.
 *     </li>
 *     <li><b>Memory</b>: at most {@link #MAX_RESIDENT} shards whole (a changed one is written before it goes), plus a
 *     cache of encoded levels up to {@link #MAX_CACHED_BYTES}.</li>
 *     <li><b>Older files</b> ({@link #LEGACY_FILE_FORMAT}, a sample every 4 blocks) are converted when the store opens:
 *     each old sample stands for the four new ones it covers, and the shard's surveyed chunks are surveyed again
 *     ({@link #takeResurvey}) for the full detail.</li>
 * </ul>
 */
final class ShardStore {
    private static final Logger LOG = LogUtils.getLogger();
    /** 'APMS': apoc-map shard. */
    private static final int MAGIC = 0x41504D53;
    static final int FILE_FORMAT = 3;
    /** Files of apoc-map 0.1: four levels from a sample every 4 blocks. Converted when the store opens. */
    static final int LEGACY_FILE_FORMAT = 2;
    /** A whole shard takes 256 KB at the finest level. */
    static final int MAX_RESIDENT = 64;
    static final long MAX_CACHED_BYTES = 16L << 20;
    private static final String SUFFIX = ".shard";

    private final Path dir;
    private final Long2LongOpenHashMap versions = new Long2LongOpenHashMap();
    private final Long2ObjectLinkedOpenHashMap<TerrainShard> resident = new Long2ObjectLinkedOpenHashMap<>();
    private final LinkedHashMap<Cached, byte[]> cache = new LinkedHashMap<>(64, 0.75f, true);
    private long cachedBytes;
    private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
    /** Chunks of converted shards, to be surveyed again for the finer samples. */
    private final it.unimi.dsi.fastutil.longs.LongArrayList resurvey = new it.unimi.dsi.fastutil.longs.LongArrayList();

    private record Cached(long pos, int lod, long version) {}

    ShardStore(Path dir) {
        this.dir = dir;
        index();
    }

    Path dir() {
        return dir;
    }

    /** Reads every shard file's header once: which shards exist, and their versions. Converts files of the old format. */
    private void index() {
        if (!Files.isDirectory(dir)) return;
        loadResurvey();
        List<ShardPos> legacy = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*" + SUFFIX)) {
            for (Path file : files) {
                ShardPos pos = parse(file.getFileName().toString());
                if (pos == null) continue;
                try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
                    int format = in.readInt() == MAGIC ? in.readInt() : -1;
                    if (format == LEGACY_FILE_FORMAT) legacy.add(pos);
                    else if (format == FILE_FORMAT) known(pos, in.readLong());
                    else throw new IOException("not a terrain shard of format " + FILE_FORMAT);
                } catch (IOException e) {
                    setAside(file, e);
                }
            }
        } catch (IOException e) {
            LOG.error("apoc-map: could not list the terrain shards in {}", dir, e);
        }
        if (!legacy.isEmpty()) convert(legacy);
    }

    /**
     * Rewrites shards of the old format in the current one, each old sample standing for the 2 × 2 new samples it covers,
     * and keeps their surveyed chunks to be surveyed again. Once, the first time the store opens after the update. In
     * batches of {@link #CONVERT_BATCH}, each read and encoded in parallel (a shard on its own: its own file, immutable
     * tiles), so no more than a batch is held at once (some 600 KB a shard). A batch's chunks to survey again are added
     * to {@code resurvey.bin} before any of its old files is replaced, so a stop between the two loses nothing; a shard
     * whose new file cannot be written keeps its old file, to be converted next time.
     */
    private void convert(List<ShardPos> legacy) {
        long start = System.nanoTime();
        int read = 0, written = 0, chunks = 0;
        for (int from = 0; from < legacy.size(); from += CONVERT_BATCH) {
            List<Converted> done = legacy.subList(from, Math.min(legacy.size(), from + CONVERT_BATCH)).parallelStream().map(this::readLegacy).toList();
            it.unimi.dsi.fastutil.longs.LongArrayList batchChunks = new it.unimi.dsi.fastutil.longs.LongArrayList();
            List<TerrainShard> batch = new ArrayList<>();
            for (Converted c : done) {
                if (c.shard == null) {
                    // Not readable as an old shard: set aside, as any broken file.
                    forget(c.pos, file(c.pos), c.error);
                    continue;
                }
                batch.add(c.shard);
                batchChunks.addElements(batchChunks.size(), c.chunks);
            }
            if (!appendResurvey(batchChunks)) {
                LOG.warn("apoc-map: {} terrain shards of the old format in {} are left as they are and converted next time", legacy.size() - from, dir);
                break;
            }
            resurvey.addAll(batchChunks);
            List<TerrainShard> ok = batch.parallelStream().filter(this::write).toList();
            for (TerrainShard shard : ok) known(shard.pos(), shard.version());
            read += batch.size();
            written += ok.size();
            chunks += batchChunks.size();
        }
        LOG.info("apoc-map: converted {} of {} terrain shards in {} to the finer format in {} ms; their {} chunks are surveyed again",
                written, read, dir, (System.nanoTime() - start) / 1_000_000, chunks);
    }

    /** Old shards converted at once; each takes some 600 KB while converted. */
    static final int CONVERT_BATCH = 64;

    private record Converted(ShardPos pos, @Nullable TerrainShard shard, long[] chunks, @Nullable Exception error) {}

    /** An old shard read, made a shard of the current format and encoded at every level (any thread: nothing shared). */
    private Converted readLegacy(ShardPos pos) {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(file(pos)))) {
            in.readInt();
            in.readInt();
            long version = in.readLong();
            TerrainTile finest = TileCodec.decodeLegacyFinest(pos, blob(in));
            if (finest.version() != version) throw new IOException("the finest level does not match the header");
            TerrainShard shard = new TerrainShard(finest, new byte[0][]);
            for (int lod = 0; lod < TerrainTile.LEVELS; lod++) shard.encoded(lod);
            it.unimi.dsi.fastutil.longs.LongArrayList chunks = new it.unimi.dsi.fastutil.longs.LongArrayList();
            for (int z = 0; z < ShardPos.SIZE_CHUNKS; z++) {
                for (int x = 0; x < ShardPos.SIZE_CHUNKS; x++) {
                    if (finest.surveyed(x, z)) chunks.add(net.minecraft.world.level.ChunkPos.asLong(pos.minChunkX() + x, pos.minChunkZ() + z));
                }
            }
            return new Converted(pos, shard, chunks.toLongArray(), null);
        } catch (IOException | RuntimeException e) {
            return new Converted(pos, null, new long[0], e);
        }
    }

    private Path resurveyFile() {
        return dir.resolve("resurvey.bin");
    }

    /** Adds chunks to survey again to {@code resurvey.bin} (a long each, to its end); false if that could not be done (logged). */
    private boolean appendResurvey(it.unimi.dsi.fastutil.longs.LongList chunks) {
        Path file = resurveyFile();
        try {
            Files.createDirectories(dir);
            try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(file,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)))) {
                for (int i = 0; i < chunks.size(); i++) out.writeLong(chunks.getLong(i));
            }
            return true;
        } catch (IOException e) {
            LOG.error("apoc-map: could not keep the chunks to survey again in {}", file, e);
            return false;
        }
    }

    /** The chunks written down by an earlier conversion and not yet kept as waiting ({@link #savePending}). */
    private void loadResurvey() {
        Path file = resurveyFile();
        if (!Files.isRegularFile(file)) return;
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file)))) {
            // A stop while appending may leave part of a long at the end: whole ones only.
            long n = Files.size(file) / Long.BYTES;
            for (long i = 0; i < n; i++) resurvey.add(in.readLong());
        } catch (IOException e) {
            LOG.warn("apoc-map: the chunks to survey again could not be read from {}: {}", file, e.toString());
        }
    }

    /**
     * The chunks of shards converted from the old format, to be surveyed again for the finer samples; the list stays
     * written down until the chunks waiting to be surveyed are next kept ({@link #savePending}).
     */
    long[] takeResurvey() {
        long[] chunks = resurvey.toLongArray();
        resurvey.clear();
        return chunks;
    }

    @Nullable
    private static ShardPos parse(String name) {
        String[] parts = name.substring(0, name.length() - SUFFIX.length()).split("\\.");
        if (parts.length != 2) return null;
        try {
            return new ShardPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void known(ShardPos pos, long version) {
        versions.put(pos.asLong(), version);
        minX = Math.min(minX, pos.x());
        minZ = Math.min(minZ, pos.z());
        maxX = Math.max(maxX, pos.x());
        maxZ = Math.max(maxZ, pos.z());
    }

    /** Whether anything has been surveyed in a shard. */
    boolean has(ShardPos pos) {
        return versions.containsKey(pos.asLong());
    }

    OptionalLong version(ShardPos pos) {
        long key = pos.asLong();
        return versions.containsKey(key) ? OptionalLong.of(versions.get(key)) : OptionalLong.empty();
    }

    /** Whether a shard lies within {@code margin} shards of the area holding every surveyed one. */
    boolean near(ShardPos pos, int margin) {
        return !versions.isEmpty() && pos.x() >= minX - margin && pos.x() <= maxX + margin && pos.z() >= minZ - margin && pos.z() <= maxZ + margin;
    }

    int size() {
        return versions.size();
    }

    /** The shard, from memory or its file; a new empty one if {@code create}, otherwise null when there is none. */
    @Nullable
    TerrainShard get(ShardPos pos, boolean create) {
        long key = pos.asLong();
        TerrainShard shard = resident.getAndMoveToLast(key);
        if (shard != null) return shard;
        if (versions.containsKey(key)) shard = load(pos);
        if (shard == null) {
            if (!create) return null;
            shard = new TerrainShard(pos);
        }
        resident.putAndMoveToLast(key, shard);
        while (resident.size() > MAX_RESIDENT) {
            TerrainShard eldest = resident.removeFirst();
            if (eldest.dirty()) write(eldest);
        }
        return shard;
    }

    /** Writes a surveyed chunk into its shard (making the shard if needed). Returns whether anything changed. */
    boolean apply(ChunkSample sample) {
        TerrainShard shard = get(ShardPos.ofChunk(sample.chunkX(), sample.chunkZ()), true);
        boolean changed = shard.apply(sample);
        if (changed) known(shard.pos(), shard.version());
        return changed;
    }

    /**
     * A level's encoded bytes at the current version, from the resident shard, the cache or the file (that level
     * alone); null if the shard does not exist or cannot be read.
     */
    @Nullable
    byte[] encoded(ShardPos pos, int lod) {
        long key = pos.asLong();
        TerrainShard shard = resident.get(key);
        if (shard != null) return shard.encoded(lod);
        if (!versions.containsKey(key)) return null;
        Cached c = new Cached(key, lod, versions.get(key));
        byte[] bytes = cache.get(c);
        if (bytes != null) return bytes;
        bytes = readLevel(pos, lod);
        if (bytes != null) remember(c, bytes);
        return bytes;
    }

    /** The finest level's size as last encoded or stored, without encoding anything; 0 if unknown. */
    int storedSize(ShardPos pos) {
        long key = pos.asLong();
        TerrainShard shard = resident.get(key);
        byte[] known = shard != null ? shard.encodedIfKnown(0) : null;
        if (known != null) return known.length;
        byte[] cached = versions.containsKey(key) ? cache.get(new Cached(key, 0, versions.get(key))) : null;
        return cached == null ? 0 : cached.length;
    }

    private void remember(Cached c, byte[] bytes) {
        if (bytes.length > MAX_CACHED_BYTES / 8) return;
        cache.put(c, bytes);
        cachedBytes += bytes.length;
        for (var it = cache.entrySet().iterator(); cachedBytes > MAX_CACHED_BYTES && it.hasNext(); ) {
            Map.Entry<Cached, byte[]> eldest = it.next();
            cachedBytes -= eldest.getValue().length;
            it.remove();
        }
    }

    /** Writes every changed shard. */
    void saveAll() {
        for (TerrainShard shard : resident.values()) if (shard.dirty()) write(shard);
    }

    List<TerrainShard> resident() {
        return new ArrayList<>(resident.values());
    }

    Path file(ShardPos pos) {
        return dir.resolve(pos.x() + "." + pos.z() + SUFFIX);
    }

    @Nullable
    private TerrainShard load(ShardPos pos) {
        Path file = file(pos);
        try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
            long version = header(in);
            byte[][] levels = new byte[TerrainTile.LEVELS][];
            for (int lod = 0; lod < TerrainTile.LEVELS; lod++) levels[lod] = blob(in);
            TerrainTile finest = TileCodec.decode(pos, levels[0]);
            if (finest.version() != version || finest.lod() != 0) throw new IOException("the finest level does not match the header");
            return new TerrainShard(finest, levels);
        } catch (IOException | RuntimeException e) {
            forget(pos, file, e);
            return null;
        }
    }

    @Nullable
    private byte[] readLevel(ShardPos pos, int lod) {
        Path file = file(pos);
        try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
            header(in);
            for (int l = 0; l < lod; l++) skipBlob(in);
            return blob(in);
        } catch (IOException | RuntimeException e) {
            forget(pos, file, e);
            return null;
        }
    }

    private static long header(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC || in.readInt() != FILE_FORMAT) throw new IOException("not a terrain shard of format " + FILE_FORMAT);
        return in.readLong();
    }

    private static byte[] blob(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MapPayloads.MAX_TILE_BYTES) throw new IOException("a level of " + length + " bytes");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }

    private static void skipBlob(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MapPayloads.MAX_TILE_BYTES) throw new IOException("a level of " + length + " bytes");
        in.skipNBytes(length);
    }

    /** A file that does not read: set aside, and the shard counts as never surveyed (it will be surveyed again). */
    private void forget(ShardPos pos, Path file, Exception e) {
        versions.remove(pos.asLong());
        setAside(file, e);
    }

    private static void setAside(Path file, Exception e) {
        LOG.warn("apoc-map: terrain shard {} could not be read ({}); it will be surveyed again", file, e.toString());
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // Left in place; the next write replaces it.
        }
    }

    /** Writes a shard's file (all levels); false if it could not be written (logged). */
    private boolean write(TerrainShard shard) {
        Path file = file(shard.pos());
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(16 * 1024);
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                out.writeInt(MAGIC);
                out.writeInt(FILE_FORMAT);
                out.writeLong(shard.version());
                for (int lod = 0; lod < TerrainTile.LEVELS; lod++) {
                    byte[] level = shard.encoded(lod);
                    out.writeInt(level.length);
                    out.write(level);
                }
            }
            Files.createDirectories(dir);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, bytes.toByteArray());
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            shard.clean();
            return true;
        } catch (IOException e) {
            LOG.error("apoc-map: could not write terrain shard {}", file, e);
            return false;
        }
    }

    // --- chunks waiting to be surveyed, kept across restarts

    private Path pendingFile() {
        return dir.resolve("pending.bin");
    }

    /** Keeps the chunks still to be surveyed (a stop between a chunk's save and its survey must not lose it). */
    void savePending(LongCollection chunks) {
        Path file = pendingFile();
        try {
            if (chunks.isEmpty()) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(dir);
                try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(file))) {
                    out.writeInt(chunks.size());
                    for (long chunk : chunks) out.writeLong(chunk);
                }
            }
            // The chunks a conversion left to survey again are among these now (or surveyed already).
            Files.deleteIfExists(resurveyFile());
        } catch (IOException e) {
            LOG.error("apoc-map: could not keep the chunks waiting to be surveyed in {}", file, e);
        }
    }

    /** The chunks kept by {@link #savePending}, once; the file is gone afterwards. */
    long[] takePending() {
        Path file = pendingFile();
        if (!Files.isRegularFile(file)) return new long[0];
        try (InputStream raw = Files.newInputStream(file); DataInputStream in = new DataInputStream(raw)) {
            int n = in.readInt();
            if (n < 0 || n > 1 << 24) throw new IOException(n + " chunks");
            long[] chunks = new long[n];
            for (int i = 0; i < n; i++) chunks[i] = in.readLong();
            return chunks;
        } catch (IOException e) {
            LOG.warn("apoc-map: the chunks waiting to be surveyed could not be read from {}: {}", file, e.toString());
            return new long[0];
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // Read again next time; surveying a chunk twice does no harm.
            }
        }
    }
}
