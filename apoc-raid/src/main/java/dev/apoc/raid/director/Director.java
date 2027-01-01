package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.RaidSounds;
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.RegionalDifficulty;
import dev.apoc.raid.disaster.DisasterEffect;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.surge.Surges;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The spawn director, M0 prototype (design doc: apoc-raid, spawn director and gate). Players near each other form a
 * cluster. Each cluster is looked at every 20-40 ticks (each draws its own interval, so clusters fall on different
 * ticks): its budget follows its active players, each weighed by their own difficulty, how long they have stayed out and
 * the world's setting ({@link Pressure}), day or night, and the region's miasma and surge phase (from {@link RegionQuery})
 * and the noise heat around it. Monsters from the matching spawn pools appear 24-64 blocks away where no player sees them
 * (monsters, by default, only where block light allows monster spawns; other mods can refuse a spot), around the players
 * by their share and leaning towards the hottest noise, within the caps per cluster, region and server; around newcomers
 * the pools are read as if miasma were lower and fewer elites come. Director monsters far from every player and not
 * fighting one are reclaimed.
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
    public static final double SIGHT_RANGE = 128;
    /** How far above and below the player a spawn spot is looked for. */
    static final int VERTICAL_REACH = 12;
    /** How often idle director monsters far from everyone are reclaimed. */
    static final int RECLAIM_EVERY_TICKS = 40;
    /** How often a spawn leans towards the hottest noise near the cluster, when there is one. */
    static final double NOISE_LEAN = 0.6;
    /** Director monsters this much beyond {@code maxDistance} from a cluster's players still count against it. */
    static final double COUNT_MARGIN = 16;

    /** How loud an entry's entrance sound is (vanilla's volume; 4 carries about 64 blocks). */
    static final float ENTRANCE_VOLUME = 4;
    /** The roles with a cap per region. */
    private static final List<SpawnPool.Role> CAPPED = List.of(SpawnPool.Role.ELITE, SpawnPool.Role.BOSS);
    /** Picks in a row that find no spot before a look gives up. */
    static final int MAX_MISSES = 3;

    /** When each player's cluster is next due, in server ticks. */
    private static final Map<UUID, Long> NEXT_LOOK = new HashMap<>();

    private Director() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        DirectorSettings settings = RaidConfig.director();
        if (!settings.enabled()) return;
        long now = server.getTickCount();
        for (ServerLevel level : server.getAllLevels()) {
            if (!settings.dimensions().contains(level.dimension().location())) continue;
            if (now % RECLAIM_EVERY_TICKS == 0) reclaim(level, settings);
            if (!mobsSpawn(level)) continue;
            tick(level, activePlayers(level), settings, SpawnPools.all(), now, level.getRandom());
        }
    }

    /**
     * Looks at the clusters of {@code players} that are due at server tick {@code now}, and schedules the next look.
     * A player seen for the first time is scheduled within one interval.
     */
    public static Looks tick(ServerLevel level, List<ServerPlayer> players, DirectorSettings settings, List<SpawnPool> pools,
                             long now, RandomSource random) {
        boolean anyDue = false;
        for (ServerPlayer player : players) {
            Long next = NEXT_LOOK.get(player.getUUID());
            if (next == null) NEXT_LOOK.put(player.getUUID(), now + random.nextInt(settings.maxInterval() + 1));
            else if (next <= now) anyDue = true;
        }
        if (!anyDue) return Looks.NONE;
        int looked = 0;
        List<Mob> spawned = new ArrayList<>();
        for (List<ServerPlayer> cluster : clusters(players, Entity::position, settings.clusterRadius())) {
            if (cluster.stream().noneMatch(p -> NEXT_LOOK.getOrDefault(p.getUUID(), Long.MAX_VALUE) <= now)) continue;
            looked++;
            spawned.addAll(evaluate(level, cluster, settings, pools, random));
            long next = now + Mth.randomBetweenInclusive(random, settings.minInterval(), settings.maxInterval());
            for (ServerPlayer p : cluster) NEXT_LOOK.put(p.getUUID(), next);
        }
        return new Looks(looked, spawned);
    }

    /** What one tick did: how many clusters it looked at, and what those looks spawned (a look may spawn nothing). */
    public record Looks(int clusters, List<Mob> spawned) {
        static final Looks NONE = new Looks(0, List.of());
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
     * How many director monsters a cluster of plain players should have around it.
     *
     * @param players       players in the cluster
     * @param activePlayers the same, with idle players counting 0.3
     * @param heat          noise heat around the cluster
     */
    public static int budget(DirectorSettings settings, int players, double activePlayers, boolean night, RegionQuery.Info region,
                             double heat) {
        return budget(settings, activePlayers, players, night, region, heat, 1);
    }

    /**
     * How many director monsters a cluster should have around it, its players weighed by {@link Pressure}: the budget
     * counts {@code pressure.count()} players, the cap per player {@code pressure.capacity()}.
     */
    public static int budget(DirectorSettings settings, Pressure pressure, boolean night, RegionQuery.Info region, double heat) {
        return budget(settings, pressure.count(), pressure.capacity(), night, region, heat, 1);
    }

    /** ...times {@code weather} (a disaster's, before the cap). */
    private static int budget(DirectorSettings settings, double count, double capacity, boolean night, RegionQuery.Info region,
                              double heat, double weather) {
        double perPlayer = night ? settings.perPlayerNight() : settings.perPlayerDay();
        double miasma = 1 + Mth.clamp(region.miasma(), 0, 100) / 100.0;
        double surge = switch (region.surge()) {
            case WAVE -> 3;
            case AFTERMATH -> 0.5;
            default -> 1;
        };
        double noise = 1 + Math.min(heat / 64.0, 1);
        long wanted = Math.round(perPlayer * count * miasma * surge * noise * Math.max(0, weather));
        return (int) Math.min(wanted, Math.round(settings.capPerPlayer() * capacity));
    }

    /**
     * Why the director may not spawn {@code type} at {@code at}, by the first of these that says no (each alone is enough):
     * <ol>
     * <li>the server's {@code spawn-monsters} (monsters only);
     * <li>the director's switches: {@code enabled}, then {@code dimensions};
     * <li>a spawn zone, the config's or the admins' ({@link SpawnZones}), says yes, and the next two are not asked;
     * <li>no-spawn zones: the config's, the admins', the camp's, the safehouses' and those under some buildings, then the
     *     safe zones regions report;
     * <li>the spot itself, checked by {@link #findSpawnPos} afterwards (ground, distance, sight, light, shut-in spaces,
     *     other mods' {@code PositionCheck}).
     * </ol>
     *
     * @param serverSpawnsMonsters the server's {@code spawn-monsters}
     */
    public static Veto veto(boolean serverSpawnsMonsters, DirectorSettings settings, ServerLevel level, EntityType<?> type, BlockPos at) {
        return veto(serverSpawnsMonsters, settings, level, type.getCategory(), at);
    }

    /** {@link #veto} for anything of {@code category}: a surge's horde asks it for {@link MobCategory#MONSTER}. */
    public static Veto veto(boolean serverSpawnsMonsters, DirectorSettings settings, ServerLevel level, MobCategory category, BlockPos at) {
        return veto(serverSpawnsMonsters, settings, level, category, at, true);
    }

    /**
     * {@link #veto} for a visit (a surge's wave, a pursuit) to players standing at {@code at}: the same, except that the
     * camp under the ark, the safehouses and the undergrounds that are to be quiet do not turn it away. They are no-spawn
     * zones, not places players cannot be reached (decided items 37 and 51): what comes is still placed outside and walks in.
     */
    public static Veto visitVeto(boolean serverSpawnsMonsters, DirectorSettings settings, ServerLevel level, BlockPos at) {
        return veto(serverSpawnsMonsters, settings, level, MobCategory.MONSTER, at, false);
    }

    private static Veto veto(boolean serverSpawnsMonsters, DirectorSettings settings, ServerLevel level, MobCategory category, BlockPos at,
                             boolean camp) {
        Veto off = switches(serverSpawnsMonsters, settings, level, category);
        if (off != Veto.NONE || SpawnZones.allow(level, at, settings.spawnZones())) return off;
        if (SpawnZones.forbid(level, at, settings.noSpawnZones(), camp)) return Veto.NO_SPAWN_ZONE;
        if (settings.respectSafeZones() && RegionQuery.get().at(level, at).safeZone()) return Veto.SAFE_ZONE;
        return Veto.NONE;
    }

    /** The vetoes that are switches, whatever the place. */
    static Veto switches(boolean serverSpawnsMonsters, DirectorSettings settings, ServerLevel level, MobCategory category) {
        if (!serverSpawnsMonsters && category == MobCategory.MONSTER) return Veto.SERVER_NO_MONSTERS;
        if (!settings.enabled()) return Veto.DIRECTOR_OFF;
        return settings.dimensions().contains(level.dimension().location()) ? Veto.NONE : Veto.DIMENSION_OFF;
    }

    /** What stopped a spawn, highest first; {@link #NONE} if nothing above the spot's own checks did. */
    public enum Veto {
        NONE, SERVER_NO_MONSTERS, DIRECTOR_OFF, DIMENSION_OFF, NO_SPAWN_ZONE, SAFE_ZONE
    }

    /** Whether natural spawning runs in {@code level} at all: not peaceful, and doMobSpawning on. */
    public static boolean mobsSpawn(ServerLevel level) {
        return level.getDifficulty() != Difficulty.PEACEFUL && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }

    /** Looks at one cluster now: spawns what its budget and the caps allow. */
    public static List<Mob> evaluate(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                                     RandomSource random) {
        return evaluate(level, cluster, settings, pools, random, settings.maxSpawnsPerEvaluation(), 0);
    }

    /**
     * Looks at one cluster now, as the plain {@code evaluate}
     * does, but spawning up to {@code maxSpawns} in this look and allowing {@code extra} above the budget: a surge's wave,
     * with what the last surge left over. The caps per region and on the server still hold.
     */
    public static List<Mob> evaluate(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                                     RandomSource random, int maxSpawns, int extra) {
        return look(level, cluster, settings, pools, random, maxSpawns, extra, RaidConfig.roles()).spawned();
    }

    /** {@code evaluate} with the roles' shares and caps given ({@link DirectorRoles}). */
    public static List<Mob> evaluate(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                                     RandomSource random, int maxSpawns, int extra, DirectorRoles roles) {
        return look(level, cluster, settings, pools, random, maxSpawns, extra, roles).spawned();
    }

    /**
     * What one look did: what it spawned, and how many of those came above the budget (out of the {@code extra} it was
     * given): the budget's room is filled first, so only spawns past it count.
     */
    public record Look(List<Mob> spawned, int aboveBudget) {
        static final Look NONE = new Look(List.of(), 0);
    }

    /** {@link #evaluate}, telling how much of the {@code extra} it used. */
    public static Look look(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                            RandomSource random, int maxSpawns, int extra) {
        return look(level, cluster, settings, pools, random, maxSpawns, extra, RaidConfig.roles());
    }

    /**
     * The look itself, with the roles' shares and caps given ({@link DirectorRoles}): each pick draws a role by its
     * share among the entries that fit now (time, miasma, surge phase) and whose capped roles are not full in the
     * cluster's region, then an entry of it by weight; the spot must suit the entry's {@code indoor}; elites and bosses
     * stop at their cap in the spot's region, whether the entry or the mob's type ({@code #apoc:elite}, {@code #apoc:boss})
     * makes them one.
     */
    public static Look look(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                            RandomSource random, int maxSpawns, int extra, DirectorRoles roles) {
        return look(level, cluster, settings, pools, random, maxSpawns, extra, roles, MobSpawnType.NATURAL);
    }

    /**
     * {@link #look}, the monsters checked and finalized as {@code spawnType}: {@code NATURAL} for the director's own
     * looks and visits, where it stands in for natural spawning; {@code REINFORCEMENT} when it answers a leader's call
     * ({@link Reinforcements}), as vanilla's zombies' reinforcements are (apoc-mobs' infected do not lie dormant then).
     */
    public static Look look(ServerLevel level, List<? extends Player> cluster, DirectorSettings settings, List<SpawnPool> pools,
                            RandomSource random, int maxSpawns, int extra, DirectorRoles roles, MobSpawnType spawnType) {
        if (cluster.isEmpty() || !settings.enabled() || !settings.dimensions().contains(level.dimension().location())) return Look.NONE;
        Vec3 centre = Vec3.ZERO;
        for (Player p : cluster) centre = centre.add(p.position());
        centre = centre.scale(1.0 / cluster.size());
        RegionQuery.Info region = RegionQuery.get().at(level, BlockPos.containing(centre));
        // The further out, the more of them, and the worse.
        FarOut far = RaidConfig.farOut();
        return look(level, cluster, centre, region, far.widen(settings, region.tier()), pools, random, far.spawns(maxSpawns, region.tier()), extra,
                far.widen(roles, region.tier()), spawnType);
    }

    private static Look look(ServerLevel level, List<? extends Player> cluster, Vec3 centre, RegionQuery.Info region, DirectorSettings settings,
                             List<SpawnPool> pools, RandomSource random, int maxSpawns, int extra, DirectorRoles roles, MobSpawnType spawnType) {
        BlockPos middle = BlockPos.containing(centre);
        // In a safe zone nothing comes to them but in a spawn zone.
        boolean safe = settings.respectSafeZones() && region.safeZone();
        if (safe && cluster.stream().allMatch(p -> spawnZonesNear(level, p, settings).isEmpty())) return Look.NONE;
        // Who the players are and how long they have stayed out: how many come, and how strong (#87).
        Pressure pressure = Pressure.of(level, cluster, middle, region, settings);
        float miasma = RaidConfig.farOut().miasma(Math.min(region.miasma(), pressure.miasmaCap()), region.tier());
        // A disaster on here (an ash storm, M2): spots nearer and more from behind, leaning on noise, a bigger budget.
        Weather weather = Weather.at(level, centre, settings);
        DirectorSettings placing = weather.placing(settings);

        boolean night = level.isNight();
        // The server's spawn-monsters=false keeps the director's monsters out too.
        boolean monsters = level.getServer().isSpawningMonsters();
        List<SpawnPool.Entry> entries = new ArrayList<>();
        for (SpawnPool pool : pools) {
            if (!pool.appliesIn(level.dimension(), region)) continue;
            for (SpawnPool.Entry e : pool.entries()) {
                Optional<EntityType<?>> type = e.type();
                if (type.isEmpty() || !e.matches(night, region, miasma)) continue;
                if (!monsters && type.get().getCategory() == MobCategory.MONSTER) continue;
                entries.add(e);
            }
        }
        if (entries.isEmpty()) return Look.NONE;

        long now = level.getServer().getTickCount();
        double reach = settings.maxDistance() + COUNT_MARGIN;
        double heat = NoiseHeat.heatNear(level.dimension(), centre, settings.clusterRadius() / 2 + settings.maxDistance(), now);
        // Where the surge reaches: its later waves in a season are larger.
        double season = region.surge() == SurgePhase.WAVE ? Surges.scale(level.getServer()) : 1;
        int target = budget(settings, pressure.count(), pressure.capacity(), night, region, heat, weather.budget() * season);

        int near = 0;
        Map<Long, Integer> perRegion = new HashMap<>();
        Map<SpawnPool.Role, Map<Long, Integer>> capped = new EnumMap<>(SpawnPool.Role.class);
        for (Mob mob : DirectorIndex.in(level.dimension())) {
            long key = RegionPos.of(mob.blockPosition()).asLong();
            for (SpawnPool.Role role : CAPPED) if (DirectorIndex.is(mob, role)) capped.computeIfAbsent(role, r -> new HashMap<>()).merge(key, 1, Integer::sum);
            if (mob.hasData(SpawnMarkers.FROM)) continue; // those of a building count to the server's cap alone
            perRegion.merge(key, 1, Integer::sum);
            if (cluster.stream().anyMatch(p -> p.distanceToSqr(mob) <= reach * reach)) near++;
        }
        int total = DirectorIndex.total();
        int room = Math.min(target + Math.max(0, extra) - near, maxSpawns);
        if (room <= 0) return Look.NONE;

        Vec3 hotspot = NoiseHeat.hottestNear(level.dimension(), centre, settings.clusterRadius() / 2 + reach, now).orElse(null);
        long home = RegionPos.of(BlockPos.containing(centre)).asLong();
        // Strength is drawn by the centre, then checked again where each one would stand: its region's miasma, capped for
        // the group, must suit the entry, and an elite comes only as often as the spot's regional difficulty allows.
        DifficultyRules rules = RaidConfig.difficulty();
        Map<Long, Pressure.Strength> strengths = new HashMap<>();
        Function<BlockPos, Pressure.Strength> strengthAt = spot -> strengths.computeIfAbsent(RegionPos.of(spot).asLong(),
                k -> Pressure.strengthAt(level, spot, pressure.groupD(), rules));
        Map<SpawnPool.Entry, List<SpawnPool.Role>> capsOf = new IdentityHashMap<>();
        for (SpawnPool.Entry e : entries) capsOf.put(e, caps(e));
        // Entries that found no spot in this look sit out the rest of it.
        Set<SpawnPool.Entry> placeless = Collections.newSetFromMap(new IdentityHashMap<>());
        int[] cells = {settings.enclosedCellsPerLook()};
        int misses = 0;
        List<Mob> spawned = new ArrayList<>();
        for (int pick = 0; pick < room && spawned.size() < room && total < settings.capServer(); pick++) {
            // A role full in the cluster's region sits out the draw, its share going to the others.
            List<SpawnPool.Entry> open = new ArrayList<>(entries.size());
            for (SpawnPool.Entry e : entries) if (!placeless.contains(e) && !full(capsOf.get(e), home, capped, roles)) open.add(e);
            Optional<SpawnPool.Entry> drawn = roles.pick(open, region.surge(), pressure.eliteScale(), random);
            if (drawn.isEmpty()) break; // no role with a share has an entry that fits
            SpawnPool.Entry entry = drawn.get();
            EntityType<?> type = entry.type().orElseThrow();
            Predicate<BlockPos> place = spot -> entry.indoor().allows(indoors(level, spot))
                    && entry.matches(night, strengthAt.apply(spot).region(), strengthAt.apply(spot).miasma());
            Optional<BlockPos> first = findSpawnPos(level, cluster, type, placing, random, hotspot, cells, place, pressure.weights(), weather, safe);
            if (first.isEmpty()) {
                // Out of the shut-in walk's budget every spot reads as shut in; and a few misses in a row mean no room now.
                if (settings.enclosedCheck() && cells[0] <= 0 || ++misses >= MAX_MISSES) break;
                placeless.add(entry);
                continue; // another entry may find a place (an indoors one where outdoors ones cannot)
            }
            misses = 0;
            // Drawn at the centre's share; thinned to the spot's, where that is lower.
            if (entry.role() == SpawnPool.Role.ELITE && random.nextDouble() * pressure.eliteScale() >= strengthAt.apply(first.get()).eliteScale()) continue;
            List<SpawnPool.Role> caps = capsOf.get(entry);
            int count = Mth.randomBetweenInclusive(random, entry.minCount(), entry.maxCount());
            for (int i = 0; i < count && spawned.size() < room && total < settings.capServer(); i++) {
                BlockPos at = i == 0 ? first.get() : besides(level, first.get(), type, placing, random, cells, place);
                if (at == null) continue;
                long key = RegionPos.of(at).asLong();
                if (full(caps, key, capped, roles)) continue;
                int left = Math.min(room - spawned.size(), Math.min(settings.capServer() - total,
                        settings.capPerRegion() - perRegion.getOrDefault(key, 0)));
                if (left <= 0) continue;
                // A jockey comes as several mobs; each counts, and one that would not fit is not let in.
                List<Mob> stack = spawn(level, type, entry.nbt(), at, random, left, spawnType);
                if (stack.isEmpty()) continue;
                // The entry's own mob takes its role; whatever came with it (a jockey's mount or rider) is plain.
                for (Mob m : stack) DirectorIndex.setRole(m, m.getType() == type ? entry.role() : SpawnPool.Role.MAIN);
                entry.sound().map(RaidSounds::event)
                        .ifPresent(sound -> level.playSound(null, at, sound, SoundSource.HOSTILE, ENTRANCE_VOLUME, 1));
                spawned.addAll(stack);
                perRegion.merge(key, stack.size(), Integer::sum);
                // Counted as the census above counts what is already there: by role and by type tag, each of the stack.
                for (Mob m : stack) {
                    for (SpawnPool.Role role : CAPPED) if (DirectorIndex.is(m, role)) capped.computeIfAbsent(role, r -> new HashMap<>()).merge(key, 1, Integer::sum);
                }
                total += stack.size();
            }
        }
        if (!spawned.isEmpty()) {
            LOG.debug("Director: {} player(s) at {}, budget {}, {} near, spawned {}", cluster.size(), BlockPos.containing(centre).toShortString(),
                    target, near, spawned.size());
        }
        int budgetRoom = Math.max(0, Math.min(target - near, maxSpawns));
        return new Look(spawned, Math.min(Math.max(0, extra), Math.max(0, spawned.size() - budgetRoom)));
    }

    /** The capped roles a spawn of {@code entry} counts towards: its own role, and those its type's tags give it. */
    static List<SpawnPool.Role> caps(SpawnPool.Entry entry) {
        EntityType<?> type = entry.type().orElse(null);
        List<SpawnPool.Role> caps = new ArrayList<>(CAPPED.size());
        for (SpawnPool.Role role : CAPPED) if (entry.role() == role || type != null && DirectorIndex.typeIs(type, role)) caps.add(role);
        return caps;
    }

    /** Whether any of {@code caps} is full in the region {@code key}. */
    private static boolean full(List<SpawnPool.Role> caps, long key, Map<SpawnPool.Role, Map<Long, Integer>> capped, DirectorRoles roles) {
        for (SpawnPool.Role role : caps) {
            if (capped.getOrDefault(role, Map.of()).getOrDefault(key, 0) >= roles.capPerRegion(role)) return true;
        }
        return false;
    }

    /** Whether a spot is under a roof: below the highest block in its column that stops movement. */
    public static boolean indoors(ServerLevel level, BlockPos spot) {
        return spot.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, spot.getX(), spot.getZ());
    }

    /** One entry by weight. Summed as a long, so no number of heavy entries overflows. */
    static SpawnPool.Entry pickEntry(List<SpawnPool.Entry> entries, RandomSource random) {
        long sum = 0;
        for (SpawnPool.Entry e : entries) sum += e.weight();
        long roll = (long) (random.nextDouble() * sum);
        for (SpawnPool.Entry e : entries) {
            roll -= e.weight();
            if (roll < 0) return e;
        }
        return entries.get(entries.size() - 1);
    }

    /**
     * A spot for {@code type} that nothing vetoes ({@link #veto}) and that passes the spot's own checks: between
     * {@code minDistance} and {@code maxDistance} from one of the cluster's players, at least {@code minDistance} from
     * every player, seen by none, in a ticking chunk inside the world border, not in a player's building ({@link #enclosure}), and (with
     * {@code lightRules}) for a monster no brighter in block light than the dimension allows monsters. With a hot spot
     * the direction leans towards it. What would come in a no-spawn zone or a safe zone comes to a spawn zone within reach
     * instead, if there is one.
     */
    public static Optional<BlockPos> findSpawnPos(ServerLevel level, List<? extends Player> cluster, EntityType<?> type,
                                                  DirectorSettings settings, RandomSource random, @Nullable Vec3 hotspot) {
        Weather weather = cluster.isEmpty() ? Weather.clear(settings) : Weather.at(level, middle(cluster), settings);
        return findSpawnPos(level, cluster, type, weather.placing(settings), random, hotspot,
                new int[] {settings.enclosedCellsPerLook()}, spot -> true, null, weather, false);
    }

    /**
     * ...placed around a player of the cluster drawn by {@code weights} (their {@link Pressure} shares), or any alike, the
     * direction leaning on noise and from behind as {@code weather} says; if they are {@code safe} (in a safe zone), only in
     * a spawn zone.
     */
    private static Optional<BlockPos> findSpawnPos(ServerLevel level, List<? extends Player> cluster, EntityType<?> type,
                                                   DirectorSettings settings, RandomSource random, @Nullable Vec3 hotspot, int[] cells,
                                                   Predicate<BlockPos> place, @Nullable List<Double> weights, Weather weather, boolean safe) {
        List<ServerPlayer> everyone = activePlayers(level);
        ToDoubleFunction<Player> sight = sightOf(level);
        for (int attempt = 0; attempt < settings.spawnAttempts(); attempt++) {
            Player anchor = anchor(cluster, weights, random);
            double angle = angle(weather, anchor.getViewVector(1), hotspot == null ? null : hotspot.subtract(anchor.position()), random);
            double distance = settings.minDistance() + random.nextDouble() * (settings.maxDistance() - settings.minDistance());
            BlockPos ground = groundNear(level, type, Mth.floor(anchor.getX() + Math.cos(angle) * distance), anchor.getBlockY(),
                    Mth.floor(anchor.getZ() + Math.sin(angle) * distance), place, random);
            List<SpawnZone> zones = spawnZonesNear(level, anchor, settings);
            if (zones.isEmpty()) {
                if (safe) continue;
            } else if (ground != null && (safe ? !SpawnZones.allow(level, ground, settings.spawnZones()) : forbidden(level, ground, settings))) {
                SpawnZone zone = zones.get(random.nextInt(zones.size()));
                BlockPos in = zone.somewhere(anchor.blockPosition(), Mth.ceil(settings.maxDistance()), random);
                ground = groundNear(level, type, in.getX(), in.getY(), in.getZ(), place.and(spot -> zone.covers(level.dimension(), spot)), random);
            }
            if (ground != null && fits(level, type, ground, cluster, everyone, settings, sight, cells)) return Optional.of(ground);
        }
        return Optional.empty();
    }

    /** The spawn zones within reach of {@code player}'s spawns. */
    private static List<SpawnZone> spawnZonesNear(ServerLevel level, Player player, DirectorSettings settings) {
        return SpawnZones.spawnZonesNear(level, player.blockPosition(), Mth.ceil(settings.maxDistance()), settings.spawnZones());
    }

    /** Whether a no-spawn zone or a safe zone keeps {@code at} free. */
    static boolean forbidden(ServerLevel level, BlockPos at, DirectorSettings settings) {
        Veto veto = veto(true, settings, level, MobCategory.MONSTER, at);
        return veto == Veto.NO_SPAWN_ZONE || veto == Veto.SAFE_ZONE;
    }

    /**
     * Which way from the anchor a spot is looked for (radians, as {@code atan2(z, x)}). Noise comes first: with a hot spot
     * nearby, {@code noiseLean} of them go towards it (within 45 degrees). Of the rest, {@code behind} go into the half
     * circle behind where the anchor looks, and the others anywhere. So in an ash storm (0.9 and 0.5) with a hot spot about
     * 5% come from behind; without one, half do, and with the even rest about three in four land behind.
     *
     * @param look      where the anchor looks
     * @param toHotspot from the anchor to the hottest noise nearby, or null if there is none
     */
    static double angle(Weather weather, Vec3 look, @Nullable Vec3 toHotspot, RandomSource random) {
        if (toHotspot != null && random.nextDouble() < weather.noiseLean()) {
            return Math.atan2(toHotspot.z, toHotspot.x) + (random.nextDouble() - 0.5) * Math.PI / 2;
        }
        if (weather.behind() > 0 && random.nextDouble() < weather.behind()) {
            return Math.atan2(-look.z, -look.x) + (random.nextDouble() - 0.5) * Math.PI;
        }
        return random.nextDouble() * Math.PI * 2;
    }

    /** Where a cluster's players stand on average. */
    private static Vec3 middle(List<? extends Player> cluster) {
        Vec3 sum = Vec3.ZERO;
        for (Player p : cluster) sum = sum.add(p.position());
        return sum.scale(1.0 / cluster.size());
    }

    /**
     * The cluster's player a spawn is placed around: drawn by {@code weights} (a newcomer's share is smaller, so less comes
     * near them), or any alike without weights or when they add up to nothing.
     */
    static Player anchor(List<? extends Player> cluster, @Nullable List<Double> weights, RandomSource random) {
        if (weights != null && weights.size() == cluster.size()) {
            double total = 0;
            for (double w : weights) total += Math.max(0, w);
            if (total > 0) {
                double roll = random.nextDouble() * total;
                for (int i = 0; i < cluster.size(); i++) {
                    roll -= Math.max(0, weights.get(i));
                    if (roll < 0) return cluster.get(i);
                }
            }
        }
        return cluster.get(random.nextInt(cluster.size()));
    }

    /** A spot next to {@code first} for the next one of a group, or null. */
    private static @Nullable BlockPos besides(ServerLevel level, BlockPos first, EntityType<?> type, DirectorSettings settings,
                                              RandomSource random, int[] cells, Predicate<BlockPos> place) {
        List<ServerPlayer> everyone = activePlayers(level);
        ToDoubleFunction<Player> sight = sightOf(level);
        for (int attempt = 0; attempt < 4; attempt++) {
            BlockPos ground = groundNear(level, type, first.getX() + random.nextInt(5) - 2, first.getY(), first.getZ() + random.nextInt(5) - 2, place, null);
            if (ground != null && fits(level, type, ground, List.of(), everyone, settings, sight, cells)) return ground;
        }
        return null;
    }

    /**
     * The highest spot within {@link #VERTICAL_REACH} of {@code y} in this column where {@code type} can stand and that
     * {@code place} allows, or null. A spot {@code place} turns down does not end the search: under a roof, the floor
     * below the roof's top is tried too. In a town ({@link TownQuery}), where one floor stands over another and the highest
     * would be an upper one everywhere, it is any of those spots, as {@code random} has it; without it, for one that keeps
     * with others, the nearest to {@code y}.
     */
    private static @Nullable BlockPos groundNear(ServerLevel level, EntityType<?> type, int x, int y, int z, Predicate<BlockPos> place, @Nullable RandomSource random) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
        if (!level.isPositionEntityTicking(at)) return null; // never load or spawn into chunks that are not running
        int top = Math.min(y + VERTICAL_REACH, level.getMaxBuildHeight() - 2);
        int bottom = Math.max(y - VERTICAL_REACH, level.getMinBuildHeight() + 1);
        List<BlockPos> levels = TownQuery.get().isTown(level, at) ? new ArrayList<>() : null;
        for (int ay = top; ay >= bottom; ay--) {
            at.setY(ay);
            if (!place.test(at) || !canStand(level, type, at)) continue;
            if (levels == null) return at.immutable();
            levels.add(at.immutable());
        }
        if (levels == null || levels.isEmpty()) return null;
        return random == null ? Collections.min(levels, Comparator.comparingInt(spot -> Math.abs(spot.getY() - y))) : levels.get(random.nextInt(levels.size()));
    }

    /** Whether {@code type} can stand at {@code at}, in a chunk that is running. */
    static boolean canStand(ServerLevel level, EntityType<?> type, BlockPos at) {
        BlockPos below = at.below();
        boolean anywhere = SpawnPlacements.getPlacementType(type) == SpawnPlacementTypes.NO_RESTRICTIONS;
        // Ice is ground like any other: vanilla keeps it for polar bears, and nothing would come to anybody out on a frozen sea.
        boolean ice = (anywhere || SpawnPlacements.getPlacementType(type) == SpawnPlacementTypes.ON_GROUND) && level.getBlockState(below).is(BlockTags.ICE);
        if (!ice && !SpawnPlacements.isSpawnPositionOk(type, level, at)) return false;
        if (ice || anywhere) {
            // No placement rules of its own (most mods' mobs): ground vanilla would spawn on (not a barrier, not
            // bedrock), and feet and head out of fluids and walls.
            BlockPos head = at.above();
            if (!ice && !level.getBlockState(below).isValidSpawn(level, below, type)) return false;
            if (!NaturalSpawner.isValidEmptySpawnBlock(level, at, level.getBlockState(at), level.getFluidState(at), type)) return false;
            if (!NaturalSpawner.isValidEmptySpawnBlock(level, head, level.getBlockState(head), level.getFluidState(head), type)) return false;
        }
        return level.noCollision(type.getSpawnAABB(at.getX() + 0.5, at.getY(), at.getZ() + 0.5));
    }

    private static boolean fits(ServerLevel level, EntityType<?> type, BlockPos at, List<? extends Player> cluster,
                                List<ServerPlayer> everyone, DirectorSettings settings, ToDoubleFunction<Player> sight, int[] cells) {
        if (veto(level.getServer().isSpawningMonsters(), settings, level, type, at) != Veto.NONE) return false;
        // The spot's own checks, cheapest first; the walk through a shut-in space comes last.
        if (!level.getWorldBorder().isWithinBounds(at)) return false;
        if (settings.lightRules() && type.getCategory() == MobCategory.MONSTER
                && level.getBrightness(LightLayer.BLOCK, at) > level.dimensionType().monsterSpawnBlockLightLimit()) {
            return false;
        }
        Vec3 feet = Vec3.atBottomCenterOf(at);
        double min2 = settings.minDistance() * settings.minDistance();
        double max2 = settings.maxDistance() * settings.maxDistance();
        if (!cluster.isEmpty() && cluster.stream().noneMatch(p -> p.distanceToSqr(feet) <= max2)) return false;
        // The cluster's players are among everyone in the level.
        for (Player p : everyone) if (p.distanceToSqr(feet) < min2) return false;
        for (Player p : everyone) if (seenBy(p, feet, type.getHeight(), sight.applyAsDouble(p))) return false;
        return !settings.enclosedCheck() || !enclosure(level, at, settings.enclosedMaxCells(), cells).playerBuilding(settings.enclosedPlayerShare());
    }

    /**
     * Whether the space around {@code start} is shut in, as a house or a small room or cave is: walking the open cells
     * (those without a collision box, so closed doors and glass are walls and open doors are not) six ways from it, it
     * reaches neither a cell open to the sky nor {@code maxCells} open cells. Unloaded chunks count as walls, so it never
     * loads one.
     */
    public static boolean enclosed(ServerLevel level, BlockPos start, int maxCells) {
        return !enclosure(level, start, maxCells).open();
    }

    /** The space around {@code start}: open or shut in, and if shut in, how much of what shuts it in players placed. */
    public static Enclosure enclosure(ServerLevel level, BlockPos start, int maxCells) {
        return enclosure(level, start, maxCells, new int[] {Integer.MAX_VALUE});
    }

    /**
     * What walking the space around a spot found. Shut in, it counts the walls around it (each block with a collision
     * box next to the space, once) and how many of them players placed ({@link PlacedBlocks}).
     *
     * @param open      it reached the sky or {@code maxCells} open cells
     * @param walls     blocks around the space, when shut in
     * @param placed    of those, how many players placed
     * @param outOfBudget the look's shared cell budget ran out before it could tell
     */
    public record Enclosure(boolean open, int walls, int placed, boolean outOfBudget) {
        static final Enclosure OPEN = new Enclosure(true, 0, 0, false);
        static final Enclosure OUT_OF_BUDGET = new Enclosure(false, 0, 0, true);

        /**
         * Whether this is a player's building, kept free of spawns: shut in, with at least {@code share} of its walls placed
         * by players (or the budget ran out, so it could not tell). A ruin a player patched, a cave, a town the world made
         * are not. A share of 0 counts every shut-in space.
         */
        public boolean playerBuilding(double share) {
            if (open) return false;
            return outOfBudget || placed >= share * walls;
        }
    }

    /** The same, spending at most {@code cells[0]} cells from a budget shared by one look. */
    static Enclosure enclosure(ServerLevel level, BlockPos start, int maxCells, int[] cells) {
        LongOpenHashSet seen = new LongOpenHashSet();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(start.immutable());
        seen.add(start.asLong());
        int visited = 0;
        int walls = 0;
        int placed = 0;
        while (!open.isEmpty()) {
            if (visited >= maxCells) return Enclosure.OPEN;
            if (cells[0]-- <= 0) return Enclosure.OUT_OF_BUDGET;
            BlockPos at = open.poll();
            visited++;
            if (at.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())) return Enclosure.OPEN;
            for (Direction direction : Direction.values()) {
                BlockPos next = at.relative(direction);
                if (level.isOutsideBuildHeight(next) || !seen.add(next.asLong()) || !level.isLoaded(next)) continue;
                if (level.getBlockState(next).getCollisionShape(level, next).isEmpty()) {
                    open.add(next);
                } else {
                    walls++;
                    if (PlacedBlocks.isPlaced(level, next)) placed++;
                }
            }
        }
        return new Enclosure(false, walls, placed, false);
    }

    /**
     * How far each player sees a spot, for the out-of-sight check: {@link #sightRange}, or less in a disaster that cuts
     * visibility where they stand (an ash storm, M2). Each player is asked once.
     */
    static ToDoubleFunction<Player> sightOf(ServerLevel level) {
        double clear = sightRange(level);
        Map<Player, Double> seen = new IdentityHashMap<>();
        return p -> seen.computeIfAbsent(p, q -> Disasters.director(level, q.getX(), q.getZ())
                .flatMap(a -> a.effect().sight().map(v -> DisasterEffect.lerp(a.intensity(), clear, Math.min(clear, v))))
                .orElse(clear));
    }

    /**
     * How a disaster where a cluster stands changes the director (M2): its budget is multiplied by {@code budget}, spots
     * lie between {@code minDistance} and {@code maxDistance}, {@code behind} of them in the half circle behind the player
     * they are placed around, and {@code noiseLean} of them towards the hottest noise. Without one, the director's own.
     */
    public record Weather(double budget, double minDistance, double maxDistance, double behind, double noiseLean) {
        public static Weather clear(DirectorSettings settings) {
            return new Weather(1, settings.minDistance(), settings.maxDistance(), 0, NOISE_LEAN);
        }

        /** The weather at {@code centre}, by the disaster's strength there. */
        public static Weather at(ServerLevel level, Vec3 centre, DirectorSettings settings) {
            return Disasters.director(level, centre.x, centre.z).map(a -> {
                DisasterEffect.Director d = a.effect();
                float i = a.intensity();
                double min = d.minDistance().map(v -> DisasterEffect.lerp(i, settings.minDistance(), v)).orElse(settings.minDistance());
                double max = d.maxDistance().map(v -> DisasterEffect.lerp(i, settings.maxDistance(), v)).orElse(settings.maxDistance());
                return new Weather(DisasterEffect.lerp(i, 1, d.budget()), min, Math.max(min + 1, max), DisasterEffect.lerp(i, 0, d.behind()),
                        d.noiseLean().map(v -> DisasterEffect.lerp(i, NOISE_LEAN, v)).orElse(NOISE_LEAN));
            }).orElseGet(() -> clear(settings));
        }

        /** The settings spots are placed by. */
        public DirectorSettings placing(DirectorSettings settings) {
            if (minDistance == settings.minDistance() && maxDistance == settings.maxDistance()) return settings;
            return settings.withDistances(minDistance, maxDistance);
        }
    }

    /**
     * How far players are taken to see: {@link #SIGHT_RANGE}, or the server's view distance if that is shorter. (A server
     * that has not set one, as the GameTest server, reports 0.)
     */
    static double sightRange(ServerLevel level) {
        int chunks = level.getServer().getPlayerList().getViewDistance();
        return chunks <= 0 ? SIGHT_RANGE : Math.min(SIGHT_RANGE, chunks * 16.0);
    }

    /**
     * Whether {@code player} would see something {@code height} tall standing at {@code feet}: within
     * {@link #sightRange}, within {@link #VIEW_HALF_ANGLE} of where they look, with a clear line to its feet or head.
     */
    public static boolean seenBy(Player player, Vec3 feet, double height) {
        return seenBy(player, feet, height, player.level() instanceof ServerLevel level ? sightRange(level) : SIGHT_RANGE);
    }

    static boolean seenBy(Player player, Vec3 feet, double height, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 to = feet.add(0, height / 2, 0).subtract(eye);
        double distance = to.length();
        if (distance > range) return false;
        if (distance > 1e-3 && player.getViewVector(1).dot(to) / distance < VIEW_COS) return false;
        return clear(player, eye, feet.add(0, 0.2, 0)) || clear(player, eye, feet.add(0, Math.max(height - 0.1, 0.2), 0));
    }

    /** Whether no block stands between; a chunk that is not loaded counts as in the way, so looking never loads one. */
    private static boolean clear(Player player, Vec3 from, Vec3 to) {
        Level level = player.level();
        ClipContext context = new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player);
        return BlockGetter.traverseBlocks(from, to, context, (c, pos) -> {
            if (!level.isLoaded(pos)) return Boolean.FALSE;
            BlockState state = level.getBlockState(pos);
            BlockHitResult hit = level.clipWithInteractionOverride(from, to, pos, c.getBlockShape(state, level, pos), state);
            return hit == null ? null : Boolean.FALSE;
        }, c -> Boolean.TRUE);
    }

    /**
     * Creates, checks, marks, finalizes and adds one director monster, with whatever finalizing put on it or under it (a
     * jockey), as {@code spawnType}; what {@code nbt} says of it goes over what finalizing made of it. Returns them all,
     * all marked; nothing if another mod refuses the spot or the spawn, the mob would be stuck, they come to more than
     * {@code limit}, or {@code nbt} makes no sense of it.
     */
    static List<Mob> spawn(ServerLevel level, EntityType<?> type, CompoundTag nbt, BlockPos at, RandomSource random, int limit, MobSpawnType spawnType) {
        if (!(type.create(level) instanceof Mob mob)) return List.of();
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360, 0);
        // Marked before anything sees it, so the spawn gate and every other listener knows it is the director's.
        SpawnOrigin.mark(mob, ORIGIN);
        // Other mods may refuse the spot. DEFAULT keeps the director's own rules: it does not bring in vanilla's light
        // and biome checks, which would keep out the day's husks and spiders.
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(mob, level, spawnType, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL || !mob.checkSpawnObstruction(level)) return List.of();
        // Finalized as a natural spawn (or as reinforcements): the director stands in for natural spawning (equipment,
        // variants, jockeys), at the regional difficulty raid works out (#87: miasma in place of the chunk's inhabited time).
        EventHooks.finalizeMobSpawn(mob, level, RegionalDifficulty.at(level, at, RaidConfig.difficulty()), spawnType, null);
        // A jockey's rider is not in the level yet; its mount may be (vanilla adds a chicken while finalizing).
        List<Mob> stack = new ArrayList<>();
        mob.getRootVehicle().getSelfAndPassengers().forEach(e -> {
            if (e instanceof Mob m) stack.add(m);
        });
        for (Mob m : stack) SpawnOrigin.mark(m, ORIGIN);
        if (stack.size() > limit || mob.isSpawnCancelled() || !give(mob, nbt) || !level.tryAddFreshEntityWithPassengers(mob)) {
            for (Mob m : stack) if (m.isAddedToLevel()) m.discard();
            return List.of();
        }
        for (Mob m : stack) DirectorIndex.track(level, m); // a mount added while finalizing joined unmarked
        return stack;
    }

    /** Gives {@code mob} the data a pool says it has; false if it cannot take it. */
    private static boolean give(Mob mob, CompoundTag nbt) {
        if (nbt.isEmpty()) return true;
        try {
            mob.load(mob.saveWithoutId(new CompoundTag()).merge(nbt));
            return true;
        } catch (RuntimeException e) {
            LOG.error("A spawn pool's {} cannot have the nbt {}", mob.getType(), nbt, e);
            return false;
        }
    }

    /**
     * Removes the director's monsters in {@code level} that are farther than {@code reclaimDistance} from every player and
     * that vanilla would let despawn too: not persistent, no name, not on a leash, no owner. A target keeps one only if it
     * is a player: one chasing a villager, a maid or a pet with no player near is taken too, so nothing goes on breaking
     * into a camp (kept loaded) when nobody is there (#87). A rider goes with its mount, and only if every mob on it is the
     * director's and may go; one riding something that is not the director's stays.
     *
     * @return how many were removed
     */
    public static int reclaim(ServerLevel level, DirectorSettings settings) {
        List<ServerPlayer> players = activePlayers(level);
        double far2 = settings.reclaimDistance() * settings.reclaimDistance();
        int removed = 0;
        for (Mob mob : List.copyOf(DirectorIndex.in(level.dimension()))) {
            if (mob.isRemoved() || mob.isPassenger()) continue;
            double nearest = Double.MAX_VALUE;
            for (Player p : players) nearest = Math.min(nearest, p.distanceToSqr(mob));
            if (nearest < far2) continue;
            List<Entity> stack = mob.getSelfAndPassengers().toList();
            double d2 = nearest;
            if (!stack.stream().allMatch(e -> e instanceof Mob m && DirectorIndex.isDirectors(m) && mayGo(m, d2, m == mob))) continue;
            stack.forEach(Entity::discard);
            removed += stack.size();
        }
        return removed;
    }

    /**
     * What keeps vanilla from despawning a mob, and a fight with a player. Vanilla keeps every rider
     * ({@code requiresCustomPersistence} is true for a passenger); here the rider goes with its mount, so only the mount is
     * asked that.
     */
    private static boolean mayGo(Mob mob, double nearestSqr, boolean root) {
        return !(mob.getTarget() instanceof Player) && mob.removeWhenFarAway(nearestSqr) && unclaimed(mob, root);
    }

    /**
     * Whether nobody has a claim on a director monster: not made persistent, no name, not on a leash, no owner. The
     * root of a stack is asked {@code requiresCustomPersistence} too (vanilla says yes for every rider).
     */
    public static boolean unclaimed(Mob mob, boolean root) {
        return !mob.isPersistenceRequired() && !(root && mob.requiresCustomPersistence()) && !mob.hasCustomName() && !mob.isLeashed()
                && !(mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null);
    }

    /** Those in {@code level} alive and not spectating. */
    public static List<ServerPlayer> activePlayers(ServerLevel level) {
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
