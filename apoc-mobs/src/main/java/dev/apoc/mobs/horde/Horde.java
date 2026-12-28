package dev.apoc.mobs.horde;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.ai.water.OpenWater;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.threat.Threat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;

/**
 * One horde (design doc, mobs: hordes, the entity layer): how many are still to come, and those who are here. They come one
 * after another from one side, out of sight, a few dozen blocks off; no more are here at once than the config allows, and the
 * next come as those fall. Each is told now and then where the nearest of the players they are after is; finding a way there
 * and all the rest it does as any infected.
 *
 * <p>They come over land, ice being land too; or, where whoever they are after has open water about them, out of that, from its
 * bed: as many of them as there is water ({@link OpenWater#about}), asked anew for each that comes. Those of the water see
 * nobody: they go by what the horde tells them, as if they had heard it.
 *
 * <p>It is over when all have come and fallen, when none of the players is near any of them any more, or after
 * {@link #LONGEST}; whoever is not fighting then is gone. It is not saved: after a restart those who were here are infected like any.
 */
final class Horde {
    static final ResourceLocation CAUSE = ApocMobs.id("horde");
    /** Ticks between its looks: in one, at most one comes and one is told where to go. */
    static final int EVERY = 5;
    /** With no player this near, in blocks, it breaks up. */
    static final double APART = 128;
    /** Whom one that names no players is after: those this near its target. */
    static final double BY_TARGET = 64;
    /** How far from every player they come up, in blocks, and round how much of the circle (radians). */
    private static final double NEAREST = 24, FARTHEST = 40, SPREAD = Math.PI / 3;
    /** Spots it looks at for one to come up, and of those that will do, how many it chooses from. */
    private static final int TRIES = 12, CHOICE = 3;
    /** The least depth of water they come out of, in blocks: the tallest of them is under it. And how high over the bed their eyes are, about. */
    private static final int DEEP = 3, HEAD = 2;
    /** Those of the water come up this far round about one who stands over it, at most; and out of it, so near to them, they have them. In blocks. */
    private static final double ABOUT = 5, AT_THEM = 3;
    /** Half of what a player sees ahead, as a cosine: 60 degrees to either side. */
    private static final double VIEW = 0.5;
    private static final int LONGEST = 12000;

    final UUID id = UUID.randomUUID();
    final ServerLevel level;
    private final HordeService.Request request;
    private final Set<UUID> players;
    private final HordeMix mix;
    /** Which side they come from. */
    private final double side;
    private final List<Mob> here = new ArrayList<>();
    private final Map<ResourceLocation, Integer> came = new HashMap<>();
    private int left, elites, ticks, turn;
    private boolean calledBack;

    Horde(ServerLevel level, HordeService.Request request, Collection<UUID> players, HordeMix mix, int elites) {
        this.level = level;
        this.request = request;
        this.players = Set.copyOf(players);
        this.mix = mix;
        this.elites = elites;
        left = request.size();
        side = level.random.nextDouble() * Math.PI * 2;
    }

    List<Mob> here() {
        return List.copyOf(here);
    }

    int left() {
        return left;
    }

    /** One tick; whether there is still a horde. */
    boolean tick() {
        if (++ticks % EVERY != 0) return true;
        here.removeIf(mob -> !mob.isAlive() || mob.isRemoved());
        List<ServerPlayer> after = after();
        if (after.isEmpty() || ticks > LONGEST) callBack();
        if (calledBack) {
            withdraw();
            return !here.isEmpty();
        }
        if (left > 0 && here.size() < MobsConfig.hordeHere() && Hordes.here() < MobsConfig.hordesHere()) bring(after);
        if (!here.isEmpty()) lead(here.get(turn++ % here.size()), after);
        // Those of the water do not see him go, and in it, or aboard a boat, it costs them next to nothing to go after him: they are told every time.
        for (Mob mob : here) if (mob instanceof WaterInfected of && (of.afloat() || of.aboard() != null)) lead(mob, after);
        return left > 0 || !here.isEmpty();
    }

    /** No more come, and those not fighting are gone; the others go as they are done. */
    void callBack() {
        left = 0;
        calledBack = true;
        withdraw();
    }

    private void withdraw() {
        here.removeIf(mob -> {
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            mob.discard();
            return true;
        });
    }

