package dev.apoc.map;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * One dimension's shards on the server: in memory while used, each in its own file
 * ({@code <dimension folder>/data/apoc_map/terrain/<x>.<z>.shard}, {@link TileCodec}'s format behind a 4-byte mark).
 * Main thread only. Keeps at most {@link #MAX_RESIDENT} shards in memory, writing a changed one out before letting it go;
 * the rest are written when the level saves.
 */
final class ShardStore {
    private static final Logger LOG = LogUtils.getLogger();
    /** 'APMS': apoc-map shard. */
    private static final int MAGIC = 0x41504D53;
    static final int MAX_RESIDENT = 128;

    private final Path dir;
    private final Long2ObjectLinkedOpenHashMap<TerrainShard> resident = new Long2ObjectLinkedOpenHashMap<>();
    /** Shards known to have no file and nothing in memory: asked for often (empty map areas), checked on disk once. */
    private final LongOpenHashSet absent = new LongOpenHashSet();

    ShardStore(Path dir) {
        this.dir = dir;
    }

    Path dir() {
        return dir;
    }

    /** The shard, from memory or its file; a new empty one if {@code create}, otherwise null when there is none. */
    @Nullable
    TerrainShard get(ShardPos pos, boolean create) {
        long key = pos.asLong();
        TerrainShard shard = resident.getAndMoveToLast(key);
        if (shard != null) return shard;
        if (!absent.contains(key)) shard = load(pos);
        if (shard == null) {
            if (!create) {
                absent.add(key);
                return null;
            }
            shard = new TerrainShard(pos);
        }
        absent.remove(key);
        resident.putAndMoveToLast(key, shard);
        while (resident.size() > MAX_RESIDENT) {
            TerrainShard eldest = resident.removeFirst();
            if (eldest.dirty()) write(eldest);
        }
        return shard;
    }

    /** Writes every changed shard. */
    void saveAll() {
        for (TerrainShard shard : resident.values()) if (shard.dirty()) write(shard);
    }

    List<TerrainShard> resident() {
        return new ArrayList<>(resident.values());
    }

    Path file(ShardPos pos) {
        return dir.resolve(pos.x() + "." + pos.z() + ".shard");
    }

    @Nullable
    private TerrainShard load(ShardPos pos) {
        Path file = file(pos);
        if (!Files.isRegularFile(file)) return null;
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length < 4 || ByteBuffer.wrap(bytes).getInt() != MAGIC) throw new IOException("not a terrain shard");
            return new TerrainShard(TileCodec.decode(pos, Arrays.copyOfRange(bytes, 4, bytes.length)));
        } catch (IOException | RuntimeException e) {
            // A broken file is surveyed again rather than stopping anything; keep it aside for a look.
            LOG.warn("apoc-map: terrain shard {} could not be read ({}); it will be surveyed again", file, e.toString());
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // Left in place; the next write replaces it.
            }
            return null;
        }
    }

    private void write(TerrainShard shard) {
        Path file = file(shard.pos());
        byte[] body = shard.encoded(0);
        try {
            Files.createDirectories(dir);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, ByteBuffer.allocate(4 + body.length).putInt(MAGIC).put(body).array());
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            shard.clean();
        } catch (IOException e) {
            LOG.error("apoc-map: could not write terrain shard {}", file, e);
        }
    }
}
