package dev.apoc.map;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The terrain summary on the wire. The client asks for shards at a level of detail and of a {@link TerrainLayer} (surveyed
 * or estimated), saying which version it already has; the server answers each with the tile, "unchanged", "nothing
 * there" or "refused". Tiles travel in {@code TileCodec}'s compressed format. Nothing is pushed: a client asks again when
 * it wants to know.
 */
public final class MapPayloads {
    /** Shards one request may ask for. */
    public static final int MAX_WANTS = 64;
    /**
     * Asks the server takes from one player in a tick; the rest of that tick's are dropped unanswered. A client sends
     * no more than this a tick.
     */
    public static final int MAX_ASKS_PER_TICK = 128;
    /**
     * Shard coordinates beyond this either way are refused when read: past any world border (±30 million blocks is
     * under 60,000 shards), and far enough from overflowing a block coordinate (×512).
     */
    static final int MAX_SHARD = 1 << 17;
    /** The largest tile the client accepts: more than a finest tile can take even uncompressed (256 KB). */
    static final int MAX_TILE_BYTES = 1 << 19;

    private MapPayloads() {}

    /** One shard a client wants: {@code known} is the version it holds, 0 if none. */
    public record Want(ShardPos pos, int lod, long known, TerrainLayer layer) {
        /** A shard of the surveyed summary. */
        public Want(ShardPos pos, int lod, long known) {
            this(pos, lod, known, TerrainLayer.SURVEYED);
        }

        static void write(FriendlyByteBuf buf, Want w) {
            ShardPos.STREAM_CODEC.encode(buf, w.pos);
            buf.writeByte(w.lod);
            buf.writeLong(w.known);
            buf.writeEnum(w.layer);
        }

        static Want read(FriendlyByteBuf buf) {
            ShardPos pos = ShardPos.STREAM_CODEC.decode(buf);
            if (pos.x() > MAX_SHARD || pos.x() < -MAX_SHARD || pos.z() > MAX_SHARD || pos.z() < -MAX_SHARD) {
                throw new IllegalArgumentException("no shard " + pos.x() + "," + pos.z());
            }
            int lod = buf.readUnsignedByte();
            if (lod >= TerrainTile.LEVELS) throw new IllegalArgumentException("no level of detail " + lod);
            return new Want(pos, lod, buf.readLong(), buf.readEnum(TerrainLayer.class));
        }
    }

