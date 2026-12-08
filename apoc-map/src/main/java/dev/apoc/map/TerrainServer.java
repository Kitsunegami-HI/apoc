package dev.apoc.map;

import dev.apoc.map.MapPayloads.Reply;
import dev.apoc.map.MapPayloads.RequestTiles;
import dev.apoc.map.MapPayloads.TileReply;
import dev.apoc.map.MapPayloads.Want;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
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
 * load and are saved), saving, and answering clients within a byte budget per player and tick. Server thread only.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
final class TerrainServer {
    private static final Map<ResourceKey<Level>, LevelSurvey> SURVEYS = new HashMap<>();
    /** Dimensions mods asked for in code, on top of the config's list. */
    private static final Set<ResourceKey<Level>> EXTRA = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** What each player still has coming, oldest first; asking again for the same tile replaces the older ask. */
    private static final Map<UUID, LinkedHashMap<Asked, Long>> OUTBOX = new HashMap<>();

    private record Asked(ResourceKey<Level> dimension, ShardPos pos, int lod) {}

    /** Asks a player may have waiting at once; more are refused until some are sent. */
    static final int MAX_WAITING = 512;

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
        long deadline = System.nanoTime() + MapConfig.surveyBudgetNanos();
        for (LevelSurvey survey : SURVEYS.values()) survey.tick(deadline);
        send(event.getServer());
    }

    @SubscribeEvent
    static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (!MapConfig.passive() || !tracked(level.dimension())) return;
        // Only chunks it has not seen: changes to known ones come through saving.
        LevelSurvey survey = survey(level);
        TerrainShard shard = survey.store().get(ShardPos.of(chunk.getPos()), false);
        if (shard == null || !shard.surveyed(chunk.getPos().x, chunk.getPos().z)) survey.enqueue(chunk.getPos());
    }

    /** A chunk is saved only when it changed, so this follows every change to the terrain. */
    @SubscribeEvent
    static void chunkSaved(ChunkDataEvent.Save event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkAccess chunk = event.getChunk();
        if (chunk.getPersistedStatus() != ChunkStatus.FULL) return;
        if (!MapConfig.passive() || !tracked(level.dimension())) return;
        survey(level).enqueue(chunk.getPos());
    }

    @SubscribeEvent
    static void levelSaved(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LevelSurvey survey = SURVEYS.get(level.dimension());
            if (survey != null && survey.level() == level) survey.store().saveAll();
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        SURVEYS.values().forEach(LevelSurvey::close);
        SURVEYS.clear();
        OUTBOX.clear();
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        OUTBOX.remove(event.getEntity().getUUID());
    }

    /** A client's ask: checked now, answered in the tick's sending. */
    static void request(ServerPlayer player, RequestTiles request) {
        ServerLevel level = player.server.getLevel(request.dimension());
        boolean known = level != null && tracked(request.dimension());
        LinkedHashMap<Asked, Long> box = OUTBOX.computeIfAbsent(player.getUUID(), u -> new LinkedHashMap<>());
        for (Want want : request.wants()) {
            boolean allowed = known && box.size() < MAX_WAITING
                    && !NeoForge.EVENT_BUS.post(new TerrainAccessEvent(player, request.dimension(), want.pos(), want.lod())).isCanceled();
            if (!allowed) {
                PacketDistributor.sendToPlayer(player, TileReply.without(request.dimension(), want.pos(), want.lod(), Reply.DENIED, 0));
                continue;
            }
            Asked asked = new Asked(request.dimension(), want.pos(), want.lod());
            box.remove(asked);
            box.put(asked, want.known());
        }
    }

    private static void send(MinecraftServer server) {
        int budget = MapConfig.sendBudgetBytes();
        for (Iterator<Map.Entry<UUID, LinkedHashMap<Asked, Long>>> players = OUTBOX.entrySet().iterator(); players.hasNext(); ) {
            Map.Entry<UUID, LinkedHashMap<Asked, Long>> entry = players.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                players.remove();
                continue;
            }
            int sent = 0;
            for (Iterator<Map.Entry<Asked, Long>> it = entry.getValue().entrySet().iterator(); it.hasNext() && sent < budget; ) {
                Map.Entry<Asked, Long> ask = it.next();
                TileReply reply = answer(server, ask.getKey(), ask.getValue());
                // One large tile may go over the budget, but only as the first thing sent this tick.
                if (sent > 0 && sent + reply.data().length > budget) break;
                it.remove();
                sent += 32 + reply.data().length;
                PacketDistributor.sendToPlayer(player, reply);
            }
            if (entry.getValue().isEmpty()) players.remove();
        }
    }

    private static TileReply answer(MinecraftServer server, Asked asked, long known) {
        ServerLevel level = server.getLevel(asked.dimension());
        if (level == null) return TileReply.without(asked.dimension(), asked.pos(), asked.lod(), Reply.DENIED, 0);
        return answer(asked.dimension(), asked.pos(), asked.lod(), shard(level, asked.pos()), known);
    }

    /** The reply for one shard, given what the server holds of it and the version the client has. */
    static TileReply answer(ResourceKey<Level> dimension, ShardPos pos, int lod, @Nullable TerrainShard shard, long known) {
        if (shard == null) return TileReply.without(dimension, pos, lod, Reply.EMPTY, 0);
        if (shard.version() == known) return TileReply.without(dimension, pos, lod, Reply.UNCHANGED, known);
        return new TileReply(dimension, pos, lod, Reply.DATA, shard.version(), shard.encoded(lod));
    }
}
