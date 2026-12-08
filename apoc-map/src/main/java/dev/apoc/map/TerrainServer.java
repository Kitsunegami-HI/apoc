package dev.apoc.map;

import dev.apoc.map.MapPayloads.Reply;
import dev.apoc.map.MapPayloads.RequestTiles;
import dev.apoc.map.MapPayloads.TileReply;
import dev.apoc.map.MapPayloads.Want;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server's side of apoc-map: one {@link LevelSurvey} per summarised dimension, the passive survey (chunks as they
 * first load and whenever they are saved), saving, and answering clients. Server thread only.
 *
 * <p>Answering is bounded on every side, since a modified client can ask for anything: a player's asks per tick
 * ({@link #MAX_ASKS_PER_TICK}, the rest dropped) and waiting at once ({@link #MAX_WAITING}, the oldest dropped); asks
 * outside the world border or far from anything surveyed are dropped; "nothing there" and "unchanged" come from the
 * store's index without loading a shard; and sending stops each tick at a time budget and a byte budget for the whole
 * server, taking players in turn. A dropped ask gets no reply: the client asks again after its time-out.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
final class TerrainServer {
    private static final Map<ResourceKey<Level>, LevelSurvey> SURVEYS = new HashMap<>();
    /** Dimensions mods asked for in code, on top of the config's list. */
    private static final Set<ResourceKey<Level>> EXTRA = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** What each player still has coming, oldest first; asking again for the same tile replaces the older ask. */
    private static final Map<UUID, LinkedHashMap<Asked, Long>> OUTBOX = new HashMap<>();

    private record Asked(ResourceKey<Level> dimension, ShardPos pos, int lod) {}

    /** Asks a player may have waiting at once; past it, the oldest is dropped. */
    static final int MAX_WAITING = 512;
    /** Asks a player may make in one tick (a map shows at most about 441 shards, and asks at most once a tick). */
    static final int MAX_ASKS_PER_TICK = 128;
    /** How far, in shards, from the area holding every surveyed shard an ask is still answered. */
    static final int NEAR_SHARDS = 16;
    /** Main-thread time all answering may take per tick. */
    static final long SEND_NANOS = 2_000_000L;
    /** Bytes all players together may be sent per tick. */
    static final int SEND_BYTES_ALL = 512 * 1024;
    private static final Map<UUID, Integer> ASKED_THIS_TICK = new HashMap<>();
    private static int turn;

    private TerrainServer() {}

    static void track(ResourceKey<Level> dimension) {
        EXTRA.add(dimension);
    }

    static boolean tracked(ResourceKey<Level> dimension) {
        if (EXTRA.contains(dimension)) return true;
        for (String s : MapConfig.dimensions()) {
            ResourceLocation id = ResourceLocation.tryParse(s);
            if (id != null && id.equals(dimension.location())) return true;
        }
        return false;
    }

    /** The level's survey, made on first use. */
    static LevelSurvey survey(ServerLevel level) {
        LevelSurvey survey = SURVEYS.get(level.dimension());
        if (survey == null || survey.level() != level) {
            survey = new LevelSurvey(level);
            SURVEYS.put(level.dimension(), survey);
        }
        return survey;
    }

    @Nullable
    static TerrainShard shard(ServerLevel level, ShardPos pos) {
        return survey(level).store().get(pos, false);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        ASKED_THIS_TICK.clear();
        long deadline = System.nanoTime() + MapConfig.surveyBudgetNanos();
        for (LevelSurvey survey : SURVEYS.values()) survey.tick(deadline);
        send(event.getServer());
    }

    @SubscribeEvent
    static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        // A new chunk is unsaved, so it is surveyed when it is first saved; surveying it now as well would be twice.
        if (event.isNewChunk() || !MapConfig.passive() || !tracked(level.dimension())) return;
        // Only chunks it has not seen: changes to known ones come through saving.
        LevelSurvey survey = survey(level);
        ShardPos pos = ShardPos.of(chunk.getPos());
        if (!survey.store().has(pos)) {
            survey.enqueue(chunk.getPos());
            return;
        }
        TerrainShard shard = survey.store().get(pos, false);
        if (shard == null || !shard.surveyed(chunk.getPos().x, chunk.getPos().z)) survey.enqueue(chunk.getPos());
    }

    /** A chunk is saved only when it changed, so this follows every change to the terrain. */
    @SubscribeEvent
    static void chunkSaved(ChunkDataEvent.Save event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkAccess chunk = event.getChunk();
        if (chunk.getPersistedStatus() != ChunkStatus.FULL) return;
        if (!MapConfig.passive() || !tracked(level.dimension())) return;
        survey(level).enqueueSaved(chunk.getPos());
    }

    @SubscribeEvent
    static void levelSaved(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LevelSurvey survey = SURVEYS.get(level.dimension());
            if (survey != null && survey.level() == level) {
                survey.store().saveAll();
                survey.savePending();
            }
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        SURVEYS.values().forEach(LevelSurvey::close);
        SURVEYS.clear();
        OUTBOX.clear();
        ASKED_THIS_TICK.clear();
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        OUTBOX.remove(event.getEntity().getUUID());
    }

    /** A client's ask: checked now, answered in the tick's sending. */
    static void request(ServerPlayer player, RequestTiles request) {
        ServerLevel level = player.server.getLevel(request.dimension());
        boolean known = level != null && tracked(request.dimension());
        int asked = ASKED_THIS_TICK.getOrDefault(player.getUUID(), 0);
        LinkedHashMap<Asked, Long> box = OUTBOX.computeIfAbsent(player.getUUID(), u -> new LinkedHashMap<>());
        for (Want want : request.wants()) {
            if (asked >= MAX_ASKS_PER_TICK) break;
            asked++;
            if (!known) {
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), Reply.DENIED, 0));
                continue;
            }
            if (!worthAnswering(level, want.pos())) continue;
            if (NeoForge.EVENT_BUS.post(new TerrainAccessEvent(player, request.dimension(), want.pos(), want.lod())).isCanceled()) {
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), Reply.DENIED, 0));
                continue;
            }
            enqueue(box, new Asked(request.dimension(), want.pos(), want.lod()), want.known());
        }
        ASKED_THIS_TICK.put(player.getUUID(), asked);
        if (box.isEmpty()) OUTBOX.remove(player.getUUID());
    }

    /** Inside the world border and near something surveyed; anything else is dropped unanswered. */
    private static boolean worthAnswering(ServerLevel level, ShardPos pos) {
        var border = level.getWorldBorder();
        if (pos.minBlockX() + ShardPos.SIZE_BLOCKS <= border.getMinX() || pos.minBlockX() >= border.getMaxX()
                || pos.minBlockZ() + ShardPos.SIZE_BLOCKS <= border.getMinZ() || pos.minBlockZ() >= border.getMaxZ()) {
            return false;
        }
        return survey(level).store().near(pos, NEAR_SHARDS);
    }

    /** Asking again for the same tile replaces the older ask; past {@link #MAX_WAITING} the oldest goes, unanswered. */
    static <K> void enqueue(LinkedHashMap<K, Long> box, K asked, long known) {
        box.remove(asked);
        while (box.size() >= MAX_WAITING) box.remove(box.keySet().iterator().next());
        box.put(asked, known);
    }

    private static void send(MinecraftServer server) {
        if (OUTBOX.isEmpty()) return;
        long deadline = System.nanoTime() + SEND_NANOS;
        int perPlayer = MapConfig.sendBudgetBytes(), all = SEND_BYTES_ALL;
        List<UUID> players = new ArrayList<>(OUTBOX.keySet());
        // Players take turns at going first, so one player's big map cannot starve the others.
        int start = Math.floorMod(turn++, players.size());
        for (int n = 0; n < players.size() && all > 0 && System.nanoTime() < deadline; n++) {
            UUID id = players.get((start + n) % players.size());
            LinkedHashMap<Asked, Long> box = OUTBOX.get(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                OUTBOX.remove(id);
                continue;
            }
            int sent = 0;
            for (Iterator<Map.Entry<Asked, Long>> it = box.entrySet().iterator(); it.hasNext() && sent < perPlayer && sent < all; ) {
                if (System.nanoTime() >= deadline) break;
                Map.Entry<Asked, Long> ask = it.next();
                TileReply reply = answer(server, ask.getKey(), ask.getValue());
                // One large tile may go over a budget, but only as the first thing sent.
                if (sent > 0 && sent + reply.data().length > Math.min(perPlayer, all)) break;
                it.remove();
                sent += 32 + reply.data().length;
                PacketDistributor.sendToPlayer(player, reply);
            }
            all -= sent;
            if (box.isEmpty()) OUTBOX.remove(id);
        }
    }

    private static TileReply answer(MinecraftServer server, Asked asked, long known) {
        ServerLevel level = server.getLevel(asked.dimension());
        if (level == null) return TileReply.without(asked.dimension(), asked.pos(), asked.lod(), Reply.DENIED, 0);
        return answer(asked.dimension(), survey(level).store(), asked.pos(), asked.lod(), known);
    }

    /** The reply for one shard from a store and the version the client has (also what the tests check). */
    static TileReply answer(ResourceKey<Level> dimension, ShardStore store, ShardPos pos, int lod, long known) {
        OptionalLong version = store.version(pos);
        if (version.isEmpty()) return TileReply.without(dimension, pos, lod, Reply.EMPTY, 0);
        if (version.getAsLong() == known) return TileReply.without(dimension, pos, lod, Reply.UNCHANGED, known);
        byte[] bytes = store.encoded(pos, lod);
        if (bytes == null) return TileReply.without(dimension, pos, lod, Reply.EMPTY, 0);
        return new TileReply(dimension, pos, lod, Reply.DATA, version.getAsLong(), bytes);
    }
}
