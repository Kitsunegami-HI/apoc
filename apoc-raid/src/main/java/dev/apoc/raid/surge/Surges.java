package dev.apoc.raid.surge;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.SurgeSky;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.director.SpawnPools;
import dev.apoc.raid.region.Regions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * The surge, v1 (design doc: corpses and surges; 浊潮 standalone, 瘴潮 in the pack). One clock for the server
 * ({@link SurgeClock}) runs calm, warning, waves, ebb and aftermath in active time and posts the lib's
 * {@link SurgeEvent}s (the lib runs the {@code #apoc:hooks/surge/*} function tags on them). What raid does with it:
 * <ul>
 * <li>warning: a message and a horn for everyone in the dimensions cut into regions; sleepers wake, and nobody sleeps
 *     there until the aftermath; clients fade in the fog and sky;
 * <li>waves, every 45 seconds: a horde from apoc-mobs ({@link HordeService}) for each cluster of players, or without it
 *     a burst from the director; the director's budget is tripled meanwhile (it reads the phase from {@link RegionQuery});
 * <li>end of the ebb: surge monsters not fighting withdraw; half of them come back with the next surge's first wave,
 *     and each leaves miasma in its region;
 * <li>aftermath: every region's epoch ticks over; the director's budget is halved; the fog clears.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Surges {
    private static final Logger LOG = LogUtils.getLogger();
    public static final ResourceLocation CAUSE = ApocRaid.id("surge");

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On director monsters spawned during a surge's waves: which surge. Saved with them. */
    public static final Supplier<AttachmentType<Integer>> SURGE = ATTACHMENTS.register("surge",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT, n -> n != 0).build());

    private static volatile @Nullable SurgeClock clock;

    private Surges() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(SurgeSync.TYPE, SurgeSync.STREAM_CODEC, (payload, context) ->
                        context.enqueueWork(() -> SurgeSky.receive(payload))));
    }

    /** Where the clock stands; calm while it is off or before the server has started. */
    public static SurgePhase phase(MinecraftServer server) {
        SurgeClock c = clock(server);
        return c == null || !RaidConfig.surge().enabled() ? SurgePhase.CALM : c.phase();
    }

    /**
     * Where the clock stands, for commands and tests.
     *
     * @param left active ticks left in the phase
     */
    public record Status(SurgePhase phase, int surge, int wave, int debt, long left) {}

    public static Status status(MinecraftServer server) {
        SurgeClock c = clock(server);
        if (c == null) return new Status(SurgePhase.CALM, 0, 0, 0, 0);
        return new Status(phase(server), c.surge(), c.wave(), c.debt(), c.left(Regions.now(server)));
    }

    static @Nullable SurgeClock clock(MinecraftServer server) {
        SurgeClock c = clock;
        if (c != null || !server.isSameThread()) return c;
        c = SurgeClock.of(server);
        clock = c;
        return c;
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        SurgeRules rules = RaidConfig.surge();
        if (!rules.enabled()) return;
        MinecraftServer server = event.getServer();
        SurgeClock c = clock(server);
        if (c == null) return;
        apply(server, c.advance(Regions.now(server), rules, server.overworld().getRandom()));
    }

    /** Begins {@code to} now, whatever the phase (an admin's command); returns what happened. */
    public static List<SurgeClock.Step> force(MinecraftServer server, SurgePhase to) {
        SurgeClock c = clock(server);
        if (c == null) return List.of();
        List<SurgeClock.Step> steps = c.force(to, Regions.now(server), RaidConfig.surge(), server.overworld().getRandom());
        apply(server, steps);
        return steps;
    }

    /** Does what each step means, then tells everyone: listeners see the epoch and the withdrawal already done. */
    static void apply(MinecraftServer server, List<SurgeClock.Step> steps) {
        for (SurgeClock.Step step : steps) {
            if (step instanceof SurgeClock.Step.Phase p) {
                enter(server, p);
                NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, p.from(), p.to(), p.surge()));
                sync(server, null);
                LOG.info("Surge {}: {} -> {}", p.surge(), p.from().getSerializedName(), p.to().getSerializedName());
            } else if (step instanceof SurgeClock.Step.Wave w) {
                NeoForge.EVENT_BUS.post(new SurgeEvent.Wave(server, w.index()));
                wave(server, w.index());
            }
        }
    }

    private static void enter(MinecraftServer server, SurgeClock.Step.Phase p) {
        SurgeRules rules = RaidConfig.surge();
        switch (p.to()) {
            case WARNING -> {
                for (ServerPlayer player : surfacePlayers(server)) {
                    if (player.isSleeping()) player.stopSleepInBed(true, true);
                    player.sendSystemMessage(Component.translatable("apoc_raid.surge.warning"));
                    player.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 64, 1);
                }
            }
            case WAVE -> tell(server, "apoc_raid.surge.wave");
            case EBB -> tell(server, "apoc_raid.surge.ebb");
            case AFTERMATH -> {
                if (p.from() == SurgePhase.EBB) withdraw(server, rules);
                Regions.endSurge(server);
                tell(server, "apoc_raid.surge.aftermath");
            }
            case CALM -> {}
        }
    }

    private static void tell(MinecraftServer server, String key) {
        for (ServerPlayer player : surfacePlayers(server)) player.sendSystemMessage(Component.translatable(key));
    }

    /**
     * One wave: for each cluster of players in the dimensions cut into regions, a horde from apoc-mobs or, without it,
     * a burst from the director: {@code waveSpawnsPerPlayer} per player at most, above the budget by what the last surge
     * carried over (on the first wave). Follows doMobSpawning, peaceful and the director's switches as the director does.
     */
    static void wave(MinecraftServer server, int index) {
        SurgeRules rules = RaidConfig.surge();
        SurgeClock c = clock(server);
        int debt = index == 1 && c != null ? c.takeDebt() : 0;
        DirectorSettings settings = RaidConfig.director();
        for (ServerLevel level : server.getAllLevels()) {
            if (!Regions.tracks(level) || level.getDifficulty() == Difficulty.PEACEFUL
                    || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
                continue;
            }
            List<ServerPlayer> players = surfacePlayers(level);
            if (players.isEmpty()) continue;
            List<List<ServerPlayer>> clusters = Director.clusters(players, Entity::position, settings.clusterRadius());
            for (int i = 0; i < clusters.size(); i++) {
                int share = debt / clusters.size() + (i < debt % clusters.size() ? 1 : 0);
                burst(level, clusters.get(i), settings, SpawnPools.all(), level.getRandom(), rules.waveSpawnsPerPlayer(), share);
            }
            debt = 0; // the first level with players takes it all
        }
    }

    /**
     * One wave around one cluster: a horde if apoc-mobs takes the request, else the director spawns up to
     * {@code perPlayer} per player plus {@code extra}, {@code extra} of them above its budget.
     *
     * @return what the director spawned (nothing when a horde came instead)
     */
    public static List<Mob> burst(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                                  RandomSource random, int perPlayer, int extra) {
        int size = perPlayer * cluster.size() + extra;
        if (size <= 0 || cluster.isEmpty()) return List.of();
        Vec3 centre = Vec3.ZERO;
        for (Player p : cluster) centre = centre.add(p.position());
        centre = centre.scale(1.0 / cluster.size());
        BlockPos target = BlockPos.containing(centre);
        if (ApocServices.present(HordeService.KEY)) {
            int tier = RegionQuery.get().at(level, target).tier();
            Optional<UUID> horde = HordeService.get().request(level, new HordeService.Request(target, size, tier, Optional.empty(), CAUSE));
            if (horde.isPresent()) return List.of();
        }
        return Director.evaluate(level, cluster, settings, pools, random, size, extra);
    }

    /**
     * The surge monsters still in the world that are not fighting withdraw: each leaves miasma in its region, and
     * {@code carryOver} of them come back with the next surge. Those fighting stay, no longer counted as the surge's.
     *
     * @return how many withdrew
     */
    public static int withdraw(MinecraftServer server, SurgeRules rules) {
        int withdrawn = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Mob mob : List.copyOf(DirectorIndex.in(level.dimension()))) {
                if (mob.isRemoved() || mob.isPassenger() || !mob.hasData(SURGE) || mob.getData(SURGE) == 0) continue;
                if (mob.getTarget() != null) {
                    mob.removeData(SURGE);
                    continue;
                }
                List<Entity> stack = mob.getSelfAndPassengers().toList();
                Regions.add(level, RegionPos.of(mob.blockPosition()), (float) (rules.miasmaPerWithdrawn() * stack.size()), 0);
                stack.forEach(Entity::discard);
                withdrawn += stack.size();
            }
        }
        SurgeClock c = clock(server);
        if (c != null) c.addDebt((int) Math.round(withdrawn * rules.carryOver()));
        if (withdrawn > 0) LOG.info("Surge: {} monster(s) withdrew; {} carried over", withdrawn, c == null ? 0 : c.debt());
        return withdrawn;
    }

    /** Director monsters that come in during the waves are the surge's. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        if (!DirectorIndex.isDirectors(mob) || mob.hasData(SURGE)) return;
        SurgeClock c = clock(level.getServer());
        if (c != null && c.phase() == SurgePhase.WAVE) mob.setData(SURGE, Math.max(1, c.surge()));
    }

    /** No sleeping in the dimensions cut into regions from the warning to the aftermath. */
    @SubscribeEvent
    static void onSleep(CanPlayerSleepEvent event) {
        ServerPlayer player = event.getEntity();
        if (!Regions.tracks(player.serverLevel()) || !keepsAwake(phase(player.server))) return;
        event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
        player.displayClientMessage(Component.translatable("apoc_raid.surge.no_sleep"), true);
    }

    static boolean keepsAwake(SurgePhase phase) {
        return phase == SurgePhase.WARNING || phase == SurgePhase.WAVE || phase == SurgePhase.EBB;
    }

    @SubscribeEvent
    static void onLogIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player.server, player);
    }

    /** Tells one player's client, or every client, where the clock stands. */
    static void sync(MinecraftServer server, @Nullable ServerPlayer only) {
        SurgeClock c = clock(server);
        if (c == null) return;
        long now = Regions.now(server);
        boolean on = RaidConfig.surge().enabled();
        SurgeSync payload = new SurgeSync(on ? c.phase() : SurgePhase.CALM, c.elapsed(now), c.length(), RaidConfig.regions().dimensions());
        // Only to clients that have apoc-raid: the payload is optional, so others joined without it.
        for (ServerPlayer player : only != null ? List.of(only) : server.getPlayerList().getPlayers()) {
            if (player.connection != null && player.connection.hasChannel(SurgeSync.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static List<ServerPlayer> surfacePlayers(MinecraftServer server) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) if (Regions.tracks(level)) out.addAll(surfacePlayers(level));
        return out;
    }

    private static List<ServerPlayer> surfacePlayers(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (p.isAlive() && !p.isSpectator()) out.add(p);
        return out;
    }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        clock = SurgeClock.of(event.getServer());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        clock = null;
    }
}
