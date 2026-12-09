package dev.apoc.raid.surge;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.Pressure;
import dev.apoc.raid.director.SpawnPools;
import dev.apoc.raid.region.Regions;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Pursuits (decided item 39, #87): a player who stays out long is followed. From {@code pursuitAfterMinutes} on their
 * sortie, every {@code pursuitEveryMinutes} ({@code StayRules}, counted by {@code Sorties.stay}), their cluster gets a
 * visit as a surge's wave makes one: the vetoes at the cluster's centre first, then a horde from apoc-mobs, or else the
 * director's monsters, all of them allowed above its budget (still within the caps per region and server). It brings
 * {@code waveSpawnsPerPlayer} times that player's factor ({@link Pressure#factor}: their difficulty, how long they have
 * stayed out, the world's setting). The players of the cluster hear a horn far off. None come during a surge's waves,
 * which bring plenty, and none where natural spawning is off.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Pursuits {
    public static final ResourceLocation CAUSE = ApocRaid.id("pursuit");
    /** Pursuits made per tick at most; the rest wait their turn. */
    static final int PER_TICK = 1;

    /**
     * One pursuit still to come.
     *
     * @param wanted  monsters still to bring around the player's cluster
     * @param brought monsters it brought already (they count among those near the cluster now)
     */
    record Pursuit(ResourceKey<Level> dimension, UUID player, int wanted, int brought) {}

    private static final Deque<Pursuit> QUEUE = new ArrayDeque<>();

    private Pursuits() {}

    /**
     * Sends a pursuit after {@code player} now, if one may come: they stand in a dimension cut into regions where natural
     * spawning runs, a surge's waves are not on, and the director's vetoes allow a visit at their cluster's centre
     * ({@link Director#visitVeto}: its switch and dimensions, spawn-monsters, no-spawn zones, safe zones). Only then does
     * their cluster hear the horn, so no horn sounds for a pursuit that cannot come.
     *
     * @return whether it was sent
     */
    public static boolean call(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (Surges.phase(player.server) == SurgePhase.WAVE || !Regions.tracks(level) || !Director.mobsSpawn(level)) return false;
        int wanted = (int) Math.round(RaidConfig.surge().waveSpawnsPerPlayer() * Pressure.factor(player));
        if (wanted <= 0) return false;
        DirectorSettings settings = RaidConfig.director();
        List<ServerPlayer> cluster = cluster(level, player, settings);
        if (Director.visitVeto(player.server.isSpawningMonsters(), settings, level, Surges.centre(cluster)) != Director.Veto.NONE) return false;
        for (ServerPlayer p : cluster) {
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.6f, 0.8f);
        }
        QUEUE.add(new Pursuit(level.dimension(), player.getUUID(), wanted, 0));
        return true;
    }

    /** How many pursuits are waiting their turn. */
    public static int waiting() {
        return QUEUE.size();
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (!QUEUE.isEmpty()) run(event.getServer(), PER_TICK, RaidConfig.director());
    }

    /**
     * Makes up to {@code count} of the waiting pursuits. One whose player is gone (logged out, dead, in another
     * dimension) or that falls in a surge's waves is dropped; one that brought something and wants more goes to the back
     * of the queue, one that brought nothing is done.
     */
    public static void run(MinecraftServer server, int count, DirectorSettings settings) {
        for (int i = 0; i < count && !QUEUE.isEmpty(); i++) {
            Pursuit p = QUEUE.poll();
            ServerPlayer player = server.getPlayerList().getPlayer(p.player());
            ServerLevel level = server.getLevel(p.dimension());
            if (player == null || level == null || player.level() != level || !player.isAlive() || player.isSpectator()) continue;
            if (Surges.phase(server) == SurgePhase.WAVE || !Director.mobsSpawn(level)) continue;
            // All of it may come above the budget; what it brought already is near the cluster now, so the allowance counts it again.
            Surges.Burst b = Surges.burst(level, cluster(level, player, settings), settings, SpawnPools.all(), level.getRandom(),
                    p.wanted(), p.wanted() + p.brought(), CAUSE);
            int wanted = p.wanted() - b.spawned().size();
            if (!b.horde() && !b.spawned().isEmpty() && wanted > 0) {
                QUEUE.add(new Pursuit(p.dimension(), p.player(), wanted, p.brought() + b.spawned().size()));
            }
        }
    }

    /** The cluster {@code player} is in, among the players of {@code level} who can be visited. */
    static List<ServerPlayer> cluster(ServerLevel level, ServerPlayer player, DirectorSettings settings) {
        List<ServerPlayer> everyone = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (p.isAlive() && !p.isSpectator()) everyone.add(p);
        for (List<ServerPlayer> cluster : Director.clusters(everyone, Entity::position, settings.clusterRadius())) {
            if (cluster.contains(player)) return cluster;
        }
        return List.of(player);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        QUEUE.clear();
    }
}
