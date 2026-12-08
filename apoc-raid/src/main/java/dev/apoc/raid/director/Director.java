package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The spawn director, M0 prototype (design doc: apoc-raid, spawn director and gate). Players near each other form a
 * cluster. Each cluster is looked at every 20-40 ticks (each draws its own interval, so clusters fall on different
 * ticks): its budget follows the number of active players, day or night, and the region's miasma and surge phase (from
 * {@link RegionQuery}; neutral until raid provides region state in M1) and the noise heat around it. Monsters from the
 * matching spawn pools appear 24-64 blocks away where no player sees them, leaning towards the hottest noise, within
 * the caps per cluster, region and server. Director monsters far from every player and doing nothing are reclaimed.
 *
 * <p>Nothing scans the world: players are read each tick only to see whose cluster is due, the director's own monsters
 * are kept in {@link DirectorIndex}, and spawn spots are probed a few blocks at a time.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Director {
    private static final Logger LOG = LogUtils.getLogger();

    public static final ResourceLocation CAUSE = ApocRaid.id("director");
    public static final SpawnOrigin ORIGIN = SpawnOrigin.of(SpawnOrigin.Kind.DIRECTOR, CAUSE);

    /** A spot this far off a player's line of sight (degrees) is out of view whatever stands between. */
    static final double VIEW_HALF_ANGLE = 70;
    private static final double VIEW_COS = Math.cos(Math.toRadians(VIEW_HALF_ANGLE));
    /** Players farther than this do not count as seeing a spawn. */
    static final double SIGHT_RANGE = 128;
    /** How far above and below the player a spawn spot is looked for. */
    static final int VERTICAL_REACH = 12;
    /** How often idle director monsters far from everyone are reclaimed. */
    static final int RECLAIM_EVERY_TICKS = 40;
    /** An idle player counts as this much of a player. */
    static final double IDLE_WEIGHT = 0.3;
    /** How often a spawn leans towards the hottest noise near the cluster, when there is one. */
    static final double NOISE_LEAN = 0.6;
    /** Director monsters this much beyond {@code maxDistance} from a cluster's players still count against it. */
    static final double COUNT_MARGIN = 16;

    /** When each player's cluster is next due, in server ticks. */
    private static final Map<UUID, Long> NEXT_LOOK = new HashMap<>();

    private Director() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (!RaidConfig.directorEnabled()) return;
        MinecraftServer server = event.getServer();
        DirectorSettings settings = RaidConfig.director();
        List<? extends String> dimensions = RaidConfig.directorDimensions();
        long now = server.getTickCount();
        for (ServerLevel level : server.getAllLevels()) {
            if (!dimensions.contains(level.dimension().location().toString())) continue;
            if (now % RECLAIM_EVERY_TICKS == 0) reclaim(level, settings);
            if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) continue;
            tick(level, activePlayers(level), settings, SpawnPools.all(), now, level.getRandom());
        }
    }

    /**
     * Looks at the clusters of {@code players} that are due at server tick {@code now}, and schedules the next look.
     * A player seen for the first time is scheduled within one interval.
     *
     * @return the monsters spawned
     */
    public static List<Mob> tick(ServerLevel level, List<ServerPlayer> players, DirectorSettings settings, List<SpawnPool> pools,
                                 long now, RandomSource random) {
        boolean anyDue = false;
        for (ServerPlayer player : players) {
            Long next = NEXT_LOOK.get(player.getUUID());
            if (next == null) NEXT_LOOK.put(player.getUUID(), now + random.nextInt(settings.maxInterval() + 1));
            else if (next <= now) anyDue = true;
        }
        if (!anyDue) return List.of();
        List<Mob> spawned = new ArrayList<>();
        for (List<ServerPlayer> cluster : clusters(players, Entity::position, settings.clusterRadius())) {
            if (cluster.stream().noneMatch(p -> NEXT_LOOK.getOrDefault(p.getUUID(), Long.MAX_VALUE) <= now)) continue;
            spawned.addAll(evaluate(level, cluster, settings, pools, random));
            long next = now + Mth.randomBetweenInclusive(random, settings.minInterval(), settings.maxInterval());
            for (ServerPlayer p : cluster) NEXT_LOOK.put(p.getUUID(), next);
        }
        return spawned;
    }

    /** Groups points whose chain of neighbours lies within {@code radius} of each other. */
    public static <T> List<List<T>> clusters(List<T> items, Function<T, Vec3> position, double radius) {
        double r2 = radius * radius;
        List<T> left = new ArrayList<>(items);
        List<List<T>> clusters = new ArrayList<>();
        while (!left.isEmpty()) {
            List<T> cluster = new ArrayList<>();
            Deque<T> open = new ArrayDeque<>();
            open.add(left.remove(0));
            while (!open.isEmpty()) {
                T at = open.poll();
                cluster.add(at);
                Vec3 p = position.apply(at);
                for (int i = left.size() - 1; i >= 0; i--) {
                    if (position.apply(left.get(i)).distanceToSqr(p) <= r2) open.add(left.remove(i));
                }
            }
            clusters.add(cluster);
        }
        return clusters;
    }

    /**
     * How many director monsters a cluster should have around it.
     *
     * @param players       players in the cluster
     * @param activePlayers the same, with idle players counting {@link #IDLE_WEIGHT}
     * @param heat          noise heat around the cluster
     */
    public static int budget(DirectorSettings settings, int players, double activePlayers, boolean night, RegionQuery.Info region,
                             double heat) {
        double perPlayer = night ? settings.perPlayerNight() : settings.perPlayerDay();
        double miasma = 1 + Mth.clamp(region.miasma(), 0, 100) / 100.0;
        double surge = switch (region.surge()) {
            case WAVE -> 3;
            case AFTERMATH -> 0.5;
            default -> 1;
        };
        double noise = 1 + Math.min(heat / 64.0, 1);
        long wanted = Math.round(perPlayer * activePlayers * miasma * surge * noise);
        return (int) Math.min(wanted, (long) settings.capPerPlayer() * players);
    }

    /** Looks at one cluster now: spawns what its budget and the caps allow. */
    public static List<Mob> evaluate(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                                     RandomSource random) {
        if (cluster.isEmpty()) return List.of();
        Vec3 centre = Vec3.ZERO;
        for (Player p : cluster) centre = centre.add(p.position());
        centre = centre.scale(1.0 / cluster.size());
        RegionQuery.Info region = RegionQuery.get().at(level, BlockPos.containing(centre));
        if (region.safeZone()) return List.of();

        boolean night = level.isNight();
        List<SpawnPool.Entry> entries = new ArrayList<>();
        for (SpawnPool pool : pools) {
            if (!pool.appliesIn(level.dimension(), region)) continue;
            for (SpawnPool.Entry e : pool.entries()) if (e.matches(night, region) && e.type().isPresent()) entries.add(e);
        }
        if (entries.isEmpty()) return List.of();

        long now = level.getServer().getTickCount();
        double reach = settings.maxDistance() + COUNT_MARGIN;
        double heat = NoiseHeat.heatNear(level.dimension(), centre, settings.clusterRadius() / 2 + settings.maxDistance(), now);
        int target = budget(settings, cluster.size(), activeWeight(cluster, settings), night, region, heat);

        int near = 0;
        Map<Long, Integer> perRegion = new HashMap<>();
        for (Mob mob : DirectorIndex.in(level.dimension())) {
            perRegion.merge(RegionPos.of(mob.blockPosition()).asLong(), 1, Integer::sum);
            if (cluster.stream().anyMatch(p -> p.distanceToSqr(mob) <= reach * reach)) near++;
        }
        int total = DirectorIndex.total();
        int room = Math.min(target - near, settings.maxSpawnsPerEvaluation());
        if (room <= 0) return List.of();

        Vec3 hotspot = NoiseHeat.hottestNear(level.dimension(), centre, settings.clusterRadius() / 2 + reach, now).orElse(null);
        List<Mob> spawned = new ArrayList<>();
        for (int pick = 0; pick < room && spawned.size() < room && total < settings.capServer(); pick++) {
            SpawnPool.Entry entry = pickEntry(entries, random);
            EntityType<?> type = entry.type().orElseThrow();
            Optional<BlockPos> first = findSpawnPos(level, cluster, type, settings, random, hotspot);
            if (first.isEmpty()) break; // nowhere out of sight right now; the next look tries again
            long key = RegionPos.of(first.get()).asLong();
            int count = Mth.randomBetweenInclusive(random, entry.minCount(), entry.maxCount());
            for (int i = 0; i < count && spawned.size() < room && total < settings.capServer(); i++) {
                if (perRegion.getOrDefault(key, 0) >= settings.capPerRegion()) break;
                BlockPos at = i == 0 ? first.get() : besides(level, first.get(), type, settings, random);
                if (at == null) continue;
                Mob mob = spawn(level, type, at, random);
                if (mob == null) continue;
                spawned.add(mob);
                perRegion.merge(key, 1, Integer::sum);
                total++;
            }
        }
        if (!spawned.isEmpty()) {
            LOG.debug("Director: {} player(s) at {}, budget {}, {} near, spawned {}", cluster.size(), BlockPos.containing(centre).toShortString(),
                    target, near, spawned.size());
        }
        return spawned;
    }

    private static double activeWeight(List<? extends Player> cluster, DirectorSettings settings) {
        long now = Util.getMillis();
        double weight = 0;
        for (Player p : cluster) {
            boolean idle = p instanceof ServerPlayer sp && now - sp.getLastActionTime() > settings.idleMillis();
            weight += idle ? IDLE_WEIGHT : 1;
        }
        return weight;
    }

    private static SpawnPool.Entry pickEntry(List<SpawnPool.Entry> entries, RandomSource random) {
        int sum = 0;
        for (SpawnPool.Entry e : entries) sum += e.weight();
        int roll = random.nextInt(sum);
        for (SpawnPool.Entry e : entries) {
            roll -= e.weight();
            if (roll < 0) return e;
        }
        return entries.get(entries.size() - 1);
    }

    /**
     * A spot for {@code type} between {@code minDistance} and {@code maxDistance} from one of the cluster's players, at
     * least {@code minDistance} from every player, seen by none, in a ticking chunk, outside safe zones. With a hot spot
     * the direction leans towards it.
     */
    public static Optional<BlockPos> findSpawnPos(ServerLevel level, List<? extends Player> cluster, EntityType<?> type,
                                                  DirectorSettings settings, RandomSource random, @Nullable Vec3 hotspot) {
        List<ServerPlayer> everyone = activePlayers(level);
        for (int attempt = 0; attempt < settings.spawnAttempts(); attempt++) {
            Player anchor = cluster.get(random.nextInt(cluster.size()));
            double angle = hotspot != null && random.nextDouble() < NOISE_LEAN
                    ? Math.atan2(hotspot.z - anchor.getZ(), hotspot.x - anchor.getX()) + (random.nextDouble() - 0.5) * Math.PI / 2
                    : random.nextDouble() * Math.PI * 2;
            double distance = settings.minDistance() + random.nextDouble() * (settings.maxDistance() - settings.minDistance());
            BlockPos ground = groundNear(level, type, Mth.floor(anchor.getX() + Math.cos(angle) * distance), anchor.getBlockY(),
                    Mth.floor(anchor.getZ() + Math.sin(angle) * distance));
            if (ground != null && fits(level, type, ground, cluster, everyone, settings)) return Optional.of(ground);
        }
        return Optional.empty();
    }

    /** A spot next to {@code first} for the next one of a group, or null. */
    private static @Nullable BlockPos besides(ServerLevel level, BlockPos first, EntityType<?> type, DirectorSettings settings,
                                              RandomSource random) {
        List<ServerPlayer> everyone = activePlayers(level);
        for (int attempt = 0; attempt < 4; attempt++) {
            BlockPos ground = groundNear(level, type, first.getX() + random.nextInt(5) - 2, first.getY(), first.getZ() + random.nextInt(5) - 2);
            if (ground != null && fits(level, type, ground, List.of(), everyone, settings)) return ground;
        }
        return null;
    }

    /** The highest spot within {@link #VERTICAL_REACH} of {@code y} in this column where {@code type} can stand, or null. */
    private static @Nullable BlockPos groundNear(ServerLevel level, EntityType<?> type, int x, int y, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
        if (!level.isPositionEntityTicking(at)) return null; // never load or spawn into chunks that are not running
        boolean anyPlacement = SpawnPlacements.getPlacementType(type) == SpawnPlacementTypes.NO_RESTRICTIONS;
        int top = Math.min(y + VERTICAL_REACH, level.getMaxBuildHeight() - 2);
        int bottom = Math.max(y - VERTICAL_REACH, level.getMinBuildHeight() + 1);
        for (int ay = top; ay >= bottom; ay--) {
            at.setY(ay);
            if (!SpawnPlacements.isSpawnPositionOk(type, level, at)) continue;
            if (anyPlacement && !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) continue;
            if (!level.noCollision(type.getSpawnAABB(x + 0.5, ay, z + 0.5))) continue;
            return at.immutable();
        }
        return null;
    }

    private static boolean fits(ServerLevel level, EntityType<?> type, BlockPos at, List<? extends Player> cluster,
                                List<ServerPlayer> everyone, DirectorSettings settings) {
        Vec3 feet = Vec3.atBottomCenterOf(at);
        double min2 = settings.minDistance() * settings.minDistance();
        double max2 = settings.maxDistance() * settings.maxDistance();
        if (!cluster.isEmpty() && cluster.stream().noneMatch(p -> p.distanceToSqr(feet) <= max2)) return false;
        for (Player p : everyone) if (p.distanceToSqr(feet) < min2) return false;
        for (Player p : cluster) if (p.distanceToSqr(feet) < min2) return false;
        for (Player p : everyone) if (seenBy(p, feet, type.getHeight())) return false;
        for (Player p : cluster) if (seenBy(p, feet, type.getHeight())) return false;
        return !RegionQuery.get().at(level, at).safeZone();
    }

    /**
     * Whether {@code player} would see something {@code height} tall standing at {@code feet}: within
     * {@link #SIGHT_RANGE}, within {@link #VIEW_HALF_ANGLE} of where they look, with a clear line to its feet or head.
     */
    public static boolean seenBy(Player player, Vec3 feet, double height) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = feet.add(0, height / 2, 0).subtract(eye);
        double distance = to.length();
        if (distance > SIGHT_RANGE) return false;
        if (distance > 1e-3 && player.getViewVector(1).dot(to) / distance < VIEW_COS) return false;
        return clear(player, eye, feet.add(0, 0.2, 0)) || clear(player, eye, feet.add(0, Math.max(height - 0.1, 0.2), 0));
    }

    private static boolean clear(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType()
                == HitResult.Type.MISS;
    }

    /** Creates, marks, finalizes and adds one director monster; null if it cannot or another mod cancelled it. */
    static @Nullable Mob spawn(ServerLevel level, EntityType<?> type, BlockPos at, RandomSource random) {
        if (!(type.create(level) instanceof Mob mob)) return null;
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360, 0);
        // Marked before anything sees it, so the spawn gate and every other listener knows it is the director's.
        SpawnOrigin.mark(mob, ORIGIN);
        // Finalized as a natural spawn: the director stands in for natural spawning (equipment, variants, jockeys).
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(at), MobSpawnType.NATURAL, null);
        if (mob.isSpawnCancelled() || !level.tryAddFreshEntityWithPassengers(mob)) return null;
        return mob;
    }

    /**
     * Removes the director's monsters in {@code level} that are farther than {@code reclaimDistance} from every player,
     * have no target and were not made persistent (a name tag, picked-up loot).
     *
     * @return how many were removed
     */
    public static int reclaim(ServerLevel level, DirectorSettings settings) {
        List<ServerPlayer> players = activePlayers(level);
        double far2 = settings.reclaimDistance() * settings.reclaimDistance();
        int removed = 0;
        for (Mob mob : List.copyOf(DirectorIndex.in(level.dimension()))) {
            if (mob.isRemoved() || mob.getTarget() != null || mob.isPersistenceRequired()) continue;
            boolean near = false;
            for (Player p : players) {
                if (p.distanceToSqr(mob) < far2) {
                    near = true;
                    break;
                }
            }
            if (!near) {
                mob.discard();
                removed++;
            }
        }
        return removed;
    }

    private static List<ServerPlayer> activePlayers(ServerLevel level) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (p.isAlive() && !p.isSpectator()) players.add(p);
        return players;
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        NEXT_LOOK.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        NEXT_LOOK.clear();
        NoiseHeat.clear();
        DirectorIndex.clear();
    }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        if (!RaidConfig.directorEnabled()) {
            LOG.info("Spawn director is off (director.enabled in apoc_raid-server.toml)");
            return;
        }
        List<SpawnPool> pools = SpawnPools.all();
        LOG.info("Spawn director on in {} with {} spawn pool(s), {} entries", RaidConfig.directorDimensions(), pools.size(),
                pools.stream().mapToInt(p -> p.entries().size()).sum());
    }
}
