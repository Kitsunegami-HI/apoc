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
 * The server's side of apoc-map: one {@link LevelSurvey} and one {@link TerrainEstimate} per summarised dimension, the
 * passive survey (chunks as they first load and whenever they are saved), saving, and answering clients. Server thread
 * only.
 *
 * <p>Answering is bounded on every side, since a modified client can ask for anything: a player's asks per tick
 * ({@link #MAX_ASKS_PER_TICK}, the rest dropped) and waiting at once ({@link #MAX_WAITING}, the oldest dropped); asks
 * outside the world border, or for surveyed tiles far from anything surveyed, are answered "nothing there" at once;
 * "nothing there" and "unchanged" come from the store's index without loading a shard; estimated tiles are worked out in
 * the background, within a budget of their own ({@link TerrainEstimate}), and wait in the player's queue till then; and
 * sending stops each tick at a time budget and a byte budget for the whole server, taking players in turn. A dropped ask
 * gets no reply: the client asks again after its time-out.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
final class TerrainServer {
    private static final Map<ResourceKey<Level>, LevelSurvey> SURVEYS = new HashMap<>();
    /** Any thread may ask for a level's estimate ({@link TerrainSummary#estimateNow}). */
    private static final Map<ResourceKey<Level>, TerrainEstimate> ESTIMATES = new java.util.concurrent.ConcurrentHashMap<>();
    /** Dimensions mods asked for in code, on top of the config's list. */
    private static final Set<ResourceKey<Level>> EXTRA = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** What each player still has coming, oldest first; asking again for the same tile replaces the older ask. */
    private static final Map<UUID, LinkedHashMap<Asked, Long>> OUTBOX = new HashMap<>();

    private record Asked(ResourceKey<Level> dimension, ShardPos pos, int lod, TerrainLayer layer) {}

    /** Asks a player may have waiting at once; past it, the oldest is dropped. */
    static final int MAX_WAITING = 512;
    /** Asks a player may make in one tick (a map shows at most about 441 shards; clients send no more than this). */
    static final int MAX_ASKS_PER_TICK = MapPayloads.MAX_ASKS_PER_TICK;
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

    /** How the level's terrain is estimated, worked out on first use (it only reads the level's generator). */
    static TerrainEstimate estimate(ServerLevel level) {
        return ESTIMATES.computeIfAbsent(level.dimension(), d -> {
            TerrainEstimate estimate = TerrainEstimate.of(level);
            com.mojang.logging.LogUtils.getLogger().info("apoc-map: terrain of {} beyond what is surveyed: estimated from its generator ({})",
                    d.location(), estimate.kind());
            return estimate;
        });
    }

    /** Drops all that was estimated, to be worked out anew when it is next asked for: the rules have changed ({@link BiomeLooks}). */
    static void forgetEstimates() {
        ESTIMATES.values().forEach(TerrainEstimate::close);
        ESTIMATES.clear();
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
        for (TerrainEstimate estimate : ESTIMATES.values()) estimate.tick();
        send(event.getServer());
    }

    /**
     * A summarised level opens: its store opens now (reading every shard's header, converting shards of the old format
     * once, logged), not on a player's first ask.
     */
    @SubscribeEvent
    static void levelLoaded(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && tracked(level.dimension())) survey(level);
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
        forgetEstimates();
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
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), want.layer(), Reply.DENIED, 0));
                continue;
            }
            // Refused before anything is looked up for it.
            if (refused(player, request.dimension(), want.pos(), want.lod(), want.layer())) {
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), want.layer(), Reply.DENIED, 0));
                continue;
            }
            if (!worthAnswering(level, want.pos(), want.lod(), want.layer())) {
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), want.layer(), Reply.EMPTY, 0));
                continue;
            }
            enqueue(box, new Asked(request.dimension(), want.pos(), want.lod(), want.layer()), want.known());
        }
        ASKED_THIS_TICK.put(player.getUUID(), asked);
        if (box.isEmpty()) OUTBOX.remove(player.getUUID());
    }

    /** Whether a mod refuses a player this tile ({@link TerrainAccessEvent}). */
    private static boolean refused(ServerPlayer player, ResourceKey<Level> dimension, ShardPos pos, int lod, TerrainLayer layer) {
        return NeoForge.EVENT_BUS.post(new TerrainAccessEvent(player, dimension, pos, lod, layer)).isCanceled();
    }

    /**
     * Inside the world border and, for the surveyed layer, near something surveyed; for the estimated layer, a level whose
     * terrain is estimated and a level of detail that is. Anything else has nothing there, answered at once.
     */
    private static boolean worthAnswering(ServerLevel level, ShardPos pos, int lod, TerrainLayer layer) {
        var border = level.getWorldBorder();
        if (pos.minBlockX() + ShardPos.SIZE_BLOCKS <= border.getMinX() || pos.minBlockX() >= border.getMaxX()
                || pos.minBlockZ() + ShardPos.SIZE_BLOCKS <= border.getMinZ() || pos.minBlockZ() >= border.getMaxZ()) {
            return false;
        }
        if (layer == TerrainLayer.ESTIMATED) return lod >= TerrainEstimate.FINEST_LOD && estimate(level).available();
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
                Asked a = ask.getKey();
                TileReply reply = answer(server, a, ask.getValue());
                // An estimate still being worked out waits in the queue.
                if (reply == null) continue;
                // Asked a while ago: the player may have moved since (to another dimension, off the ark). Asked again.
                if (reply.reply() != Reply.DENIED && refused(player, a.dimension(), a.pos(), a.lod(), a.layer())) {
                    reply = TileReply.without(a.dimension(), a.pos(), a.lod(), a.layer(), Reply.DENIED, 0);
                }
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

    /** The reply to an ask, or null while its estimate is being worked out. */
    @Nullable
    private static TileReply answer(MinecraftServer server, Asked asked, long known) {
        ServerLevel level = server.getLevel(asked.dimension());
        if (level == null) return TileReply.without(asked.dimension(), asked.pos(), asked.lod(), asked.layer(), Reply.DENIED, 0);
        if (asked.layer() == TerrainLayer.ESTIMATED) return answer(asked.dimension(), estimate(level), asked.pos(), asked.lod(), known);
        return answer(asked.dimension(), survey(level).store(), asked.pos(), asked.lod(), known);
    }

    /** The reply for one shard from a store and the version the client has (also what the tests check). */
    static TileReply answer(ResourceKey<Level> dimension, ShardStore store, ShardPos pos, int lod, long known) {
        TerrainLayer layer = TerrainLayer.SURVEYED;
        OptionalLong version = store.version(pos);
        if (version.isEmpty()) return TileReply.without(dimension, pos, lod, layer, Reply.EMPTY, 0);
        if (version.getAsLong() == known) return TileReply.without(dimension, pos, lod, layer, Reply.UNCHANGED, known);
        byte[] bytes = store.encoded(pos, lod);
        if (bytes == null) return TileReply.without(dimension, pos, lod, layer, Reply.EMPTY, 0);
        return new TileReply(dimension, pos, lod, layer, Reply.DATA, version.getAsLong(), bytes);
    }

    /**
     * The reply for one estimated shard, or null while it is being worked out (it is queued by asking). The estimate never
     * changes, so a client holding its version is told "unchanged" without working anything out.
     */
    @Nullable
    static TileReply answer(ResourceKey<Level> dimension, TerrainEstimate estimate, ShardPos pos, int lod, long known) {
        TerrainLayer layer = TerrainLayer.ESTIMATED;
        if (!estimate.available() || lod < TerrainEstimate.FINEST_LOD) return TileReply.without(dimension, pos, lod, layer, Reply.EMPTY, 0);
        if (estimate.version() == known) return TileReply.without(dimension, pos, lod, layer, Reply.UNCHANGED, known);
        byte[] bytes = estimate.encoded(pos, lod);
        return bytes == null ? null : new TileReply(dimension, pos, lod, layer, Reply.DATA, estimate.version(), bytes);
    }
}
