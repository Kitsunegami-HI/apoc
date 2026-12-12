package dev.apoc.map.client;

import com.mojang.logging.LogUtils;
import dev.apoc.map.ApocMap;
import dev.apoc.map.MapPayloads;
import dev.apoc.map.MapPayloads.RequestTiles;
import dev.apoc.map.MapPayloads.TileReply;
import dev.apoc.map.MapPayloads.Want;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainLayer;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.TileCodec;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * The client's copy of the terrain summary: the tiles it has asked for, surveyed ({@link #tile}) and estimated
 * ({@link #estimate}), kept in memory (least recently used go first past {@link #MAX_BYTES}) until the player leaves the
 * server. Asking is lazy: {@link #tile} returns what is here and, if that is nothing or has not been checked for
 * {@link #RECHECK_MILLIS}, asks the server, which sends the tile only if it changed. Asks are gathered and sent once a
 * tick. Main thread only.
 *
 * <p>For a mod's own renderers (the 3D chart, the terrain below the ark) as well as the map widget.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
public final class TerrainClient {
    private static final Logger LOG = LogUtils.getLogger();
    /** How long a tile counts as current before the next use asks the server again. */
    public static final long RECHECK_MILLIS = 30_000;
    /**
     * An unanswered ask is given up after this long and may be made again. The server drops asks it will not answer
     * now (too many, or too busy) without a reply, so this is also how long a dropped ask takes to be made again.
     */
    static final long ASK_TIMEOUT_MILLIS = 10_000;
    /**
     * Asks this client may have unanswered at once, per layer; past it, {@link #tile} waits for answers before asking
     * more. Estimated tiles are worked out before they are answered, so they wait apart and do not hold up the others.
     */
    static final int MAX_ASKING = 192;
    /** Memory the cached tiles may take. */
    static final long MAX_BYTES = 48L << 20;

    /** One tile: which dimension's summary, which shard, which level of detail, surveyed or estimated. */
    public record Key(ResourceKey<Level> dimension, ShardPos pos, int lod, TerrainLayer layer) {
        /** A surveyed tile. */
        public Key(ResourceKey<Level> dimension, ShardPos pos, int lod) {
            this(dimension, pos, lod, TerrainLayer.SURVEYED);
        }
    }

    /** Where a tile stands on this client. */
    public enum Status {
        /** Not asked for yet. */
        UNKNOWN,
        /** Asked for, no answer yet. */
        WAITING,
        /** Here ({@link #tile}). */
        PRESENT,
        /** Nothing has been surveyed in that shard. */
        EMPTY,
        /** The server will not send it to this player. */
        DENIED
    }

    private static final class Entry {
        Status status = Status.UNKNOWN;
        @Nullable TerrainTile tile;
        long checkedAt = Long.MIN_VALUE / 2, askedAt = Long.MIN_VALUE / 2;
        boolean asking;

        long bytes() {
            return tile == null ? 64 : 64 + (long) tile.side() * tile.side() * 4;
        }
    }

    private static final LinkedHashMap<Key, Entry> ENTRIES = new LinkedHashMap<>(256, 0.75f, true);
    private static final Map<ResourceKey<Level>, LinkedHashSet<Key>> TO_ASK = new HashMap<>();
    private static final List<Consumer<Key>> LISTENERS = new CopyOnWriteArrayList<>();
    private static long bytes;
    /** Asks unanswered, per layer. */
    private static final int[] ASKING = new int[TerrainLayer.values().length];

    private TerrainClient() {}

    /** The tile if this client has it (asking for it, or for a fresher one, as needed); null while there is none. */
    @Nullable
    public static TerrainTile tile(ResourceKey<Level> dimension, ShardPos pos, int lod) {
        return get(new Key(dimension, pos, lod, TerrainLayer.SURVEYED));
    }

    /**
     * The estimated tile (land worked out from the world generator, for drawing beyond what is surveyed) if this client
     * has it, asking as {@link #tile} does; null while there is none, or for level of detail 0, which is not estimated.
     */
    @Nullable
    public static TerrainTile estimate(ResourceKey<Level> dimension, ShardPos pos, int lod) {
        return lod < ESTIMATED_FINEST ? null : get(new Key(dimension, pos, lod, TerrainLayer.ESTIMATED));
    }

    /** The finest level of detail estimated (the server's {@code TerrainEstimate.FINEST_LOD}). */
    public static final int ESTIMATED_FINEST = 1;

    @Nullable
    private static TerrainTile get(Key key) {
        Entry e = entry(key);
        long now = Util.getMillis();
        if (e.asking && now - e.askedAt > ASK_TIMEOUT_MILLIS) stopAsking(key, e);
        if (!e.asking && now - e.checkedAt > RECHECK_MILLIS && ASKING[key.layer().ordinal()] < MAX_ASKING) ask(key, e, now);
        return e.tile;
    }

    /** Asks this client has made and not had answered, both layers: zero once everything asked for is here. */
    public static int asking() {
        int n = 0;
        for (int a : ASKING) n += a;
        return n;
    }

    /** The tile if this client has it, without asking. */
    @Nullable
    public static TerrainTile cached(ResourceKey<Level> dimension, ShardPos pos, int lod) {
        Entry e = ENTRIES.get(new Key(dimension, pos, lod));
        return e == null ? null : e.tile;
    }

    public static Status status(ResourceKey<Level> dimension, ShardPos pos, int lod) {
        return status(new Key(dimension, pos, lod));
    }

    public static Status status(Key key) {
        Entry e = ENTRIES.get(key);
        if (e == null) return Status.UNKNOWN;
        return e.asking && e.tile == null ? Status.WAITING : e.status;
    }

    /** Makes every tile of a dimension count as out of date, so the next use asks again (e.g. when a map opens). */
    public static void refresh(ResourceKey<Level> dimension) {
        for (Map.Entry<Key, Entry> e : ENTRIES.entrySet()) {
            if (e.getKey().dimension().equals(dimension)) e.getValue().checkedAt = Long.MIN_VALUE / 2;
        }
    }

    /** Called (main thread) whenever a tile arrives or turns out empty or refused. */
    public static void addListener(Consumer<Key> listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Consumer<Key> listener) {
        LISTENERS.remove(listener);
    }

    private static void stopAsking(Key key, Entry e) {
        if (e.asking) {
            e.asking = false;
            ASKING[key.layer().ordinal()]--;
        }
    }

    private static void ask(Key key, Entry e, long now) {
        ASKING[key.layer().ordinal()]++;
        e.asking = true;
        e.askedAt = now;
        if (e.status == Status.UNKNOWN) e.status = Status.WAITING;
        TO_ASK.computeIfAbsent(key.dimension(), d -> new LinkedHashSet<>()).add(key);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (TO_ASK.isEmpty()) return;
        if (Minecraft.getInstance().getConnection() == null) {
            TO_ASK.clear();
            return;
        }
        for (Map.Entry<ResourceKey<Level>, LinkedHashSet<Key>> d : TO_ASK.entrySet()) {
            List<Want> wants = new ArrayList<>();
            for (Key key : d.getValue()) {
                Entry e = ENTRIES.get(key);
                long known = e != null && e.tile != null ? e.tile.version() : 0;
                wants.add(new Want(key.pos(), key.lod(), known, key.layer()));
                if (wants.size() == MapPayloads.MAX_WANTS) {
                    PacketDistributor.sendToServer(new RequestTiles(d.getKey(), wants));
                    wants = new ArrayList<>();
                }
            }
            if (!wants.isEmpty()) PacketDistributor.sendToServer(new RequestTiles(d.getKey(), wants));
        }
        TO_ASK.clear();
    }

    /** A reply from the server. */
    public static void receive(TileReply reply) {
        Key key = new Key(reply.dimension(), reply.pos(), reply.lod(), reply.layer());
        Entry e = entry(key);
        bytes -= e.bytes();
        stopAsking(key, e);
        e.checkedAt = Util.getMillis();
        switch (reply.reply()) {
            case DATA -> {
                try {
                    TerrainTile tile = TileCodec.decode(reply.pos(), reply.data());
                    if (tile.lod() != reply.lod()) throw new IOException("level of detail " + tile.lod() + " instead of " + reply.lod());
                    e.tile = tile;
                    e.status = Status.PRESENT;
                } catch (IOException | RuntimeException ex) {
                    LOG.warn("apoc-map: terrain tile {} could not be read: {}", key, ex.toString());
                    e.tile = null;
                    e.status = Status.UNKNOWN;
                }
            }
            case UNCHANGED -> {
                if (e.tile == null || e.tile.version() != reply.version()) e.checkedAt = Long.MIN_VALUE / 2;
            }
            case EMPTY -> {
                e.tile = null;
                e.status = Status.EMPTY;
            }
            case DENIED -> {
                e.tile = null;
                e.status = Status.DENIED;
            }
        }
        bytes += e.bytes();
        trim();
        for (Consumer<Key> l : LISTENERS) l.accept(key);
    }

    /** The entry of a tile, made (and counted) if there is none. */
    private static Entry entry(Key key) {
        Entry e = ENTRIES.get(key);
        if (e == null) {
            e = new Entry();
            ENTRIES.put(key, e);
            bytes += e.bytes();
        }
        return e;
    }

    private static void trim() {
        for (Iterator<Map.Entry<Key, Entry>> it = ENTRIES.entrySet().iterator(); bytes > MAX_BYTES && it.hasNext(); ) {
            Entry e = it.next().getValue();
            if (e.asking) continue;
            bytes -= e.bytes();
            it.remove();
        }
    }

    /** Forgets everything: leaving a server. */
    public static void clear() {
        ENTRIES.clear();
        TO_ASK.clear();
        bytes = 0;
        java.util.Arrays.fill(ASKING, 0);
        TileTextures.clear();
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
