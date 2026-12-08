package dev.apoc.map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.MapPayloads.Reply;
import dev.apoc.map.MapPayloads.RequestTiles;
import dev.apoc.map.MapPayloads.TileReply;
import dev.apoc.map.MapPayloads.Want;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TerrainDataTest {
    /** A chunk sample of rolling ground, with water in one corner. */
    private static ChunkSample chunk(int chunkX, int chunkZ, int base) {
        int n = ChunkSample.PER_SIDE * ChunkSample.PER_SIDE;
        short[] h = new short[n];
        byte[] c = new byte[n], d = new byte[n];
        for (int i = 0; i < n; i++) {
            h[i] = (short) (base + i % 4 + chunkX);
            c[i] = (byte) (i == 0 ? MapColor.WATER.id : MapColor.GRASS.id);
            d[i] = (byte) (i == 0 ? 5 : 0);
        }
        return new ChunkSample(chunkX, chunkZ, h, c, d);
    }

    private static TerrainShard surveyedShard(ShardPos pos, int chunks, long seed) {
        TerrainShard shard = new TerrainShard(pos);
        Random random = new Random(seed);
        for (int i = 0; i < chunks; i++) {
            shard.apply(chunk(pos.minChunkX() + random.nextInt(32), pos.minChunkZ() + random.nextInt(32), 60 + random.nextInt(20)));
        }
        return shard;
    }

    @Test
    void shardPositionsFollowBlocksAndChunks() {
        assertEquals(new ShardPos(0, 0), ShardPos.ofBlock(0, 511));
        assertEquals(new ShardPos(-1, 1), ShardPos.ofBlock(-1, 512));
        assertEquals(new ShardPos(-1, -1), ShardPos.ofChunk(-32, -1));
        assertEquals(new ShardPos(3, -7), ShardPos.fromLong(new ShardPos(3, -7).asLong()));
        assertEquals(-512, new ShardPos(-1, 0).minBlockX());
    }

    @Test
    void aShardTakesChunksAndMovesItsVersionOnlyOnChange() {
        ShardPos pos = new ShardPos(-1, 2);
        TerrainShard shard = new TerrainShard(pos);
        long v0 = shard.version();
        assertFalse(shard.surveyed(-32, 64));
        assertNull(shard.sampleAt(-512, 1024));
        ChunkSample s = chunk(-32, 64, 70);
        assertTrue(shard.apply(s));
        long v1 = shard.version();
        assertNotEquals(v0, v1);
        assertTrue(shard.dirty());
        assertTrue(shard.surveyed(-32, 64));
        assertFalse(shard.surveyed(-31, 64));
        TerrainSample first = shard.sampleAt(-512, 1024);
        assertEquals(new TerrainSample(70 - 32, MapColor.WATER.id, 5), first);
        // The sample 4 blocks east is the second of the chunk's row.
        assertEquals(70 - 32 + 1, shard.sampleAt(-508, 1024).height());
        byte[] encoded = shard.encoded(0);
        assertSame(encoded, shard.encoded(0), "encoded bytes are kept while nothing changes");
        assertFalse(shard.apply(s), "the same samples again change nothing");
        assertEquals(v1, shard.version());
        assertTrue(shard.apply(chunk(-32, 64, 71)));
        assertNotEquals(v1, shard.version());
        assertThrows(IllegalArgumentException.class, () -> shard.apply(chunk(0, 64, 70)));
    }

    @Test
    void tilesSurviveTheCodecAtEveryLevel() throws IOException {
        TerrainShard shard = surveyedShard(new ShardPos(5, -3), 300, 1);
        for (int lod = 0; lod < TerrainTile.LEVELS; lod++) {
            TerrainTile tile = shard.tile(lod);
            byte[] bytes = TileCodec.encode(tile);
            assertEquals(tile, TileCodec.decode(tile.pos(), bytes), "level " + lod);
            assertArrayEquals(bytes, shard.encoded(lod));
        }
        // Rolling ground compresses: the finest tile of a fully surveyed shard stays far below its raw 64 KiB.
        TerrainShard full = new TerrainShard(new ShardPos(0, 0));
        for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) full.apply(chunk(x, z, 64 + (x + z) / 4));
        assertEquals(1024, full.tile(0).surveyedChunks());
        int size = full.encoded(0).length;
        assertTrue(size < 16 * 1024, "a full rolling shard takes " + size + " bytes");
    }

    @Test
    void theCodecRefusesWhatIsNotATile() {
        ShardPos pos = new ShardPos(0, 0);
        byte[] good = TileCodec.encode(new TerrainShard(pos).tile(1));
        assertThrows(IOException.class, () -> TileCodec.decode(pos, Arrays.copyOf(good, good.length / 2)));
        assertThrows(IOException.class, () -> TileCodec.decode(pos, new byte[] {1, 2, 3, 4}));
        assertThrows(IOException.class, () -> TileCodec.decode(pos, new byte[0]));
    }

    @Test
    void coarserLevelsAverageHeightsAndVoteColours() {
        TerrainShard shard = new TerrainShard(new ShardPos(0, 0));
        int n = ChunkSample.PER_SIDE * ChunkSample.PER_SIDE;
        short[] h = new short[n];
        byte[] c = new byte[n], d = new byte[n];
        // The first 2 × 2 block of samples: heights 60, 62, 64, 66; three stone, one grass.
        int[] at = {0, 1, 4, 5};
        for (int k = 0; k < 4; k++) {
            h[at[k]] = (short) (60 + 2 * k);
            c[at[k]] = (byte) (k == 3 ? MapColor.GRASS.id : MapColor.STONE.id);
            d[at[k]] = (byte) (k == 0 ? 4 : 0);
        }
        shard.apply(new ChunkSample(0, 0, h, c, d));
        TerrainTile one = shard.tile(1);
        assertEquals(63, one.height(0, 0));
        assertEquals(MapColor.STONE.id, one.colour(0, 0));
        assertEquals(1, one.depth(0, 0));
        assertEquals(64, one.side());
        assertEquals(8, one.step());
        // Chunk 1,0 was never surveyed: its samples stay unknown all the way up.
        assertFalse(shard.tile(1).known(2, 0));
        assertFalse(shard.tile(3).known(1, 0));
        assertTrue(shard.tile(3).known(0, 0), "a 32-block sample with any surveyed part is known");
    }

    @Test
    void shardsAreWrittenAndReadBack(@TempDir Path dir) throws IOException {
        ShardStore store = new ShardStore(dir);
        ShardPos pos = new ShardPos(-2, 7);
        assertNull(store.get(pos, false));
        assertFalse(store.has(pos));
        assertTrue(store.apply(chunk(pos.minChunkX() + 3, pos.minChunkZ() + 4, 80)));
        TerrainShard shard = store.get(pos, false);
        assertEquals(shard.version(), store.version(pos).getAsLong(), "the index follows a change at once");
        store.saveAll();
        assertFalse(shard.dirty());
        assertTrue(Files.isRegularFile(store.file(pos)));

        // Opened again: the index knows the shard and its version from the file's header, without loading it.
        ShardStore reopened = new ShardStore(dir);
        assertTrue(reopened.has(pos));
        assertEquals(shard.version(), reopened.version(pos).getAsLong());
        assertTrue(reopened.resident().isEmpty(), "opening loaded a shard");
        assertFalse(reopened.has(new ShardPos(0, 0)));
        assertTrue(reopened.near(new ShardPos(0, 7), 2) && !reopened.near(new ShardPos(30, 7), 2));
        // Each level reads from the file on its own, as it was encoded.
        for (int lod = 0; lod < TerrainTile.LEVELS; lod++) assertArrayEquals(shard.encoded(lod), reopened.encoded(pos, lod), "level " + lod);
        assertTrue(reopened.resident().isEmpty(), "reading a level loaded the shard");
        TerrainShard read = reopened.get(pos, false);
        assertNotNull(read);
        assertEquals(shard.version(), read.version());
        assertEquals(shard.tile(0), read.tile(0));

        // A broken file is set aside, and the shard counts as never surveyed.
        Files.write(store.file(pos), new byte[] {1, 2, 3});
        ShardStore broken = new ShardStore(dir);
        assertFalse(broken.has(pos));
        assertNull(broken.get(pos, false));
        assertTrue(Files.isRegularFile(dir.resolve(store.file(pos).getFileName() + ".broken")));
    }

    @Test
    void theStoreKeepsLittleInMemory(@TempDir Path dir) {
        ShardStore store = new ShardStore(dir);
        ShardPos first = new ShardPos(0, 0);
        store.apply(chunk(0, 0, 64));
        for (int i = 1; i <= ShardStore.MAX_RESIDENT; i++) store.get(new ShardPos(i, 0), true);
        assertEquals(ShardStore.MAX_RESIDENT, store.resident().size());
        assertTrue(Files.isRegularFile(store.file(first)), "a changed shard is written before it leaves memory");
        assertTrue(store.get(first, false).surveyed(0, 0));
    }

    @Test
    void repliesSendOnlyWhatChanged(@TempDir Path dir) throws IOException {
        var dim = Level.OVERWORLD;
        ShardPos pos = new ShardPos(1, 1);
        ShardStore store = new ShardStore(dir);
        assertEquals(Reply.EMPTY, TerrainServer.answer(dim, store, pos, 0, 0).reply());
        for (int i = 0; i < 20; i++) store.apply(chunk(pos.minChunkX() + i, pos.minChunkZ() + i, 70));
        store.saveAll();
        ShardStore reopened = new ShardStore(dir);
        TerrainShard shard = store.get(pos, false);
        TileReply data = TerrainServer.answer(dim, reopened, pos, 2, 0);
        assertEquals(Reply.DATA, data.reply());
        assertEquals(shard.tile(2), TileCodec.decode(pos, data.data()));
        TileReply same = TerrainServer.answer(dim, reopened, pos, 2, shard.version());
        assertEquals(Reply.UNCHANGED, same.reply());
        assertEquals(0, same.data().length);
        assertTrue(reopened.resident().isEmpty(), "answering loaded the shard");
    }

    @Test
    void aFullOutboxDropsTheOldestAsk() {
        java.util.LinkedHashMap<Integer, Long> box = new java.util.LinkedHashMap<>();
        for (int i = 0; i < TerrainServer.MAX_WAITING; i++) TerrainServer.enqueue(box, i, 0);
        TerrainServer.enqueue(box, 0, 5);
        assertEquals(TerrainServer.MAX_WAITING, box.size());
        assertEquals(1, box.keySet().iterator().next(), "asking again moves an ask to the back");
        TerrainServer.enqueue(box, -1, 0);
        assertEquals(TerrainServer.MAX_WAITING, box.size());
        assertFalse(box.containsKey(1), "the oldest ask was not dropped");
        assertTrue(box.containsKey(-1) && box.get(0) == 5);
    }

    @Test
    void chunksWaitingToBeSurveyedSurviveARestart(@TempDir Path dir) {
        ShardStore store = new ShardStore(dir);
        assertEquals(0, store.takePending().length);
        store.savePending(new it.unimi.dsi.fastutil.longs.LongArrayList(new long[] {7L, -3L, 1L << 40}));
        long[] back = new ShardStore(dir).takePending();
        Arrays.sort(back);
        assertArrayEquals(new long[] {-3L, 7L, 1L << 40}, back);
        assertEquals(0, store.takePending().length, "taken once");
        store.savePending(new it.unimi.dsi.fastutil.longs.LongArrayList());
        assertFalse(Files.exists(dir.resolve("pending.bin")));
    }

    @Test
    void payloadsSurviveTheWire() {
        List<Want> wants = new ArrayList<>();
        for (int i = 0; i < MapPayloads.MAX_WANTS; i++) wants.add(new Want(new ShardPos(i, -i), i % TerrainTile.LEVELS, i * 31L));
        RequestTiles request = new RequestTiles(Level.NETHER, wants);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        RequestTiles.STREAM_CODEC.encode(buf, request);
        assertEquals(request, RequestTiles.STREAM_CODEC.decode(buf));

        wants.add(new Want(new ShardPos(0, 0), 0, 0));
        FriendlyByteBuf tooMany = new FriendlyByteBuf(Unpooled.buffer());
        RequestTiles.STREAM_CODEC.encode(tooMany, new RequestTiles(Level.OVERWORLD, wants));
        assertThrows(IllegalArgumentException.class, () -> RequestTiles.STREAM_CODEC.decode(tooMany));

        TileReply reply = new TileReply(Level.OVERWORLD, new ShardPos(-4, 9), 3, Reply.DATA, 99, new byte[] {7, 8, 9});
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        TileReply.STREAM_CODEC.encode(out, reply);
        TileReply back = TileReply.STREAM_CODEC.decode(out);
        assertEquals(reply.pos(), back.pos());
        assertEquals(reply.reply(), back.reply());
        assertEquals(reply.version(), back.version());
        assertArrayEquals(reply.data(), back.data());
    }
}