    public record RequestTiles(ResourceKey<Level> dimension, List<Want> wants) implements CustomPacketPayload {
        public static final Type<RequestTiles> TYPE = new Type<>(ApocMap.id("request_tiles"));
        public static final StreamCodec<FriendlyByteBuf, RequestTiles> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    buf.writeResourceKey(r.dimension);
                    buf.writeVarInt(r.wants.size());
                    for (Want w : r.wants) Want.write(buf, w);
                },
                buf -> {
                    ResourceKey<Level> dimension = buf.readResourceKey(Registries.DIMENSION);
                    int n = buf.readVarInt();
                    if (n < 0 || n > MAX_WANTS) throw new IllegalArgumentException("too many shards asked for: " + n);
                    List<Want> wants = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) wants.add(Want.read(buf));
                    return new RequestTiles(dimension, wants);
                });

        @Override
        public Type<RequestTiles> type() {
            return TYPE;
        }
    }

    public enum Reply {
        /** The tile follows. */
        DATA,
        /** The client's version is current. */
        UNCHANGED,
        /** Nothing there: nothing surveyed in this shard, or nothing to estimate (a generator without noise, say). */
        EMPTY,
        /** Not for this player (an unknown dimension, or a mod refused it: {@code TerrainAccessEvent}). */
        DENIED
    }

    public record TileReply(ResourceKey<Level> dimension, ShardPos pos, int lod, TerrainLayer layer, Reply reply, long version, byte[] data)
            implements CustomPacketPayload {
        public static final Type<TileReply> TYPE = new Type<>(ApocMap.id("tile"));
        public static final StreamCodec<FriendlyByteBuf, TileReply> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    buf.writeResourceKey(r.dimension);
                    ShardPos.STREAM_CODEC.encode(buf, r.pos);
                    buf.writeByte(r.lod);
                    buf.writeEnum(r.layer);
                    buf.writeEnum(r.reply);
                    buf.writeLong(r.version);
                    buf.writeByteArray(r.data);
                },
                buf -> new TileReply(buf.readResourceKey(Registries.DIMENSION), ShardPos.STREAM_CODEC.decode(buf),
                        buf.readUnsignedByte(), buf.readEnum(TerrainLayer.class), buf.readEnum(Reply.class), buf.readLong(),
                        buf.readByteArray(MAX_TILE_BYTES)));

        public static TileReply without(ResourceKey<Level> dimension, ShardPos pos, int lod, TerrainLayer layer, Reply reply, long version) {
            return new TileReply(dimension, pos, lod, layer, reply, version, new byte[0]);
        }

        @Override
        public Type<TileReply> type() {
            return TYPE;
        }
    }

    /** The largest silhouette the client accepts. */
    static final int MAX_SILHOUETTE_BYTES = 1 << 20;

    /** A client asks for a silhouette ({@link Silhouettes}), saying which version it holds (0 if none). */
    public record RequestSilhouette(ResourceLocation id, long known) implements CustomPacketPayload {
        public static final Type<RequestSilhouette> TYPE = new Type<>(ApocMap.id("request_silhouette"));
        public static final StreamCodec<FriendlyByteBuf, RequestSilhouette> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    buf.writeResourceLocation(r.id);
                    buf.writeLong(r.known);
                },
                buf -> new RequestSilhouette(buf.readResourceLocation(), buf.readLong()));

        @Override
        public Type<RequestSilhouette> type() {
            return TYPE;
        }
    }

    /** The answer: the silhouette ({@link Silhouette#encode}), "unchanged" or "none stored under that id". */
    public record SilhouetteReply(ResourceLocation id, Reply reply, long version, byte[] data) implements CustomPacketPayload {
        public static final Type<SilhouetteReply> TYPE = new Type<>(ApocMap.id("silhouette"));
        public static final StreamCodec<FriendlyByteBuf, SilhouetteReply> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    buf.writeResourceLocation(r.id);
                    buf.writeEnum(r.reply);
                    buf.writeLong(r.version);
                    buf.writeByteArray(r.data);
                },
                buf -> new SilhouetteReply(buf.readResourceLocation(), buf.readEnum(Reply.class), buf.readLong(), buf.readByteArray(MAX_SILHOUETTE_BYTES)));

        public static SilhouetteReply without(ResourceLocation id, Reply reply, long version) {
            return new SilhouetteReply(id, reply, version, new byte[0]);
        }

        @Override
        public Type<SilhouetteReply> type() {
            return TYPE;
        }
    }

    /**
     * Registers the payloads. The client handler reaches the client classes inside a lambda, so a dedicated server
     * never loads them.
     */
    public static void register(RegisterPayloadHandlersEvent event) {
        // 2: finer samples, seven levels, and the estimated layer.
        PayloadRegistrar r = event.registrar("2");
        r.playToServer(RequestTiles.TYPE, RequestTiles.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> TerrainServer.request((net.minecraft.server.level.ServerPlayer) ctx.player(), p)));
        r.playToClient(TileReply.TYPE, TileReply.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.map.client.TerrainClient.receive(p)));
        r.playToServer(RequestSilhouette.TYPE, RequestSilhouette.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> Silhouettes.request((net.minecraft.server.level.ServerPlayer) ctx.player(), p)));
        r.playToClient(SilhouetteReply.TYPE, SilhouetteReply.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.map.client.SilhouetteClient.receive(p)));
    }
}
