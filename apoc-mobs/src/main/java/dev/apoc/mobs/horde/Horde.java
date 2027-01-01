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
import dev.apoc.mobs.entity.Bulwark;
import dev.apoc.mobs.entity.Clump;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.threat.Peril;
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
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;

/**
 * One horde. Those walking in from afar still count as left until they come near or under fire.
 * With no road they come up out of sight as before. Each real one gets a lead on the nearest player.
 *
 * <p>They come over land, ice being land too; or, where whoever they are after has open water about them, out of that, from its
 * bed: as many of them as there is water ({@link OpenWater#about}). Those of the water see
 * nobody: they go by what the horde tells them, as if they had heard it.
 *
 * <p>It is over when all have come and fallen, when none of the players is near any of them any more, or after
 * {@link #LONGEST}; whoever is not fighting then turns and walks off ({@link #callBack}). It is not saved: after a restart those who were here are infected like any.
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
    /** The leader: how far beside the road it may start, how high a thing it stands on, how much over or under them, and for how long it is looked for. */
    private static final double[] BESIDE = {0, 1.5, -1.5, 3, -3};
    private static final double STEP = 1.1, OVER = 6;
    private static final int HEADED = 1200;
    /** Places in which the leader is put to the test at a time: another mod may refuse it any of them. */
    private static final int PLACES = 8;
    /** Ticks they wait behind a leader that gets no further. */
    private static final int STUCK = 400;
    /** How fast the sea's middle goes after them near the origin, in blocks a second; how far from them one of it turns real at most; and how many of its first may. */
    private static final double SEA_PACE = 2.4, OUT_OF_SEA = 64;
    private static final int AT_FRONT = 400;
    /** Nearer to a player than this what is shot at turns real, in blocks. */
    private static final double REAL = 48;
    /** With no player this near its middle nobody sees a sea go. */
    private static final double WATCHED = 224;
    /** How long a real one is still there once one of the sea goes in its place, in ticks: on a client that one has to be there first. */
    private static final int PARTS = 4;
    /** So far off one of a special kind may go as one of the sea too; and so far, seen or not, it is gone. In blocks. */
    private static final double TOLD_APART = 26, LOST_SIGHT = 60;
    /** How long it looks for a way off, in ticks; after a third of that it goes as one of the sea wherever it is. */
    private static final int LOST = 1800;
    /** For how long one that was hurt as it went is after whoever did it, in ticks. */
    private static final int GRUDGE = 200;

    final UUID id = UUID.randomUUID();
    final ServerLevel level;
    private final HordeService.Request request;
    private final Set<UUID> players;
    private final HordeMix mix;
    /** Which side they come from. */
    private final double side;
    private final List<Mob> here = new ArrayList<>();
    /** A single rides under its own id. Once wrapped, keep its place against the ball until it reappears. */
    private final Map<UUID, UUID> loads = new HashMap<>();
    private final Map<ResourceLocation, Integer> came = new HashMap<>();
    private int left, elites, ticks, turn;
    /** How many of it there are in all. */
    private int size;
    /** How far out it is ({@link Peril}). */
    private final float peril;
    private boolean calledBack, pending;
    /** Whether it was a sea, and all of it have gone. */
    private boolean ebbed;
    private int searched, fromWater;
    @Nullable HordeCrowd crowd;
    /** In place of the crowd, where they are too many for a road. */
    @Nullable HordeSea sea;
    private final Tide.One one = new Tide.One();
    /** Where those on their way are: the sea, or for a crowd one with nobody else in it. */
    private @Nullable HordeSea off;
    /** How many there are to be ({@link #number(int, float)}), -1 while nobody says; by how many it nears that each time, and what is owed of it. */
    private int goal = -1, peak = 1;
    private float rate, owed;
    private int coming;
    /** Real ones that go on their own feet, for nobody of the sea looks like them; since when; and those one of the sea has gone in the place of, until when. */
    private final Map<Mob, Integer> walking = new HashMap<>();
    private final Map<Mob, Integer> parting = new HashMap<>();
    @Nullable Mob leader;
    private final Walkers.Walker front = new Walkers.Walker();
    private int nextAir = 300;
    /** Whether its leader has still to find a place: broad as it is, there are few in a town. */
    private boolean headless;
    /** The way the crowd found, for the leader to go on along when the last of them has turned real. */
    private @Nullable Walkers trail;
    /** How far along it the leader had come, and when. */
    private double led;
    private int ledAt;

    Horde(ServerLevel level, HordeService.Request request, Collection<UUID> players, HordeMix mix, int elites) {
        this.level = level;
        this.request = request;
        this.players = Set.copyOf(players);
        this.mix = mix;
        this.elites = elites;
        left = size = request.size();
        side = level.random.nextDouble() * Math.PI * 2;
        peril = Peril.at(level, request.target());
    }

    /** Whether it is a sea, and after any of {@code others}: then those who would be another of it join it. */
    boolean takes(ServerLevel where, Collection<UUID> others) {
        return where == level && active() && sea != null && !sea.isRemoved() && after().stream().anyMatch(p -> others.isEmpty() || others.contains(p.getUUID()));
    }

    /** So many more of them come. */
    void swell(int count, int more) {
        int came = sea.swell(count);
        left += came;
        size += came;
        elites += more;
        if (goal > 0) goal += came;
        ticks = Math.min(ticks, LONGEST / 2);
    }

    /** Begins as a sea of nobody, for {@link #number}; whether it can: not on the water. */
    boolean begin(ServerPlayer p) {
        pending = false;
        if (OpenWater.about(level, p.position()) >= 0.5F) return false;
        sea = HordeSea.place(level, p.position(), 0, Hordes.seed(level), side);
        return sea != null;
    }

    /** All of it is gone at once. */
    void end() {
        if (leader != null) leader.discard();
        here.forEach(Mob::discard);
        walking.keySet().forEach(Mob::discard);
        parting.keySet().forEach(Mob::discard);
        if (crowd != null) crowd.discard();
        if (sea != null) sea.discard();
        if (off != null) off.discard();
        for (UUID load : loads.values()) if (level.getEntity(load) instanceof Mob mob) mob.discard();
    }

    /** How many of it there are, real and not, but for those on their way. */
    int total() {
        int carried = 0;
        for (UUID load : Set.copyOf(loads.values())) carried += level.getEntity(load) instanceof Clump ball ? ball.count() : 1;
        return left + here.size() + carried;
    }

    /**
     * From now on there are to be {@code number} of it. So many as are too many turn and go, those too few come from the
     * horizon, evenly over {@code seconds}; and whoever falls after that is made up for. 0: all go, and that is the end of it.
     */
    void number(int number, float seconds) {
        goal = Mth.clamp(number, 0, HordeSea.MOST);
        int now = total();
        // Whoever called it back before, somebody may want it here again.
        calledBack = goal == 0;
        rate = Math.max(1, Math.abs(goal - now)) / Math.max(1, seconds * 20 / EVERY);
        owed = 0;
    }

    int goal() {
        return goal;
    }

    /** As many as it is time for come or go. */
    private void drift() {
        if (goal < 0) return;
        sea.stay();
        int now = total();
        peak = Math.max(peak, now);
        // From here on what falls is made up for, all of it in no less than half a minute.
        if (now == goal) rate = goal / (30 * 20F / EVERY);
        owed = Math.min(owed + rate, rate * 8 + 1);
        int some = (int) owed;
        if (now > goal) {
            owed -= some;
            coming = 0;
            // Of the real ones and of the others alike.
            for (int k = Math.min(some, now - goal); k > 0; k--, now--) {
                if (!here.isEmpty() && level.random.nextInt(now) < here.size() || left == 0) dismissReal();
                else dismissOther();
            }
        } else if (now + coming < goal) {
            owed -= some;
            coming += Math.min(some, goal - now - coming);
        }
        // They set out by the lot, every other second; of many lots there are fewer, for clients are told of each.
        if (coming > 0 && ticks % (sea.lots() < 24 ? 40 : 200) == 0) {
            int came = sea.swell(coming);
            left += came;
            size += came;
            elites += (int) (came * Hordes.ELITES * peril + level.random.nextFloat());
            coming = 0;
        }
    }

    private void dismissOther() {
        int first = sea.first();
        if (first >= sea.count()) return;
        int i = sea.next(first - 1 + level.random.nextInt(sea.count() - first));
        if (i >= sea.count()) i = first;
        sea.send(i);
        left--;
        elites = Math.min(elites, left);
    }

    private void dismissReal() {
        if (!here.isEmpty()) sendOff(here.remove(level.random.nextInt(here.size())));
    }

    /** One of the real ones goes: as one of the sea from where it stands, if that is how it looks; else by itself, until it is far enough off. */
    private void sendOff(Mob mob) {
        // Nobody sees them go who go under, nor where nobody is.
        if (mob instanceof WaterInfected || level.players().stream().noneMatch(p -> near(p, mob.position(), WATCHED))) {
            mob.discard();
            return;
        }
        HordeSea in = struck();
        if (mob instanceof Infected infected && !infected.isElite() && infected.whole() && !infected.isPassenger() && (in == null || in.reaches(mob.position())) && (mob.getType() == InfectedTypes.SHAMBLER.get() || mob.getType() == InfectedTypes.RUNNER.get())) {
            part(mob);
            return;
        }
        walking.put(mob, ticks);
        walkOff(mob, 0);
    }

    private void part(Mob mob) {
        HordeSea to = off(mob.position());
        if (to == null) {
            mob.discard();
            return;
        }
        to.send(mob);
        // Until it is gone it does nobody any harm; should the server stop just now, it is one like any other.
        if (mob instanceof Infected infected) infected.leave(to.position());
        parting.put(mob, ticks + PARTS);
    }

    private @Nullable HordeSea off(Vec3 at) {
        if (sea != null) return sea;
        if (off == null || off.isRemoved()) off = HordeSea.place(level, at, 0, Hordes.seed(level), side);
        return off;
    }

    /** Whether one of them is still to be seen going, or has still to be taken out of the world. */
    private boolean going() {
        HordeSea in = struck();
        return !parting.isEmpty() || !walking.isEmpty() || in != null && !in.leavers().isEmpty();
    }

    private void walkOn() {
        parting.entrySet().removeIf(e -> {
            if (ticks < e.getValue() && !e.getKey().isRemoved()) return false;
            e.getKey().discard();
            return true;
        });
        if (ticks % EVERY == 0) walking.entrySet().removeIf(e -> e.getKey().isRemoved() || !e.getKey().isAlive() || turnsBack(e.getKey()) || walkOff(e.getKey(), ticks - e.getValue()));
    }

    /** Hurt on its way it has not done yet; whether it was. */
    private boolean turnsBack(Mob mob) {
        LivingEntity by = mob.getLastHurtByMob();
        if (by == null || !by.isAlive() || mob.tickCount - mob.getLastHurtByMobTimestamp() > EVERY + 1 || !mob.canAttack(by)) return false;
        if (mob instanceof Infected infected) infected.stay();
        else if (mob instanceof Bulwark boss) boss.stay();
        mob.setTarget(by);
        here.add(mob);
        return true;
    }

    /** Whether that one is off now, or finds no way and is left where it is. */
    private boolean walkOff(Mob mob, int since) {
        ServerPlayer p = level.players().stream().filter(q -> !q.isSpectator()).min(Comparator.comparingDouble(q -> q.distanceToSqr(mob))).orElse(null);
        double far = p == null ? Double.POSITIVE_INFINITY : p.distanceTo(mob);
        if (far > LOST_SIGHT || far > NEAREST && !seen(mob.position(), mob.getBbHeight(), q -> true)) {
            mob.discard();
            return true;
        }
        if ((far > TOLD_APART || since > LOST / 3) && mob instanceof Infected infected && !(mob instanceof WaterInfected) && infected.whole() && infected.onGround()) {
            part(mob);
            return true;
        }
        if (since > LOST) return true;
        if (mob instanceof Infected infected) infected.leave(p.position());
        else {
            Vec3 away = mob.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(24).add(mob.position());
            if (mob instanceof Bulwark boss) boss.leave(away);
            else {
                mob.setTarget(null);
                mob.getNavigation().moveTo(away.x, away.y, away.z, 1);
            }
        }
        return false;
    }

    List<Mob> here() {
        return List.copyOf(here);
    }

    int present() {
        return here.size();
    }

    int left() {
        return left;
    }

    /** On a busy tick the first comes as before. The rest get their turn to look for a road. */
    boolean start(List<ServerPlayer> after) {
        pending = MobsConfig.seenComing();
        boolean road = pending && approach(after);
        headless = mix.leader().filter(BuiltInRegistries.ENTITY_TYPE::containsKey).isPresent();
        if (!headless || !head(after)) return road || room(false) && bring(after, -1);
        pending = false;
        return true;
    }

    /** The leader is real from the start, never a walker or one of the counted arrivals. Without a place for it the rest come all the same. */
    private boolean head(List<ServerPlayer> after) {
        ServerPlayer p = nearest(after, request.target().getCenter());
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(mix.leader().orElseThrow());
        if (crowd != null) trail = crowd.way();
        leader = crowd == null ? null : ahead(type, p);
        if (leader == null) leader = aside(type, p);
        if (leader == null) return false;
        headless = false;
        lead(leader, after);
        return true;
    }

    /** Along the road, in the middle or a little to either side, the first place far off that is broad enough for it. */
    private @Nullable Mob ahead(EntityType<?> type, ServerPlayer p) {
        Walkers way = crowd.way();
        int tried = 0;
        for (int i = 1; i < way.size(); i++) {
            Walkers.Point from = way.point(i - 1), point = way.point(i);
            Vec3 at = new Vec3(point.x(), point.y(), point.z());
            if (near(p, at, FARTHEST)) return null;
            Vec3 across = new Vec3(from.z() - point.z(), 0, point.x() - from.x()).normalize();
            for (double off : BESIDE) {
                Vec3 feet = stand(type, at.add(across.scale(off)));
                // Later than the horde itself it may not turn up before anybody's eyes.
                if (feet == null || ticks > 0 && seen(feet, type.getHeight(), q -> true)) continue;
                Mob mob = spawn(type, feet, p, null);
                if (mob != null || ++tried == PLACES) return mob;
            }
        }
        return null;
    }

    private @Nullable Mob aside(EntityType<?> type, ServerPlayer p) {
        for (int i = 0; i < TRIES; i++) {
            BlockPos column = column(p, i);
            if (!level.isPositionEntityTicking(column)) continue;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            Vec3 feet = Math.abs(at.getY() - p.getY()) > OVER ? null : stand(type, Vec3.atBottomCenterOf(at));
            Mob mob = feet == null || seen(feet, type.getHeight(), q -> true) ? null : spawn(type, feet, p, null);
            if (mob != null) return mob;
        }
        return null;
    }

    /** Where one so broad stands about {@code at}: on the highest thing under it, up to a step, for a street is full of drums and kerbs; null if nowhere. */
    private @Nullable Vec3 stand(EntityType<?> type, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        if (!level.isPositionEntityTicking(pos) || !mayBe(pos)) return null;
        AABB box = type.getSpawnAABB(at.x, at.y, at.z);
        double top = at.y;
        for (VoxelShape shape : level.getBlockCollisions(null, box.setMaxY(at.y + STEP))) top = Math.max(top, shape.max(Direction.Axis.Y));
        AABB there = type.getSpawnAABB(at.x, top, at.z);
        return top <= at.y + STEP && level.noCollision(there) && !level.noCollision(there.move(0, -STEP, 0)) && !level.containsAnyLiquid(there) ? new Vec3(at.x, top, at.z) : null;
    }

    private boolean approach(List<ServerPlayer> after) {
        ServerPlayer p = nearest(after, request.target().getCenter());
        float threat = Threat.forSpawn(level, p.blockPosition());
        float wet = mix.hasForWater(threat, size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey) ? OpenWater.about(level, p.position()) : 0;
        pending = false;
        // Out on the water nobody can stand about them: there they come up from under it, as always.
        if (left >= HordeSea.LEAST && wet < 0.5F) {
            sea = HordeSea.place(level, middle(after, p.position()), left, Hordes.seed(level), side);
            return sea != null;
        }
        if (wet == 1 || mix.draw(false, threat, size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey, level.random) == null) return false;
        if (!Hordes.maySearch(level)) {
            pending = true;
            return false;
        }
        List<Walkers.Point> road = HordeWay.find(level, p.blockPosition(), side, null);
        if (road.isEmpty()) return false;
        // A walkable road (glass, for example) need not have a single legal spawn.
        if (road.stream().noneMatch(point -> {
            double d = p.distanceToSqr(point.x(), point.y(), point.z());
            if (d < NEAREST * NEAREST || d > FARTHEST * FARTHEST) return false;
            Vec3 feet = new Vec3(point.x(), point.y(), point.z());
            BlockPos at = BlockPos.containing(feet);
            return level.isPositionEntityTicking(at) && fits(InfectedTypes.SHAMBLER.get(), at, feet);
        })) return false;
        // Roll the usual share once per arrival so that a water arrival never takes away a visible walker.
        if (wet > 0) for (int i = 0; i < left; i++) if (level.random.nextFloat() < wet) fromWater++;
        // No more on the road than it can hold; the others come unseen once those have.
        int walk = Math.min(left - fromWater, HordeSea.LEAST);
        if (walk == 0) return false;
        // Give the first few walkers room on the road, still at least 64 blocks out where possible.
        Walkers.Point start = road.getFirst();
        double far = Math.hypot(start.x() - p.getX(), start.z() - p.getZ());
        crowd = HordeCrowd.place(level, road, walk, Hordes.seed(level), mix.leader().isPresent() ? 0.1 : Math.clamp(far - 64, 0.1, 10));
        searched = ticks;
        return crowd != null;
    }

    private static ServerPlayer nearest(List<ServerPlayer> players, Vec3 from) {
        return players.stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(from))).orElseThrow();
    }

    /** Whether the crowd's first is about to pass its leader: they come behind it, till it is at whom they are after or gets no further. */
    private boolean overtakes() {
        if (leader == null || !leader.isAlive() || !crowd.walker(crowd.first(), 0, front)) return false;
        Walkers way = crowd.way();
        double lead = way.along(leader.position());
        if (Math.abs(lead - led) > 1) {
            led = lead;
            ledAt = ticks;
        }
        return ticks - ledAt < STUCK && lead < way.length() - 14 && front.along > lead - 4;
    }

    private boolean room(boolean hit) {
        int most = MobsConfig.hordeHere(peril);
        // Of one that has dwindled there are fewer at whoever they are after, too, if not by as much.
        if (goal >= 0 && total() < peak) most = Math.max(1, Math.round(most * Mth.sqrt((float) total() / peak)));
        return here.size() < most + (hit ? 16 : 0) && Hordes.here() < MobsConfig.hordesHere(peril);
    }

    /** Where those of {@code after} about {@code near} are, on average. */
    private static Vec3 middle(List<ServerPlayer> after, Vec3 near) {
        Vec3 sum = Vec3.ZERO;
        int n = 0;
        for (ServerPlayer p : after) {
            if (!near(p, near, BY_TARGET)) continue;
            sum = sum.add(p.position());
            n++;
        }
        return n == 0 ? near : sum.scale(1.0 / n);
    }

    /** The sea goes after them, and as many of its first as there is room for turn real. */
    private void flood(List<ServerPlayer> after) {
        if (goal != 0) sea.after(middle(after, nearest(after, sea.position()).position()), SEA_PACE * EVERY / 20 * (1 + peril));
        int most = 1 + Math.round(7 * peril);
        if (!room(false)) return;
        // Those nearest to them, more or less: it is those in front who get at them.
        record Near(int index, double far) {}
        List<Near> near = new ArrayList<>();
        int looks = AT_FRONT;
        for (int i = sea.first(); i < sea.count() && looks-- > 0; i = sea.next(i)) {
            if (!sea.stands(i, one)) continue;
            Vec3 at = new Vec3(sea.getX() + one.x, sea.getY(), sea.getZ() + one.z);
            double far = nearest(after, at).position().subtract(at).horizontalDistance();
            if (far <= OUT_OF_SEA) near.add(new Near(i, far + level.random.nextDouble() * 6));
        }
        near.sort(Comparator.comparingDouble(Near::far));
        for (int k = 0, came = 0, tried = 0; k < near.size() && came < most && tried < most * PLACES && left > 0 && sea != null && room(false); k++, tried++) {
            if (turn(near.get(k).index(), after, false)) came++;
        }
    }

    /**
     * The {@code i}th of the sea turns real where it stands, as what it looks like: most of what comes is that. One of the
     * special kinds takes the place of one further back, before nobody's eyes if it can be.
     *
     * @param struck whether it is about to be hit: then it is itself, and there is a little more room for it
     */
    private boolean turn(int i, List<ServerPlayer> after, boolean struck) {
        if (after.isEmpty() || !room(struck) || !sea.has(i) || !sea.stands(i, one)) return false;
        Vec3 feet = sea.on(one);
        ServerPlayer p = nearest(after, feet);
        boolean runner = sea.runner(i);
        EntityType<?> type = runner ? InfectedTypes.RUNNER.get() : InfectedTypes.SHAMBLER.get();
        if (!struck) {
            boolean elite = level.random.nextInt(left) < elites;
            ResourceLocation next = mix.draw(elite, Threat.forSpawn(level, p.blockPosition()), size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey, level.random);
            EntityType<?> drawn = next == null ? type : BuiltInRegistries.ENTITY_TYPE.get(next);
            if (drawn != InfectedTypes.SHAMBLER.get() && drawn != InfectedTypes.RUNNER.get()) {
                Mob special = further(drawn, after);
                if (special == null) return false;
                if (elite) elites--;
                return true;
            }
        }
        BlockPos pos = BlockPos.containing(feet);
        if (!level.isPositionEntityTicking(pos) || !fits(type, pos, feet)) return false;
        Mob mob = spawn(type, feet, p, null);
        if (mob == null) return false;
        if (!runner && mob instanceof Infected infected) {
            infected.takeAfter(sea.look(i));
            infected.setHealth(infected.getMaxHealth());
        }
        leaves(i, mob, after);
        return true;
    }

    /** One of a kind that none of the sea looks like, in the place of one that is some way back. */
    private @Nullable Mob further(EntityType<?> type, List<ServerPlayer> after) {
        for (int k = 0; k < PLACES; k++) {
            int i = sea.next(sea.first() + AT_FRONT + level.random.nextInt(AT_FRONT));
            if (i >= sea.count() || !sea.stands(i, one)) continue;
            Vec3 feet = sea.on(one);
            BlockPos pos = BlockPos.containing(feet);
            if (!level.isPositionEntityTicking(pos) || !fits(type, pos, feet)) continue;
            Mob mob = spawn(type, feet, nearest(after, feet), null);
            if (mob == null) continue;
            leaves(i, mob, after);
            return mob;
        }
        return null;
    }

    private void leaves(int i, Mob mob, List<ServerPlayer> after) {
        sea.take(i, false);
        left--;
        arrived(mob, false);
        lead(mob, after);
    }

    /**
     * About to be struck: near them it turns real and takes it as any does; further off, or with no room left, it falls where
     * it stands. One on its way too: and if it lives, it is not on its way any more. Whether it is real now.
     */
    boolean strike(HordeSea in, int id) {
        List<ServerPlayer> after = after();
        Leaver leaver = in.leaver(id);
        if (leaver != null) {
            Vec3 at = in.on(leaver.x, leaver.z);
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(leaver.kind);
            BlockPos pos = BlockPos.containing(at);
            ServerPlayer by = level.players().stream().filter(p -> !p.isSpectator() && near(p, at, REAL)).findFirst().orElse(null);
            Mob mob = by == null || here.size() >= MobsConfig.hordeHere(peril) + 16 || !level.isPositionEntityTicking(pos) || !fits(type, pos, at) ? null : spawn(type, at, by, null);
            if (mob instanceof Infected infected) {
                infected.takeAfter(leaver.strain);
                infected.setHealth(infected.getMaxHealth());
                infected.setYRot(leaver.yaw);
                infected.setYBodyRot(leaver.yaw);
                infected.setYHeadRot(leaver.yaw);
            }
            in.stop(id, mob == null);
            if (mob == null) return false;
            arrived(mob, false);
            return true;
        }
        if (sea != in) return false;
        sea.stands(id, one);
        Vec3 at = sea.on(one);
        boolean near = level.players().stream().anyMatch(p -> !p.isSpectator() && near(p, at, REAL));
        if (near && turn(id, after, true)) return true;
        if (sea.has(id)) {
            sea.take(id, true);
            felled(1);
        }
        return false;
    }

    /** The one whose those on their way are, and the rest of a sea; null if there is none. */
    @Nullable HordeSea struck() {
        return sea != null ? sea : off == null || off.isRemoved() ? null : off;
    }

    /** A blast strikes all that stand in it, a dozen of the nearest to become real. */
    void strike(Vec3 centre, double radius) {
        HordeSea in = struck();
        if (in == null) return;
        int real = 0;
        for (int id : in.about(centre, radius)) {
            if (real < 12) real += strike(in, id) ? 1 : 0;
            else if (in.leaver(id) != null) in.stop(id, true);
            else if (in.has(id)) {
                in.take(id, true);
                felled(1);
            }
        }
    }

    /** Shots and blasts fell those of the sea where they stand. */
    void felled(int n) {
        left = Math.max(0, left - n);
        elites = Math.min(elites, left);
    }

    private void disband() {
        if (sea != null) off = sea;
        sea = null;
        if (crowd != null) crowd.discard();
        crowd = null;
    }

    /** Leave those behind on the same road, even if for now there is no way to extend it. */
    private void advance(List<ServerPlayer> after) {
        if (crowd.isRemoved() || !MobsConfig.seenComing()) {
            disband();
            return;
        }
        crowd.center();
        List<Walkers.Point> ahead = List.of();
        int first = crowd.first();
        boolean ready = false;
        if (crowd.walker(first, 0, front)) {
            Vec3 at = new Vec3(front.x, front.y, front.z);
            ServerPlayer target = nearest(after, at);
            Walkers.Point end = crowd.end();
            if (ticks - searched >= 40 && !near(target, at, 10) && target.distanceToSqr(end.x(), end.y(), end.z()) > 100 && Hordes.maySearch(level)) {
                searched = ticks;
                ahead = HordeWay.find(level, target.blockPosition(), side, new Vec3(front.centerX, front.y, front.centerZ));
            }
            // The nearest may be well off to one side, especially on a bend.
            double d = Double.POSITIVE_INFINITY;
            for (int i = first; i < crowd.count(); i++) {
                if (!crowd.walker(i, 0, front)) continue;
                for (ServerPlayer player : level.players()) {
                    if (!player.isAlive() || player.isSpectator()) continue;
                    double distance = player.distanceToSqr(front.x, front.y, front.z);
                    if (distance < d) {
                        d = distance;
                        first = i;
                    }
                }
            }
            crowd.walker(first, 0, front);
            at = new Vec3(front.x, front.y, front.z);
            ready = d <= 30 * 30 || d <= FARTHEST * FARTHEST && !seen(at, HEAD, p -> true)
                    // Nor may a shade walk on into a place where none may come up: at its edge it is the last chance.
                    || !mayBe(BlockPos.containing(at.add(Vec3.directionFromRotation(0, front.yaw).scale(3))));
        } else if (front.along > crowd.way().length()) {
            disband();
            return;
        }
        crowd.redirect(ahead);
        boolean full = !room(false);
        crowd.hold(overtakes() || full);
        if (full) return;
        if (ready) bring(after, first);
        else if (fromWater > 0) bring(after, -1);
    }

    boolean hit(int index) {
        if (crowd == null || crowd.isRemoved() || !room(true)) return false;
        List<ServerPlayer> after = after();
        return !after.isEmpty() && bring(after, index);
    }

    int blast(Vec3 center, double radius, int limit) {
        if (crowd.isRemoved() || crowd.bounds().distanceToSqr(center) > (radius + 1) * (radius + 1)) return 0;
        List<ServerPlayer> after = after();
        if (after.isEmpty()) return 0;
        int made = 0;
        for (int i = crowd.first(); crowd != null && i < crowd.count() && made < limit && room(true); i++) {
            if (crowd.walker(i, 0, front) && center.distanceToSqr(front.x, front.y, front.z) <= radius * radius && bring(after, i)) made++;
        }
        return made;
    }

    /** One tick; whether there is still a horde. */
    boolean tick() {
        ticks++;
        if (pending && left > 0) {
            List<ServerPlayer> players = after();
            if (!players.isEmpty()) approach(players);
        }
        walkOn();
        if (ticks % EVERY != 0) return true;
        here.removeIf(mob -> !mob.isAlive() || mob.isRemoved());
        loads.entrySet().removeIf(entry -> {
            if (level.getEntity(entry.getKey()) instanceof Infected mob && mob.isAlive()) {
                if (mob.isPassenger() || !mob.onGround() && !mob.isInWater()) return false;
                here.add(mob);
                return true;
            }
            return !(level.getEntity(entry.getValue()) instanceof Clump ball && ball.isAlive());
        });
        List<ServerPlayer> after = after();
        if (!calledBack && (after.isEmpty() || ticks > LONGEST && goal < 0)) callBack();
        if (calledBack) {
            if (sea != null && total() == 0) {
                disband();
                ebbed = true;
            }
            if (sea != null) {
                drift();
                if (!after.isEmpty()) flood(after);
            } else if (ebbed) {
                // A shot or a blast may have brought one back: it has its fight, and then goes too.
                here.removeIf(mob -> {
                    if (mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < GRUDGE) return false;
                    sendOff(mob);
                    return true;
                });
            } else withdraw();
            return !done() || going();
        }
        if (sea != null) drift();
        if (crowd != null) trail = crowd.way();
        if (headless && ticks < HEADED && ticks % 20 == 0) head(after);
        if (sea != null && (sea.isRemoved() || sea.left() == 0 && goal < 0)) {
            // It is not its doing that it is gone.
            goal = -1;
            disband();
        }
        if (sea != null) flood(after);
        else if (crowd != null) advance(after);
        else if (left > 0 && room(false)) bring(after, -1);
        if (leader != null) {
            if (leader.isAlive()) lead(leader, after);
            else leader = null;
            for (Mob mob : here) lead(mob, after);
        } else {
            for (int i = 0, n = Math.min(here.size(), 1 + Math.round(5 * peril)); i < n; i++) lead(here.get(turn++ % here.size()), after);
            // Those of the water do not see him go. Tell them every time.
            for (Mob mob : here) if (mob instanceof WaterInfected of && (of.afloat() || of.aboard() != null)) lead(mob, after);
        }
        if (goal != 0 && !here.isEmpty() && ticks >= nextAir && !mix.air().isEmpty()) {
            nextAir = ticks + (air(after.get(level.random.nextInt(after.size()))) ? Math.round(600 / (1 + 4 * peril)) : 20);
        }
        return goal > 0 || left > 0 || !here.isEmpty() || !loads.isEmpty() || going();
    }

    boolean active() {
        return !calledBack;
    }

    /** Whether nobody of it is left but those on their way. */
    boolean done() {
        return calledBack && left == 0 && here.isEmpty() && loads.isEmpty();
    }

    /** Only the passengers come out of the horde, and only once the escort has spawned. */
    private boolean air(ServerPlayer p) {
        ResourceLocation next = mix.drawAir(Threat.forSpawn(level, p.blockPosition()), size, this::came,
                BuiltInRegistries.ENTITY_TYPE::containsKey, level.random);
        if (next == null) return false;
        for (int i = 0; i < TRIES; i++) {
            double angle = side + (level.random.nextDouble() - 0.5) * SPREAD;
            double far = 49 + level.random.nextDouble() * 14;
            BlockPos column = BlockPos.containing(p.getX() + Math.cos(angle) * far, p.getY(), p.getZ() + Math.sin(angle) * far);
            if (!level.isPositionEntityTicking(column)) continue;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).above(16);
            if (level.isOutsideBuildHeight(at) || !level.canSeeSky(at) || !mayBe(at)) continue;
            Mob mob = spawn(BuiltInRegistries.ENTITY_TYPE.get(next), at, p);
            if (mob == null) continue;
            came.merge(next, 1, Integer::sum);
            return true;
        }
        return false;
    }

    /** With no visible walkers, turn back out of sight where possible. */
    @Nullable Vec3 rendezvous(Vec3 player) {
        Vec3 fallback = null;
        for (int i = 0; i < TRIES; i++) {
            double angle = side + (level.random.nextDouble() - 0.5) * SPREAD;
            double far = 49 + level.random.nextDouble() * 6;
            BlockPos column = BlockPos.containing(player.add(Math.cos(angle) * far, 0, Math.sin(angle) * far));
            if (!level.isPositionEntityTicking(column)) continue;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).above(6);
            if (level.isOutsideBuildHeight(at) || !mayBe(at)) continue;
            fallback = Vec3.atBottomCenterOf(at);
            if (!seen(fallback, 1, p -> true)) break;
        }
        return fallback;
    }

    void lift(Mob load) {
        int taken = load instanceof Clump clump ? clump.count() : 1;
        loads.put(load.getUUID(), load.getUUID());
        if (load instanceof Infected) came.merge(BuiltInRegistries.ENTITY_TYPE.getKey(load.getType()), 1, Integer::sum);
        left -= taken;
        elites = Math.min(elites, left);
        fromWater = Math.min(fromWater, left);
        if (sea != null) sea.takeNearest(load.position(), taken);
        if (crowd != null) {
            crowd.takeNearest(load.position(), taken);
            if (crowd.left() == 0) disband();
        }
    }

    boolean pickedUp(Mob mob, Mob load) {
        if (!here.remove(mob) && !loads.containsKey(mob.getUUID())) return false;
        loads.put(mob.getUUID(), load.getUUID());
        return true;
    }

    void arrived(Mob mob, boolean airborne) {
        came.merge(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()), 1, Integer::sum);
        if (airborne) loads.put(mob.getUUID(), mob.getUUID());
        else here.add(mob);
    }

    /**
     * No more come. Of a sea all go, one after the other ({@link #number}); of any other those who are not fighting, and the
     * others as they are done.
     */
    void callBack() {
        if (calledBack) return;
        calledBack = true;
        if (sea != null) {
            if (level.players().stream().anyMatch(p -> near(p, sea.position(), WATCHED))) {
                number(0, MobsConfig.ebbSeconds());
                return;
            }
            // Nobody is there to see them go.
            sea.discard();
            sea = null;
            here.forEach(Mob::discard);
        }
        left = 0;
        if (crowd != null && level.players().stream().noneMatch(p -> crowd.near(p.position(), WATCHED))) {
            crowd.discard();
            crowd = null;
        }
        if (crowd != null) {
            Walkers.Walker at = new Walkers.Walker();
            for (int i = crowd.first(); i < crowd.count(); i++) {
                if (!crowd.walker(i, 0, at)) continue;
                HordeSea to = off(new Vec3(at.x, at.y, at.z));
                if (to != null) to.send(InfectedTypes.SHAMBLER.getId(), crowd.look(at.look), new Vec3(at.x, at.y, at.z), at.yaw, -1);
            }
            crowd.noMore(PARTS);
            crowd = null;
        }
        withdraw();
    }

    private void withdraw() {
        // A stray ray may have lifted one of the fighters since the last look.
        for (UUID load : loads.values()) {
            Entity carried = level.getEntity(load);
            if (carried instanceof Clump ball) ball.withdraw(loads.keySet());
            else if (carried instanceof Mob mob) mob.discard();
        }
        loads.clear();
        here.removeIf(mob -> {
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            sendOff(mob);
            return true;
        });
    }

    /** The players it is after: those named, or else those by its target; living, in this dimension, and one of its own near them. */
    List<ServerPlayer> after() {
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()
                && (players.isEmpty() ? near(p, request.target().getCenter(), BY_TARGET) : players.contains(p.getUUID()))
                && nearby(p)).toList();
    }

    private boolean nearby(ServerPlayer p) {
        for (UUID load : loads.values()) if (level.getEntity(load) instanceof Mob mob && near(p, mob.position(), APART)) return true;
        if (sea != null && near(p, sea.position(), APART)) return true;
        if (here.isEmpty() && crowd == null) return near(p, request.target().getCenter(), APART);
        return here.stream().anyMatch(mob -> near(p, mob.position(), APART)) || crowd != null && crowd.near(p.position(), APART);
    }

    private static boolean near(ServerPlayer p, Vec3 pos, double blocks) {
        return p.distanceToSqr(pos) <= blocks * blocks;
    }

    private void lead(Mob mob, List<ServerPlayer> after) {
        if (mob instanceof Bulwark boss) {
            // It has whom it is after from the first, and needs the way there all the same.
            ServerPlayer p = nearest(after, boss.position());
            boolean there = trail != null && p.distanceToSqr(trail.end().x(), trail.end().y(), trail.end().z()) < 16 * 16;
            boss.follow(p, there ? trail.onward(boss.position(), 12) : null);
            return;
        }
        if (mob.getTarget() != null) return;
        ServerPlayer p = nearest(after, mob.position());
        if (mob != leader && leader != null && leader.isAlive()) {
            ServerPlayer prey = nearest(after, leader.position());
            if (!near(prey, leader.position(), 12)) {
                Vec3 back = leader.position().subtract(prey.position()).multiply(1, 0, 1).normalize();
                int slot = here.indexOf(mob) % 16;
                Vec3 to = leader.position().add(back.scale(2 + 1.2 * (slot / 4)))
                        .add(-back.z * (slot % 4 - 1.5), 0, back.x * (slot % 4 - 1.5));
                if (mob instanceof Infected infected) infected.followLeader(to);
                else mob.getNavigation().moveTo(to.x, to.y, to.z, 1);
                return;
            }
        }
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
    private boolean bring(List<ServerPlayer> after, int index) {
        RandomSource random = level.random;
        if (index >= 0 && !crowd.walker(index, 0, front)) return false;
        Vec3 feet = index < 0 ? null : new Vec3(front.x, front.y, front.z);
        ServerPlayer p = feet == null ? after.get(random.nextInt(after.size())) : nearest(after, feet);
        float threat = Threat.forSpawn(level, p.blockPosition());
        boolean elite = random.nextInt(left) < elites;
        ResourceLocation next = mix.draw(elite, threat, size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey, random);
        boolean water = mix.hasForWater(threat, size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey);
        if (next == null && (elite || !water)) {
            if (elite) elites--;
            else {
                left = 0;
                disband();
            }
            return false;
        }
        Mob mob;
        if (feet != null) {
            if (next == null) {
                disband();
                return false;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(next);
            BlockPos at = BlockPos.containing(feet);
            if (!level.isPositionEntityTicking(at) || !fits(type, at, feet)) return false;
            mob = spawn(type, feet, p, front);
        } else {
            boolean wet = water && (fromWater > 0 || random.nextFloat() < OpenWater.about(level, p.position()));
            mob = wet ? outOfWater(p, threat) : overLand(p, next);
            // Where there is no spot of the one kind, one of the other comes.
            if (mob == null) mob = wet ? overLand(p, next) : water ? outOfWater(p, threat) : null;
        }
        if (mob == null) return false;
        if (mob instanceof Ray) {
            came.merge(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()), 1, Integer::sum);
            return true;
        }
        if (feet != null) {
            crowd.removeWalker(index);
            if (crowd.left() == 0) disband();
        } else if (fromWater > 0) fromWater--;
        left--;
        // Those of the water have no elites: one that would be is as the others.
        if (elite) elites--;
        arrived(mob, false);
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
            ResourceLocation next = mix.drawFromWater(threat, size, this::came, BuiltInRegistries.ENTITY_TYPE::containsKey,
                    e -> e.waters().are(level, bed) && level.noCollision(BuiltInRegistries.ENTITY_TYPE.get(e.entity()).getSpawnAABB(feet.x, feet.y, feet.z)), level.random);
            Mob mob = next == null ? null : spawn(BuiltInRegistries.ENTITY_TYPE.get(next), bed, p);
            if (mob != null) return mob;
        }
        return null;
    }

    private @Nullable Mob spawn(EntityType<?> type, BlockPos at, ServerPlayer towards) {
        return spawn(type, Vec3.atBottomCenterOf(at), towards, null);
    }

    private @Nullable Mob spawn(EntityType<?> type, Vec3 feet, ServerPlayer towards, @Nullable Walkers.Walker walker) {
        if (!(type.create(level) instanceof Mob mob)) return null;
        float yaw = (float) (Mth.atan2(towards.getZ() - feet.z, towards.getX() - feet.x) * Mth.RAD_TO_DEG) - 90;
        mob.moveTo(feet.x, feet.y, feet.z, yaw, 0);
        SpawnOrigin.mark(mob, SpawnOrigin.of(SpawnOrigin.Kind.NATURAL, CAUSE));
        MobSpawnEvent.PositionCheck check = new MobSpawnEvent.PositionCheck(mob, level, MobSpawnType.EVENT, null);
        NeoForge.EVENT_BUS.post(check);
        if (check.getResult() == MobSpawnEvent.PositionCheck.Result.FAIL || !mob.checkSpawnObstruction(level)) return null;
        if (mob instanceof Ray ray) ray.join(id, towards, left, Hordes.seed(level));
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.EVENT, null);
        if (walker != null && type == InfectedTypes.SHAMBLER.get() && mob instanceof Infected infected) {
            infected.takeAfter(crowd.look(walker.look));
            infected.setHealth(infected.getMaxHealth());
        }
        if (mob.isSpawnCancelled()) return null;
        Entity load = mob instanceof Ray ? mob.getFirstPassenger() : null;
        boolean added = level.tryAddFreshEntityWithPassengers(mob);
        // Other mobs may deliberately be replaced on joining. Only a ray needs both joins to succeed.
        if (!(mob instanceof Ray)) return added ? mob : null;
        if (!added || !mob.isAddedToLevel() || load != null && !load.isAddedToLevel()) {
            if (load != null) load.discard();
            mob.discard();
            return null;
        }
        if (load instanceof Mob passenger) lift(passenger);
        return mob;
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
            Vec3 feet = Vec3.atBottomCenterOf(at);
            if (fits(type, at, feet) && !seen(feet, type.getHeight(), q -> true)) found.add(at);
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

    private boolean fits(EntityType<?> type, BlockPos at, Vec3 feet) {
        return (SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, at, type) || onIce(type, at))
                && level.noCollision(type.getSpawnAABB(feet.x, feet.y, feet.z)) && mayBe(at);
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
                && new LoadedBlocks(level).clip(new ClipContext(eye, head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, (Entity) p)).getType() == HitResult.Type.MISS;
    }
}
