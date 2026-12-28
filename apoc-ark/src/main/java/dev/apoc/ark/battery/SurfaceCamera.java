package dev.apoc.ark.battery;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.event.PlayerActionEvent;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** A read-only window onto the landing surface. No player transfer, fake player or extra player view distance. */
public final class SurfaceCamera {
    public static final int RADIUS = 2, INTERVAL = 3, MAX_SECTIONS = 6, MAX_MOBS = 40;
    private static final int CAP = 4, TIMEOUT = 24, TICKET_RADIUS = 3;
    // Level 30 at the centre: entity ticks in 3x3, full chunks in 7x7, including the border around the image.
    private static final TicketType<UUID> CAMERA = TicketType.create("ark_scope", UUID::compareTo, 40);
    private static final Map<UUID, Window> OPEN = new HashMap<>();
    private static final Map<ServerPlayer, Integer> REQUESTS = new WeakHashMap<>();

    private SurfaceCamera() {}

    public record Look(BlockPos mount, LandingArea area, int x, int z, int session) implements CustomPacketPayload {
        public static final Type<Look> TYPE = new Type<>(ApocArk.id("scope_look"));
        static final StreamCodec<ByteBuf, Look> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Look::mount,
                LandingArea.STREAM_CODEC, Look::area, ByteBufCodecs.VAR_INT, Look::x, ByteBufCodecs.VAR_INT, Look::z,
                ByteBufCodecs.VAR_INT, Look::session, Look::new);
        @Override public Type<Look> type() { return TYPE; }
    }

    /** Block and biome palettes and light only. No inventories, block entity tags or entity NBT. */
    public record Column(int session, int x, int z, byte[] data) implements CustomPacketPayload {
        public static final Type<Column> TYPE = new Type<>(ApocArk.id("scope_column"));
        static final StreamCodec<ByteBuf, Column> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Column::session,
                ByteBufCodecs.VAR_INT, Column::x, ByteBufCodecs.VAR_INT, Column::z, ByteBufCodecs.byteArray(131072), Column::data, Column::new);
        @Override public Type<Column> type() { return TYPE; }
    }

    public record Track(int id, int kind, double x, double y, double z, float yaw, float head, float pitch, boolean baby) {
        static final StreamCodec<FriendlyByteBuf, Track> CODEC = StreamCodec.of((b, v) -> {
            b.writeVarInt(v.id);
            b.writeVarInt(v.kind);
            b.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
            b.writeFloat(v.yaw).writeFloat(v.head).writeFloat(v.pitch).writeBoolean(v.baby);
        }, b -> new Track(b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean()));
    }

    public record Motion(int session, int cx, int cz, List<Track> actors) implements CustomPacketPayload {
        public static final Type<Motion> TYPE = new Type<>(ApocArk.id("scope_motion"));
        static final StreamCodec<FriendlyByteBuf, Motion> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Motion::session,
                ByteBufCodecs.VAR_INT, Motion::cx, ByteBufCodecs.VAR_INT, Motion::cz,
                Track.CODEC.apply(ByteBufCodecs.list(MAX_MOBS)), Motion::actors, Motion::new);
        @Override public Type<Motion> type() { return TYPE; }
    }

    static void register(PayloadRegistrar r) {
        r.playToServer(Look.TYPE, Look.CODEC, (p, ctx) -> ctx.enqueueWork(() -> look((ServerPlayer) ctx.player(), p)));
        r.playToClient(Column.TYPE, Column.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.GunSight.receive(p)));
        r.playToClient(Motion.TYPE, Motion.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.GunSight.receive(p)));
    }

    public static boolean look(ServerPlayer player, Look p) {
        UUID id = player.getUUID();
        Window old = OPEN.get(id);
        if (p.session == 0) {
            if (old != null) OPEN.remove(id).close();
            return true;
        }
        int now = player.server.getTickCount();
        Integer last = REQUESTS.get(player);
        if (last != null && now - last < 4) return false;
        if (!MainBattery.manning(player, p.mount) || !p.area.contains(p.x, p.z) || Voyages.underWay(player.server)
                || LandingArea.current(player.server).filter(p.area::equals).isEmpty()) return false;
        ServerLevel surface = player.server.getLevel(p.area.surface());
        if (surface == null || surface == player.level() || !surface.getWorldBorder().isWithinBounds(new BlockPos(p.x, 0, p.z))) return false;
        if (old == null || !p.mount.equals(old.mount) || !p.area.equals(old.area) || old.session != p.session) {
            if (old == null && OPEN.size() >= CAP || !PlayerActionEvent.allowed(player, ApocArk.id("observe_surface"))) return false;
            if (old != null) old.close();
            old = new Window(id, surface, p);
            OPEN.put(id, old);
        }
        REQUESTS.put(player, now);
        old.watch(p.x, p.z, now);
        return true;
    }

    public static boolean active(ServerPlayer p) {
        return OPEN.containsKey(p.getUUID());
    }

    public record Traffic(int liveColumns, int sentColumns, long payloadBytes, int samples, long sampleNanos) {}

    public static Traffic traffic(ServerPlayer player) {
        Window w = OPEN.get(player.getUUID());
        return w == null ? new Traffic(0, 0, 0, 0, 0)
                : new Traffic(w.sent.size(), w.transfers, w.bytes, w.samples, w.nanos);
    }

    static void tick(MinecraftServer server) {
        if (OPEN.isEmpty()) return;
        int now = server.getTickCount();
        LandingArea here = Voyages.underWay(server) ? null : LandingArea.current(server).orElse(null);
        OPEN.values().removeIf(w -> {
            ServerPlayer p = server.getPlayerList().getPlayer(w.owner);
            if (p == null || now - w.last > TIMEOUT || !w.area.equals(here) || !MainBattery.manning(p, w.mount)) {
                w.close();
                return true;
            }
            if (p.connection != null && p.connection.hasChannel(Column.TYPE)) {
                long start = System.nanoTime();
                w.send(p, now);
                w.nanos += System.nanoTime() - start;
                w.samples++;
            }
            return false;
        });
    }

    static void stop() {
        REQUESTS.clear();
        OPEN.clear();
    }

    private static final class Window {
        final UUID owner;
        final ServerLevel level;
        final LandingArea area;
        final int session;
        final BlockPos mount;
        final List<ChunkPos> order = new ArrayList<>();
        final Map<ChunkPos, byte[]> sent = new HashMap<>();
        ChunkPos center;
        int last, cursor, transfers, samples;
        long bytes, nanos;

        Window(UUID owner, ServerLevel level, Look p) {
            this.owner = owner;
            this.level = level;
            area = p.area;
            session = p.session;
            mount = p.mount;
        }

        void close() {
            if (center != null) level.getChunkSource().removeRegionTicket(CAMERA, center, TICKET_RADIUS, owner);
        }

        void watch(int x, int z, int now) {
            last = now;
            ChunkPos next = new ChunkPos(x >> 4, z >> 4);
            if (!next.equals(center)) {
                close();
                center = next;
                order.clear();
                for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                    for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                        var at = new ChunkPos(center.x + dx, center.z + dz);
                        if (at.getMaxBlockX() >= area.minX() && at.getMinBlockX() <= area.maxX()
                                && at.getMaxBlockZ() >= area.minZ() && at.getMinBlockZ() <= area.maxZ()) order.add(at);
                    }
                }
                sent.keySet().retainAll(order);
                order.sort(Comparator.comparingDouble(c -> Mth.square(c.getMiddleBlockX() - x) + Mth.square(c.getMiddleBlockZ() - z)));
                cursor = 0;
            }
            level.getChunkSource().addRegionTicket(CAMERA, center, TICKET_RADIUS, owner);
            level.resetEmptyTime();
        }

        void send(ServerPlayer player, int now) {
            // Prioritise missing columns, then poll one per tick. Never ask the server to synchronously load a chunk.
            ChunkPos next = null;
            for (ChunkPos c : order) {
                if (!sent.containsKey(c) && level.getChunkSource().getChunkNow(c.x, c.z) != null) {
                    next = c;
                    break;
                }
            }
            if (next == null) next = now % 5 == 0 ? center : order.get(Math.floorMod(cursor++, order.size()));
            LevelChunk chunk = level.getChunkSource().getChunkNow(next.x, next.z);
            if (chunk != null) {
                byte[] data = snapshot(level, chunk);
                if (!Arrays.equals(sent.get(next), data)) {
                    transfers++;
                    bytes += data.length;
                    sent.put(next, data);
                    PacketDistributor.sendToPlayer(player, new Column(session, next.x, next.z, data));
                }
            }
            if (now % INTERVAL == 0) {
                int x = center.getMinBlockX(), z = center.getMinBlockZ();
                var box = new AABB(x - 32, level.getMinBuildHeight(), z - 32, x + 48, level.getMaxBuildHeight(), z + 48);
                List<Mob> visible = new ArrayList<>();
                level.getEntities(EntityTypeTest.forClass(Mob.class), box, e -> e.isAlive() && !e.isInvisible() && !e.isSpectator()
                        && area.contains(e.blockPosition()) && MainBattery.exposed(level, e), visible, MAX_MOBS * 3);
                visible.sort(Comparator.comparingDouble(e -> Mth.square(e.getX() - x - 8) + Mth.square(e.getZ() - z - 8)));
                var actors = new ArrayList<Track>();
                for (Mob m : visible) {
                    actors.add(new Track(m.getId(), BuiltInRegistries.ENTITY_TYPE.getId(m.getType()), m.getX(), m.getY(), m.getZ(),
                            m.yBodyRot, m.getYHeadRot(), m.getXRot(), m.isBaby()));
                    if (actors.size() == MAX_MOBS) break;
                }
                PacketDistributor.sendToPlayer(player, new Motion(session, center.x, center.z, actors));
            }
        }
    }

    /** Use vanilla section codecs so stairs, doors, foliage, modded models and biome tints retain their actual states. */
    private static byte[] snapshot(ServerLevel level, LevelChunk chunk) {
        int low = level.getMaxBuildHeight(), high = level.getMinBuildHeight();
        for (int i = 0; i < 256; i++) {
            high = Math.max(high, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i & 15, i >> 4));
            low = Math.min(low, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i & 15, i >> 4));
        }
        int top = high >> 4;
        int bottom = Math.max(Math.max(top - MAX_SECTIONS + 1, level.getMinSection()), (low - 3) >> 4);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeInt(bottom);
            buf.writeByte(top - bottom + 1);
            for (int sy = bottom; sy <= top; sy++) {
                chunk.getSection(chunk.getSectionIndexFromSectionY(sy)).write(buf);
                SectionPos pos = SectionPos.of(chunk.getPos(), sy);
                light(buf, level, pos, LightLayer.SKY);
                light(buf, level, pos, LightLayer.BLOCK);
            }
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return bytes;
        } finally {
            buf.release();
        }
    }

    private static void light(FriendlyByteBuf buf, ServerLevel level, SectionPos pos, LightLayer layer) {
        DataLayer data = level.getLightEngine().getLayerListener(layer).getDataLayerData(pos);
        if (data == null) buf.writeByte(layer == LightLayer.SKY ? 15 : 0);
        else if (data.isDefinitelyHomogenous()) buf.writeByte(data.get(0, 0, 0));
        else buf.writeByte(16).writeBytes(data.getData());
    }
}
