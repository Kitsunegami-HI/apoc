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
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.Pressure;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.director.SpawnPools;
import dev.apoc.raid.region.Regions;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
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
 * {@link SurgeEvent}s (the lib runs the {@code #apoc:hooks/surge/*} function tags on them) after raid has done its own
 * part. What raid does with it:
 * <ul>
 * <li>warning: a message and a horn for everyone in the dimensions cut into regions; sleepers wake, and nobody sleeps
 *     there until the aftermath; clients fade in the fog and sky;
 * <li>waves, every 45 seconds: each cluster of players gets a visit, a few clusters a tick: a horde from apoc-mobs
 *     ({@link HordeService}), or without it bursts from the director; both only where the director's vetoes allow. The
 *     director's budget is tripled meanwhile (it reads the phase from {@link RegionQuery});
 * <li>end of the ebb: the hordes apoc-mobs started for the waves are called back ({@link HordeService#dismiss}); surge
 *     monsters not fighting and not anyone's withdraw; half of them are owed in the region they
 *     withdrew from, to later waves visiting players there, which bring them above the budget as far as there is room
 *     (what does not come stays owed: no region is settled while nobody is in it), and each leaves miasma in its region;
 * <li>aftermath: every region's epoch ticks over; the director's budget is halved; the fog clears.
 * </ul>
 * Switched off in the config, the clock stands still and the clients see the calm; switched on again, it goes on
 * where it stood.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Surges {
    private static final Logger LOG = LogUtils.getLogger();
    public static final ResourceLocation CAUSE = ApocRaid.id("surge");
    /** Clusters a wave visits per tick at most; the rest wait their turn. */
    static final int VISITS_PER_TICK = 2;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On director monsters spawned during a surge's waves: which surge. Saved with them. */
    public static final Supplier<AttachmentType<Integer>> SURGE = ATTACHMENTS.register("surge",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT, n -> n != 0).build());

    private static volatile @Nullable SurgeClock clock;
    /** For the GameTests: hordes from this instead of apoc-mobs (there is none there); null for the lib's service. */
    private static @Nullable HordeService testHordes;
    /** The clusters this wave has still to visit, in turn. */
    private static final Deque<Visit> VISITS = new ArrayDeque<>();
    /** Whether the clients were last told the clock is on; null before the first tick. */
    private static @Nullable Boolean syncedOn;

    /**
     * One cluster's part of a wave, still to come.
     *
     * @param region the region the cluster stood in as the wave came ({@code RegionPos.asLong}): what was carried over
     *               there is what it brings back
     * @param wanted monsters still to bring
     * @param share  how many of them may come above the budget in all (its part of what earlier surges carried over)
     * @param paid   how many of those came already (they count among the monsters near the cluster now)
     */
    record Visit(ResourceKey<Level> dimension, long region, List<UUID> players, int wanted, int share, int paid) {}

    private Surges() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(SurgeSync.TYPE, SurgeSync.STREAM_CODEC, (payload, context) ->
                        context.enqueueWork(() -> SurgeSky.receive(payload))));
    }

    /** For the GameTests: hordes come from {@code hordes} as if apoc-mobs provided it; null to go back to the service. */
    public static void setTestHordes(@Nullable HordeService hordes) {
        testHordes = hordes;
    }

    static boolean hordesPresent() {
        return testHordes != null || ApocServices.present(HordeService.KEY);
    }

    public static HordeService hordes() {
        HordeService h = testHordes;
        return h != null ? h : HordeService.get();
    }

    /** Where the clock stands; calm while it is off or before the server has started. */
    public static SurgePhase phase(MinecraftServer server) {
        SurgeClock c = clock(server);
        return c == null || !RaidConfig.surge().enabled() ? SurgePhase.CALM : c.phase();
    }

    /**
     * Where the clock stands, for commands and tests.
     *
     * @param inSeason which surge of its season it is, or the last was, from 1
     * @param left     active ticks left in the phase
     */
    public record Status(SurgePhase phase, int surge, int inSeason, int wave, int debt, long left) {}

    public static Status status(MinecraftServer server) {
        SurgeClock c = clock(server);
        if (c == null) return new Status(SurgePhase.CALM, 0, 0, 0, 0, 0);
        return new Status(phase(server), c.surge(), RaidConfig.surge().inSeason(c.surge()), c.wave(), c.debt(), c.left(Regions.now(server)));
    }

    /** How large the waves are now, next to those of a season's first surge; 1 while there are none. */
    public static double scale(MinecraftServer server) {
        SurgeClock c = clock(server);
        return c == null || phase(server) != SurgePhase.WAVE ? 1 : RaidConfig.surge().scale(c.surge());
    }

    /**
     * A calm of the surge clock: which (the number of surges before it), and when it began and ends, in active ticks.
     * The map's other disasters are fitted into it.
     */
    public record Calm(int number, long start, long end) {}

    /** The calm the clock stands in; empty while a surge is on, the clock is off, or before the server has started. */
    public static Optional<Calm> calm(MinecraftServer server) {
        SurgeClock c = clock(server);
        if (c == null || !RaidConfig.surge().enabled() || c.phase() != SurgePhase.CALM) return Optional.empty();
        long now = Regions.now(server);
        return Optional.of(new Calm(c.surge(), now - c.elapsed(now), now + c.left(now)));
    }

    /** Between two surges' ends, how long since the last and until the next; empty while the clock is off, or before the server has started. */
    public static Optional<RegionQuery.Cycle> cycle(MinecraftServer server) {
        SurgeClock c = clock(server);
        return c == null || !RaidConfig.surge().enabled() ? Optional.empty() : Optional.of(c.cycle(Regions.now(server), RaidConfig.surge()));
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
        MinecraftServer server = event.getServer();
        SurgeRules rules = RaidConfig.surge();
        SurgeClock c = clock(server);
        if (!rules.enabled()) {
            VISITS.clear(); // the clock stands still; SurgeClock.advance takes the gap as a pause
        } else if (c != null) {
            apply(server, c.advance(Regions.now(server), rules, server.overworld().getRandom()));
            visit(server, VISITS_PER_TICK, RaidConfig.director());
        }
        if (!Objects.equals(syncedOn, rules.enabled())) {
            // Switched off, the clients see the calm; on again (after the clock has moved past the pause), its phase.
            syncedOn = rules.enabled();
            sync(server, null);
        }
    }

    /** Begins {@code to} now, whatever the phase (an admin's command); returns what happened. */
    public static List<SurgeClock.Step> force(MinecraftServer server, SurgePhase to) {
        SurgeClock c = clock(server);
        if (c == null) return List.of();
        List<SurgeClock.Step> steps = c.force(to, Regions.now(server), RaidConfig.surge(), server.overworld().getRandom());
        apply(server, steps);
        return steps;
    }

    /** Does what each step means, then tells everyone: listeners see the epoch, the withdrawal and the wave already done. */
    static void apply(MinecraftServer server, List<SurgeClock.Step> steps) {
        for (SurgeClock.Step step : steps) {
            if (step instanceof SurgeClock.Step.Phase p) {
                enter(server, p);
                NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, p.from(), p.to(), RaidConfig.surge().inSeason(p.surge())));
                sync(server, null);
                LOG.info("Surge {}: {} -> {}", p.surge(), p.from().getSerializedName(), p.to().getSerializedName());
            } else if (step instanceof SurgeClock.Step.Wave w) {
                wave(server, RaidConfig.director());
                NeoForge.EVENT_BUS.post(new SurgeEvent.Wave(server, w.index()));
            }
        }
    }

    private static void enter(MinecraftServer server, SurgeClock.Step.Phase p) {
        SurgeRules rules = RaidConfig.surge();
        if (p.to() != SurgePhase.WAVE) VISITS.clear(); // the waves are over: what they had not brought yet does not come
        switch (p.to()) {
            case WARNING -> {
                for (ServerPlayer player : surfacePlayers(server)) {
                    if (player.isSleeping()) player.stopSleepInBed(true, true);
                    player.sendSystemMessage(Component.translatable("apoc_raid.surge.warning"));
                    if (rules.peaceAfter(p.surge())) player.sendSystemMessage(Component.translatable("apoc_raid.surge.last"));
                    player.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 64, 1);
                }
            }
            case WAVE -> tell(server, "apoc_raid.surge.wave");
            case EBB -> tell(server, "apoc_raid.surge.ebb");
            case AFTERMATH -> {
                if (p.from() == SurgePhase.EBB) withdraw(server, rules);
                Regions.endSurge(server);
                tell(server, rules.peaceAfter(p.surge()) ? "apoc_raid.surge.peace" : "apoc_raid.surge.aftermath");
            }
            case CALM -> {}
        }
    }

    private static void tell(MinecraftServer server, String key) {
        for (ServerPlayer player : surfacePlayers(server)) player.sendSystemMessage(Component.translatable(key));
    }

    /**
     * One wave: each cluster of players in the dimensions cut into regions where natural spawning runs gets a visit of
     * {@code waveSpawnsPerPlayer} per player, times how large this surge is in its season, each player weighed by their difficulty, how long they have stayed out and
     * the world's setting ({@link Pressure#factor}), plus what earlier surges carried over in the region it stands in: at
     * most {@code waveSpawnsPerPlayer} per player in it (times their difficulty's count factor) each wave, the clusters of
     * one region taking it in turn. The first {@link #VISITS_PER_TICK} come now, the rest over the next ticks; what the
     * last wave had not brought yet gives way.
     */
    public static void wave(MinecraftServer server, DirectorSettings settings) {
        VISITS.clear();
        SurgeClock c = clock(server);
        double radius = settings.clusterRadius();
        double perPlayer = RaidConfig.surge().waveSpawnsPerPlayer() * scale(server);
        DifficultyRules rules = RaidConfig.difficulty();
        // What each region still owes to this wave's visits, as they take it.
        Map<ResourceKey<Level>, Map<Long, Integer>> owed = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (!Regions.tracks(level) || !Director.mobsSpawn(level)) continue;
            for (List<ServerPlayer> cluster : Director.clusters(surfacePlayers(level), Entity::position, radius)) {
                double wanted = 0;
                double mostOwed = 0;
                for (ServerPlayer p : cluster) {
                    wanted += perPlayer * Pressure.factor(p);
                    mostOwed += perPlayer * rules.countFactor(PlayerDifficulty.breakdown(p, rules).d());
                }
                long region = RegionPos.of(centre(cluster)).asLong();
                Map<Long, Integer> left = owed.computeIfAbsent(level.dimension(), d -> new HashMap<>());
                int debt = left.computeIfAbsent(region, r -> c == null ? 0 : c.debt(level.dimension(), r));
                int share = Math.min(debt, (int) Math.round(mostOwed));
                left.put(region, debt - share);
                VISITS.add(new Visit(level.dimension(), region, cluster.stream().map(Entity::getUUID).toList(),
                        (int) Math.round(wanted) + share, share, 0));
            }
        }
        visit(server, VISITS_PER_TICK, settings);
    }

    /** Where a cluster's players stand, on average. */
    static BlockPos centre(List<? extends Player> cluster) {
        Vec3 centre = Vec3.ZERO;
        for (Player p : cluster) centre = centre.add(p.position());
        return BlockPos.containing(centre.scale(1.0 / cluster.size()));
    }

    /** How many visits of this wave are still waiting their turn. */
    public static int waiting() {
        return VISITS.size();
    }

    /**
     * Makes up to {@code count} of the waiting visits. The carry-over is paid off by what came above the budget only; a
     * visit that brought something and wants more goes to the back of the queue, one that brought nothing is done.
     */
    public static void visit(MinecraftServer server, int count, DirectorSettings settings) {
        SurgeClock c = clock(server);
        for (int i = 0; i < count && !VISITS.isEmpty(); i++) {
            Visit v = VISITS.poll();
            ServerLevel level = server.getLevel(v.dimension());
            if (level == null || !Director.mobsSpawn(level)) continue; // turned peaceful, or doMobSpawning off, since the wave began
            List<ServerPlayer> cluster = new ArrayList<>();
            for (UUID id : v.players()) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null && p.level() == level && p.isAlive() && !p.isSpectator()) cluster.add(p);
            }
            // What this visit brought above the budget is near the cluster now, so the allowance counts it again.
            int extra = Math.min(v.share(), v.paid() + (c == null ? 0 : c.debt(v.dimension(), v.region())));
            Burst b = burst(level, cluster, settings, SpawnPools.all(), level.getRandom(), v.wanted(), extra);
            int paid = Math.min(b.aboveBudget(), v.share() - v.paid());
            if (c != null) paid = c.payDebt(v.dimension(), v.region(), paid);
            int wanted = v.wanted() - b.spawned().size();
            if (!b.horde() && !b.spawned().isEmpty() && wanted > 0) {
                VISITS.add(new Visit(v.dimension(), v.region(), v.players(), wanted, v.share(), v.paid() + paid));
            }
        }
    }

    /**
     * What one look of a wave brought: a horde (apoc-mobs took the request, for all of it), or the director's monsters.
     *
     * @param aboveBudget how many of the {@code extra} it was allowed came (all of them, for a horde)
     */
    public record Burst(boolean horde, List<Mob> spawned, int aboveBudget) {
        static final Burst NONE = new Burst(false, List.of(), 0);
    }

    /**
     * One look of a wave around one cluster (the wave has already left out levels where natural spawning is off). Nothing
     * comes where the director's vetoes say no at the cluster's centre ({@link Director#visitVeto}, in its order:
     * spawn-monsters, the director's switch and dimensions, no-spawn zones, safe zones; the camp under the ark is no
     * reason: players there are visited, and what comes is placed outside it). Else a horde for all of {@code wanted} if
     * apoc-mobs takes the request, or the director spawns up to {@code wanted} ({@code maxSpawnsPerEvaluation} in this
     * look at most), {@code extra} of them allowed above its budget.
     */
    public static Burst burst(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                              RandomSource random, int wanted, int extra) {
        return burst(level, cluster, settings, pools, random, wanted, extra, CAUSE);
    }

    /** {@link #burst}, asking for the horde as {@code cause} (a surge's wave, a pursuit). */
    public static Burst burst(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                              RandomSource random, int wanted, int extra, ResourceLocation cause) {
        if (wanted <= 0 || cluster.isEmpty()) return Burst.NONE;
        BlockPos target = centre(cluster);
        if (Director.visitVeto(level.getServer().isSpawningMonsters(), settings, level, target) != Director.Veto.NONE) {
            return Burst.NONE;
        }
        if (hordesPresent()) {
            int tier = RegionQuery.get().at(level, target).tier();
            // The horde follows the cluster's players and breaks up once none of them is near (lib 1.2.0, #110).
            List<UUID> following = cluster.stream().map(Entity::getUUID).toList();
            SurgeClock c = clock(level.getServer());
            Optional<ResourceLocation> profile = Optional.empty();
            if (cause.equals(CAUSE) && c != null && c.lastWave() && RaidConfig.surge().peaceAfter(c.surge())) {
                String name = RaidConfig.LAST_WAVE_PROFILE.get();
                if (!name.isEmpty()) profile = Optional.of(ResourceLocation.parse(name));
            }
            Optional<UUID> horde = hordes().request(level, new HordeService.Request(target, wanted, tier, profile, cause), following);
            if (horde.isPresent()) {
                if (c != null && cause.equals(CAUSE)) c.addHorde(level.dimension(), horde.get()); // a wave's: called back at the ebb
                return new Burst(true, List.of(), Math.max(0, extra));
            }
        }
        int max = Math.min(wanted, settings.maxSpawnsPerEvaluation());
        Director.Look look = Director.look(level, cluster, settings, pools, random, max, Math.max(0, extra));
        return new Burst(false, look.spawned(), look.aboveBudget());
    }

    /**
     * The surge monsters still in the world withdraw, each with what rides it, unless one of them is fighting or the
     * stack is someone's (named, on a leash, made persistent, owned, or carrying something that is not the director's:
     * a player, say); those stay, no longer the surge's. Each that withdraws leaves miasma in its region, and
     * {@code carryOver} of them (rounded once, {@link SurgeRules#carried}) are owed in the regions they withdrew from, to
     * later waves that visit there, up to the director's {@code capPerRegion} in each.
     *
     * @return how many withdrew
     */
    public static int withdraw(MinecraftServer server, SurgeRules rules) {
        int withdrawn = 0;
        SurgeClock c = clock(server);
        List<ResourceKey<Level>> dimensions = new ArrayList<>();
        List<Long> regions = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            Map<Long, Integer> byRegion = new LinkedHashMap<>();
            for (Mob mob : List.copyOf(DirectorIndex.in(level.dimension()))) {
                if (mob.isRemoved() || mob.isPassenger() || !mob.hasData(SURGE) || mob.getData(SURGE) == 0) continue;
                List<Entity> stack = mob.getSelfAndPassengers().toList();
                boolean fighting = stack.stream().anyMatch(e -> e instanceof Mob m && m.getTarget() != null);
                if (fighting || !stack.stream().allMatch(e -> e instanceof Mob m && DirectorIndex.isDirectors(m) && Director.unclaimed(m, m == mob))) {
                    stack.forEach(e -> e.removeData(SURGE));
                    continue;
                }
                RegionPos region = RegionPos.of(mob.blockPosition());
                Regions.add(level, region, (float) (rules.miasmaPerWithdrawn() * stack.size()), 0);
                byRegion.merge(region.asLong(), stack.size(), Integer::sum);
                stack.forEach(Entity::discard);
                withdrawn += stack.size();
            }
            byRegion.forEach((region, n) -> {
                dimensions.add(level.dimension());
                regions.add(region);
                counts.add(n);
            });
        }
        if (c != null) {
            int[] owed = rules.carried(counts.stream().mapToInt(Integer::intValue).toArray());
            int cap = RaidConfig.director().capPerRegion();
            for (int i = 0; i < owed.length; i++) c.addDebt(dimensions.get(i), regions.get(i), owed[i], cap);
        }
        if (withdrawn > 0) LOG.info("Surge: {} monster(s) withdrew; {} carried over in all", withdrawn, c == null ? 0 : c.debt());
        // apoc-mobs' hordes for the waves are called back too; what is left of them is apoc-mobs' to count.
        if (c != null) {
            Map<UUID, ResourceKey<Level>> called = c.takeHordes();
            called.forEach((id, dimension) -> {
                ServerLevel level = server.getLevel(dimension);
                if (level != null) hordes().dismiss(level, id);
            });
            if (!called.isEmpty()) LOG.info("Surge: {} horde(s) called back", called.size());
        }
        return withdrawn;
    }

    /** What is owed in the region at {@code pos}, for commands and tests. */
    public static int debtAt(ServerLevel level, BlockPos pos) {
        SurgeClock c = clock(level.getServer());
        return c == null ? 0 : c.debt(level.dimension(), RegionPos.of(pos).asLong());
    }

    /** Lets go of what is owed in the region at {@code pos} (for tests, which leave the server as they found it); returns how much. */
    public static int forgive(ServerLevel level, BlockPos pos) {
        SurgeClock c = clock(level.getServer());
        return c == null ? 0 : c.payDebt(level.dimension(), RegionPos.of(pos).asLong(), Integer.MAX_VALUE);
    }

    /** Director monsters that come in during the waves are the surge's. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) return;
        if (!DirectorIndex.isDirectors(mob) || mob.hasData(SURGE)) return;
        SurgeClock c = clock(level.getServer());
        if (c != null && phase(level.getServer()) == SurgePhase.WAVE) mob.setData(SURGE, Math.max(1, c.surge()));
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

    /** Tells one player's client, or every client, where the clock stands (the calm, while it is off). */
    static void sync(MinecraftServer server, @Nullable ServerPlayer only) {
        SurgeClock c = clock(server);
        if (c == null) return;
        long now = Regions.now(server);
        boolean on = RaidConfig.surge().enabled();
        SurgeSync payload = on ? new SurgeSync(c.phase(), c.elapsed(now), c.length(), RaidConfig.surge().inSeason(c.surge()), RaidConfig.surge().season().surges(), RaidConfig.regions().dimensions())
                : new SurgeSync(SurgePhase.CALM, 0, 1, 0, 0, RaidConfig.regions().dimensions());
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
        VISITS.clear();
        syncedOn = null;
    }
}
