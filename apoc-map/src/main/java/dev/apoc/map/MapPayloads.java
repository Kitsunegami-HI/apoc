package dev.apoc.map;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The terrain summary on the wire. The client asks for shards at a level of detail, saying which version it already
 * has; the server answers each with the tile, "unchanged", "nothing surveyed there" or "refused". Tiles travel in
 * {@code TileCodec}'s compressed format. Nothing is pushed: a client asks again when it wants to know.
 */
public final class MapPayloads {
    /** Shards one request may ask for. */
    public static final int MAX_WANTS = 64;
    /** The largest tile the client accepts (a finest tile is well under this). */
    static final int MAX_TILE_BYTES = 1 << 18;

    private MapPayloads() {}

    /** One shard a client wants: {@code known} is the version it holds, 0 if none. */
    public record Want(ShardPos pos, int lod, long known) {
        static void write(FriendlyByteBuf buf, Want w) {
            ShardPos.STREAM_CODEC.encode(buf, w.pos);
            buf.writeByte(w.lod);
            buf.writeLong(w.known);
        }

        static Want read(FriendlyByteBuf buf) {
            ShardPos pos = ShardPos.STREAM_CODEC.decode(buf);
            int lod = buf.readUnsignedByte();
            if (lod >= TerrainTile.LEVELS) throw new IllegalArgumentException("no level of detail " + lod);
            return new Want(pos, lod, buf.readLong());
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
        /** Nothing has been surveyed in this shard. */
        EMPTY,
        /** Not for this player (an unknown dimension, or a mod refused it: {@code TerrainAccessEvent}). */
        DENIED
    }

    public record TileReply(ResourceKey<Level> dimension, ShardPos pos, int lod, Reply reply, long version, byte[] data)
            implements CustomPacketPayload {
        public static final Type<TileReply> TYPE = new Type<>(ApocMap.id("tile"));
        public static final StreamCodec<FriendlyByteBuf, TileReply> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    buf.writeResourceKey(r.dimension);
                    ShardPos.STREAM_CODEC.encode(buf, r.pos);
                    buf.writeByte(r.lod);
                    buf.writeEnum(r.reply);
                    buf.writeLong(r.version);
                    buf.writeByteArray(r.data);
                },
                buf -> new TileReply(buf.readResourceKey(Registries.DIMENSION), ShardPos.STREAM_CODEC.decode(buf),
                        buf.readUnsignedByte(), buf.readEnum(Reply.class), buf.readLong(), buf.readByteArray(MAX_TILE_BYTES)));

        public static TileReply without(ResourceKey<Level> dimension, ShardPos pos, int lod, Reply reply, long version) {
            return new TileReply(dimension, pos, lod, reply, version, new byte[0]);
        }

        @Override
        public Type<TileReply> type() {
            return TYPE;
        }
    }

    /**
     * Registers the payloads. The client handler reaches the client classes inside a lambda, so a dedicated server
     * never loads them.
     */
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(RequestTiles.TYPE, RequestTiles.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> TerrainServer.request((net.minecraft.server.level.ServerPlayer) ctx.player(), p)));
        r.playToClient(TileReply.TYPE, TileReply.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.map.client.TerrainClient.receive(p)));
    }
}