    /** The players it is after: those named, or else those by its target; living, in this dimension, and one of its own near them. */
    List<ServerPlayer> after() {
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()
                && (players.isEmpty() ? near(p, request.target().getCenter(), BY_TARGET) : players.contains(p.getUUID()))
                && (here.isEmpty() ? near(p, request.target().getCenter(), APART) : here.stream().anyMatch(mob -> near(p, mob.position(), APART)))).toList();
    }

    private static boolean near(ServerPlayer p, Vec3 pos, double blocks) {
        return p.distanceToSqr(pos) <= blocks * blocks;
    }

    private void lead(Mob mob, List<ServerPlayer> after) {
        if (mob.getTarget() != null) return;
        ServerPlayer p = after.stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElseThrow();
        if (mob instanceof WaterInfected of) lead(of, p);
        else if (mob instanceof Infected infected) infected.follow(p.position());
        else mob.getNavigation().moveTo(p, 1);
    }

    /**
     * One of the water, told where {@code p} is. To one in the water or aboard a boat it goes straight. Round about one who stands over the
     * water they come up here and there, and where one finds no way up it tries another place. Out of the water and at them,
     * with nothing between, it has them, though they keep still: it need not feel for them.
     */
    private void lead(WaterInfected mob, ServerPlayer p) {
        Vec3 to = p.position();
        if (mob.afloat() && !p.isInWater() && Boats.under(p) == null) {
            if (mob.lead() != null && mob.lead().closerThan(to, ABOUT + 2)) {
                mob.stir();
                return;
            }
            double way = level.random.nextDouble() * Math.PI * 2, off = level.random.nextDouble() * ABOUT;
            to = to.add(Math.cos(way) * off, 0, Math.sin(way) * off);
        }
        mob.heard(to);
        if (!mob.afloat() && mob.distanceTo(p) < AT_THEM && mob.hasLineOfSight(p) && Decks.reaches(mob, p) && Targets.fair(mob, p)) mob.setTarget(p);
    }

    /** Brings the next, if there is a spot for it now; whether it came. */
    boolean bring(List<ServerPlayer> after) {
        RandomSource random = level.random;
        ServerPlayer p = after.get(random.nextInt(after.size()));
        float threat = Threat.forSpawn(level, p.blockPosition());
        boolean elite = random.nextInt(left) < elites;
        ResourceLocation next = mix.draw(elite, threat, request.size(), this::came, BuiltInRegistries.ENTITY_TYPE::containsKey, random);
        boolean water = mix.hasForWater(threat, request.size(), this::came, BuiltInRegistries.ENTITY_TYPE::containsKey);
        if (next == null && (elite || !water)) {
            if (elite) elites--;
            else left = 0;
            return false;
        }
        boolean wet = water && random.nextFloat() < OpenWater.about(level, p.position());
        Mob mob = wet ? outOfWater(p, threat) : overLand(p, next);
        // Where there is no spot of the one kind, one of the other comes.
        if (mob == null) mob = wet ? overLand(p, next) : water ? outOfWater(p, threat) : null;
        if (mob == null) return false;
        left--;
        // Those of the water have no elites: one that would be is as the others.
        if (elite) elites--;
        came.merge(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()), 1, Integer::sum);
        here.add(mob);
        lead(mob, after);
        return true;
    }

    private int came(ResourceLocation type) {
        return came.getOrDefault(type, 0);
    }

    private @Nullable Mob overLand(ServerPlayer p, @Nullable ResourceLocation next) {
        if (next == null) return null;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(next);
        BlockPos spot = spot(p, type);
        return spot == null ? null : spawn(type, spot, p);
    }

    /** One comes up from the bed round {@code p}, the first that there is a spot for: which depends on how deep it is there. Null if there is none. */
    private @Nullable Mob outOfWater(ServerPlayer p, float threat) {
        for (int i = 0; i < TRIES; i++) {
            BlockPos column = column(p, i);
            if (!level.isPositionEntityTicking(column)) continue;
            int deep = OpenWater.deep(level, column);
            if (deep < DEEP) continue;
            BlockPos bed = level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, column);
            Vec3 feet = Vec3.atBottomCenterOf(bed);
            if (!mayBe(bed) || seen(feet, HEAD, q -> !OpenWater.hides(q, feet.add(0, HEAD, 0), bed.getY() + deep))) continue;
            ResourceLocation next = mix.drawFromWater(threat, request.size(), this::came, BuiltInRegistries.ENTITY_TYPE::containsKey,
                    e -> e.waters().are(level, bed) && level.noCollision(BuiltInRegistries.ENTITY_TYPE.get(e.entity()).getSpawnAABB(feet.x, feet.y, feet.z)), level.random);
            Mob mob = next == null ? null : spawn(BuiltInRegistries.ENTITY_TYPE.get(next), bed, p);
            if (mob != null) return mob;
        }
        return null;
    }

    private @Nullable Mob spawn(EntityType<?> type, BlockPos at, ServerPlayer towards) {
        if (!(type.create(level) instanceof Mob mob)) return null;
        float yaw = (float) (Mth.atan2(towards.getZ() - at.getZ(), towards.getX() - at.getX()) * Mth.RAD_TO_DEG) - 90;
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        SpawnOrigin.mark(mob, SpawnOrigin.of(SpawnOrigin.Kind.NATURAL, CAUSE));
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(mob, level, MobSpawnType.EVENT, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL || !mob.checkSpawnObstruction(level)) return null;
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        return !mob.isSpawnCancelled() && level.tryAddFreshEntityWithPassengers(mob) ? mob : null;
    }

    /**
     * Where one comes up round {@code p}: under the open sky, from the horde's side if it can be and else from any, and of
     * a few that will do the lowest, so the street before a roof; null for none.
     */
    private @Nullable BlockPos spot(ServerPlayer p, EntityType<?> type) {
        List<BlockPos> found = new ArrayList<>();
        for (int i = 0; i < TRIES && found.size() < CHOICE; i++) {
            BlockPos column = column(p, i);
            if (!level.isPositionEntityTicking(column)) continue;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (fits(type, at)) found.add(at);
        }
        return found.stream().min(Comparator.comparingInt(BlockPos::getY)).orElse(null);
    }

    /** Where it looks the {@code i}th time: the first half of them on the horde's side of {@code p}, the others on any. */
    private BlockPos column(ServerPlayer p, int i) {
        RandomSource random = level.random;
        double angle = i < TRIES / 2 ? side + (random.nextDouble() - 0.5) * SPREAD : random.nextDouble() * Math.PI * 2;
        double far = Mth.lerp(random.nextDouble(), NEAREST, FARTHEST);
        return BlockPos.containing(p.getX() + Math.cos(angle) * far, p.getY(), p.getZ() + Math.sin(angle) * far);
    }

    private boolean fits(EntityType<?> type, BlockPos at) {
        if (!SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, at, type) && !onIce(type, at)
                || !level.noCollision(type.getSpawnAABB(at.getX() + 0.5, at.getY(), at.getZ() + 0.5))) return false;
        return mayBe(at) && !seen(Vec3.atBottomCenterOf(at), type.getHeight(), p -> true);
    }

    /** Whether any may come up at {@code at} at all. */
    private boolean mayBe(BlockPos at) {
        return level.getWorldBorder().isWithinBounds(at) && !Breaking.regions().at(level, at).safeZone() && GeneratorGoal.safehouses().at(level, at).isEmpty();
    }

    /** Whether one coming up there, {@code tall} blocks, would be too near a player, or before the eyes of one that {@code can} see it. */
    private boolean seen(Vec3 feet, double tall, Predicate<ServerPlayer> can) {
        return level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && (near(p, feet, NEAREST) || can.test(p) && sees(p, feet.add(0, tall, 0))));
    }

    /** On ice, which the game keeps for polar bears, with room for one: a frozen sea is ground to come over like any other. */
    private boolean onIce(EntityType<?> type, BlockPos at) {
        return level.getBlockState(at.below()).is(BlockTags.ICE) && Stream.of(at, at.above()).allMatch(p -> NaturalSpawner.isValidEmptySpawnBlock(level, p, level.getBlockState(p), level.getFluidState(p), type));
    }

    private boolean sees(ServerPlayer p, Vec3 head) {
        Vec3 eye = p.getEyePosition(), to = head.subtract(eye);
        return to.length() < APART && p.getViewVector(1).dot(to.normalize()) > VIEW
                && level.clip(new ClipContext(eye, head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, (Entity) p)).getType() == HitResult.Type.MISS;
    }
}
