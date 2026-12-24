package dev.apoc.mobs.crow;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Brings the crows. Vanilla's spawning looks for grass at any height and would hardly find a sign, so this looks for perches
 * round each player every few seconds, by day, in towns and at shrines. They are animals and take up animals' room: no more
 * come than vanilla would let come, but for a few ({@link #KEPT}). One comes to sit where nobody sees it come, or flies in over the roofs.
 */
public final class CrowSpawner {
    /** What it marks them with. */
    public static final SpawnOrigin ORIGIN = SpawnOrigin.of(SpawnOrigin.Kind.NATURAL, ApocMobs.id("crows"));
    /** Ticks between two tries round one player. */
    static final int EVERY = 100;
    /** How far off a player they come to sit, in blocks; and how far round him they are counted. */
    static final double LEAST = 20, MOST = 56, ROUND = 80;
    /**
     * So many may come though the animals' room is taken: the turtles on one beach, which never leave, would else keep every crow
     * out of the town behind it for good.
     */
    static final int KEPT = 4;
    /** The chunks in which vanilla counts one player's animals. */
    private static final int CHUNKS = 17 * 17;

    private CrowSpawner() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (!(event.getLevel() instanceof ServerLevel level) || level.players().isEmpty() || !MobsConfig.crows()) return;
            for (ServerPlayer p : List.copyOf(level.players())) {
                if ((level.getGameTime() + p.getId() * 37L) % EVERY == 0) attempt(level, p, level.random);
            }
        });
    }

    /** Why none came at a try. */
    public enum Why {
        NOT_YET, OFF, PLACE, NIGHT, STORM, ENOUGH, ANIMALS, LAND, NOT_HOME, PERCH, SEEN;

        public Component text() {
            return Component.translatable("commands.apoc_mobs.crows.why." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** Of the last try that brought none, for whoever wonders ({@code /apoc_mobs crows}). */
    private static Why why = Why.NOT_YET;

    private static int none(Why reason) {
        why = reason;
        return 0;
    }

    public static Why why() {
        return why;
    }

    /** One try round {@code player}; how many came. */
    public static int attempt(ServerLevel level, ServerPlayer player, RandomSource random) {
        if (player.isSpectator() || !player.isAlive() || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return none(Why.OFF);
        if (!level.dimensionType().hasSkyLight() || ArkQuery.get().aboard(level)) return none(Why.PLACE);
        if (Crows.night(level)) return none(Why.NIGHT);
        if (Crows.storm(level, player.blockPosition())) return none(Why.STORM);
        List<Crow> about = level.getEntitiesOfClass(Crow.class, new AABB(player.position(), player.position()).inflate(ROUND), Crow::isAlive);
        int most = MobsConfig.crowsRound(), together = Math.max(most, MobsConfig.crowsTogether());
        if (about.size() >= together) return none(Why.ENOUGH);
        int left = Math.max(room(level, player), Math.min(KEPT, most) - about.size());
        if (left <= 0) return none(Why.ANIMALS);

        // Somewhere round him, a street wide.
        double angle = random.nextDouble() * Mth.TWO_PI, far = Mth.lerp(random.nextDouble(), LEAST + 4, MOST - 10);
        Vec3 middle = player.position().add(far * Math.cos(angle), 0, far * Math.sin(angle));
        BlockPos at = BlockPos.containing(middle);
        if (!Crows.runs(level, at)) return none(Why.LAND);
        boolean haunt = Crows.haunt(level, at);
        if (!haunt && !Crows.home(level, at)) return none(Why.NOT_HOME);

        // A group now and then; there may be more at a shrine.
        boolean group = random.nextFloat() < 0.12F;
        int wanted = group ? 3 + random.nextInt(3) : random.nextFloat() < 0.3F ? 2 : 1;
        wanted = Math.min(Math.min(wanted, left), (haunt || group ? together : most) - about.size());
        if (wanted <= 0) return none(Why.ENOUGH);

        List<Vec3> seats = new ArrayList<>(about.stream().map(Crow::seat).toList());
        List<Perch> found = Perches.around(level, middle, 0, 13, 56, random);
        found.removeIf(p -> !allowed(level, p));
        List<Perch> best = Crows.best(level, found, level.players(), seats, random, p -> 0);
        if (best.isEmpty()) return none(Why.PERCH);
        List<Perch> taken = new ArrayList<>(List.of(best.getFirst()));
        if (wanted > 1) beside(level, best.getFirst(), wanted, taken, seats, random);
        int came = 0;
        for (Perch p : taken) if (bring(level, p, random)) came++;
        return came > 0 ? came : none(Why.SEEN);
    }

    /** Far enough from everybody, near somebody; where they live; in no safehouse and no safe zone. */
    private static boolean allowed(ServerLevel level, Perch perch) {
        BlockPos at = BlockPos.containing(perch.foot());
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator()) nearest = Math.min(nearest, p.position().distanceToSqr(perch.foot()));
        return nearest >= LEAST * LEAST && nearest <= MOST * MOST && Crows.home(level, at) && !kept(level, at);
    }

    /** Whether people have the place to themselves: a safehouse, a camp. */
    static boolean kept(ServerLevel level, BlockPos at) {
        return SafehouseQuery.get().at(level, at).isPresent() || RegionQuery.get().at(level, at).safeZone();
    }

    /** More on the same thing as {@code first}, or right beside it: on the same wires, along the same ridge. */
    private static void beside(ServerLevel level, Perch first, int wanted, List<Perch> taken, List<Vec3> seats, RandomSource random) {
        List<Perch> found = new ArrayList<>();
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) Perches.column(level, first.block().getX() + dx, first.block().getZ() + dz, found::add);
        found.removeIf(p -> Math.abs(p.foot().y - first.foot().y) > 1.6 || p.liked() != first.liked() || !allowed(level, p)
                || seats.stream().anyMatch(s -> s.distanceToSqr(p.foot()) < 0.4));
        while (taken.size() < wanted && !found.isEmpty()) {
            Perch p = found.remove(random.nextInt(found.size()));
            // A foot or two apart, or a little further along.
            if (taken.stream().allMatch(t -> t.foot().distanceToSqr(p.foot()) > 0.5 * 0.5)) taken.add(p);
        }
    }

    private static boolean bring(ServerLevel level, Perch perch, RandomSource random) {
        Crow crow = Crows.CROW.get().create(level);
        if (crow == null) return false;
        // Marked before anything sees it, as every spawner here does.
        SpawnOrigin.mark(crow, ORIGIN);
        boolean unseen = unseen(level, perch.foot().add(0, 0.2, 0));
        if (!(unseen && random.nextFloat() < 0.65F) && !byAir(level, crow, perch, random)) {
            if (!unseen) return false;
            crow.sit(perch);
        } else if (crow.way() != Crow.Way.FLYING) {
            crow.sit(perch);
        }
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(crow, level, MobSpawnType.NATURAL, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL) return false;
        EventHooks.finalizeMobSpawn(crow, level, level.getCurrentDifficultyAt(crow.blockPosition()), MobSpawnType.NATURAL, null);
        return !crow.isSpawnCancelled() && level.addFreshEntity(crow);
    }

    /** Puts it in the air beyond {@code perch}, seen from the nearest player, on its way there. */
    private static boolean byAir(ServerLevel level, Crow crow, Perch perch, RandomSource random) {
        ServerPlayer nearest = null;
        for (ServerPlayer p : level.players()) if (nearest == null || p.position().distanceToSqr(perch.foot()) < nearest.position().distanceToSqr(perch.foot())) nearest = p;
        if (nearest == null) return false;
        double away = Math.atan2(perch.foot().z - nearest.getZ(), perch.foot().x - nearest.getX());
        for (int i = 0; i < 4; i++) {
            double angle = away + (random.nextDouble() - 0.5) * 1.4, far = 24 + random.nextInt(14);
            double x = perch.foot().x + far * Math.cos(angle), z = perch.foot().z + far * Math.sin(angle);
            int roof = Perches.surface(level, Mth.floor(x), Mth.floor(z));
            if (roof == Integer.MIN_VALUE) continue;
            Vec3 from = new Vec3(x, Math.max(roof + 6, perch.foot().y + 8) + random.nextInt(8), z);
            if (level.players().stream().anyMatch(p -> p.position().distanceToSqr(from) < 48 * 48)) continue;
            crow.setPos(from);
            if (crow.comeTo(level, perch)) return true;
        }
        return false;
    }

    /** Whether nobody has {@code at} before his eyes. */
    private static boolean unseen(ServerLevel level, Vec3 at) {
        for (ServerPlayer p : level.players()) {
            Vec3 to = at.subtract(p.getEyePosition());
            if (p.isSpectator() || to.lengthSqr() > 96 * 96 || to.normalize().dot(p.getViewVector(1)) < 0.1) continue;
            if (level.clip(new ClipContext(p.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    /**
     * How many more animals there may be round {@code player}: by vanilla's own count for the whole level, as it last took it,
     * and by the same measure for his part of it. (Vanilla keeps the count by player to itself.)
     */
    static int room(ServerLevel level, ServerPlayer player) {
        int cap = MobCategory.CREATURE.getMaxInstancesPerChunk();
        NaturalSpawner.SpawnState state = level.getChunkSource().getLastSpawnState();
        int whole = state == null ? cap : cap * state.getSpawnableChunkCount() / CHUNKS - state.getMobCategoryCounts().getInt(MobCategory.CREATURE);
        if (whole <= 0) return 0;
        AABB his = new AABB(player.position(), player.position()).inflate(128, 512, 128);
        int here = level.getEntitiesOfClass(Mob.class, his, m -> m.getClassification(true) == MobCategory.CREATURE && !m.isPersistenceRequired() && !m.requiresCustomPersistence()).size();
        return Math.min(whole, cap - here);
    }
}
