package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Target;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A squad's brain (design doc: companions, squad AI, 结构): one for every squad with companions on duty in a world, on the
 * server, thinking every {@link #EVERY} ticks. Each round it reads its players ({@link Leader}), what the squad sees
 * ({@link Blackboard}), and each player's orders ({@link Squads#orders}: only her own player's orders bind a companion,
 * and one he selected takes his order alone); lists the jobs there are (a place in his formation, a point to hold or go
 * to, a door, someone to help up and someone to cover that) and hands them out one each ({@link Assign}), by fit: what
 * she is good at, her gun, how far she is, her wounds, and the job she is on counting more. A job no one can do is said.
 * A new order reaches each a moment after she hears it, at her own pace; one of them answers it.
 */
public final class SquadBrain {
    public static final int EVERY = 5;
    /** How far the squad sees (blocks); how wide companions and players see (degrees); all round within {@link #NEAR}. */
    static final double SIGHT = 48, NEAR = 6;
    static final float COMPANION_FOV = 150, PLAYER_FOV = 110;
    /** How long a player's sighting takes to reach the companions, as if called out (ticks, about half a second). */
    static final int CALLOUT = 10;
    /** How much more the job she is on counts for her (so she does not change back and forth). */
    static final double KEEP = 0.3;
    /** How long a squad player's companions may fire after he fired, or the squad was seen or hit (ticks), at least. */
    static final int RELEASE = 600;
    /** Quiet this long (no enemy known), the fight is over and they go back to waiting for his lead (ticks). */
    static final int OVER = 200;
    /** Where she watches from about a halted player: the ring's radius (blocks), a marksman's, and a resting one's. */
    static final double RING = 3.0, RING_FAR = 4.5, REST_NEAR = 2.0;
    /** How long one keeps watch while the others rest (ticks). */
    static final int WATCH_TURN = 900;
    /** Between two of the resting ones' chats (ticks, before her chattiness). */
    static final int CHAT_LEAST = 400, CHAT_MORE = 400;
    /** How long a job she could not get to is not hers to try (ticks). */
    static final int UNREACHABLE = 200;
    /** A job's weight: an order, and someone down (first of all). */
    static final double ORDERED = 10, HELP = 100, COVER = 50;

    /** What one does while the others rest. */
    public enum Rest { WATCH, CHECK_GEAR, IDLE, SIT, LIE }

    /** A companion's job, from when she takes it up, and what she did before until then. */
    public static final class Assignment {
        Job job;
        long activeAt;
        @Nullable Job before;
        Rest rest = Rest.WATCH;
        long restRolled = Long.MIN_VALUE / 2;

        Assignment(Job job) {
            this.job = job;
        }

        /** Her job at {@code now}: the new one once she has taken it up. */
        public Job now(long now) {
            return now >= activeAt || before == null ? job : before;
        }

        public Job job() {
            return job;
        }

        public long activeAt() {
            return activeAt;
        }

        public Rest rest() {
            return rest;
        }
    }

    /** An order or rule to answer: whose, and what (an order, or a rule of engagement). */
    record Answer(UUID leader, @Nullable Order order, @Nullable Engagement engagement) {}

    /** A line to say later: who, which event, when. */
    record Scheduled(CompanionEntity her, String event, Map<String, Component> fills, long at) {}

    /** Where a player stood and looked when he gave his last order. */
    record Given(Vec3 at, float yaw) {}

    /** A job there is this round: the job, who could do it and how well, and whether it must be done (an order). */
    private record Spec(Job job, ToDoubleFunction<CompanionEntity> score, boolean must, @Nullable Formation.Slot slot) {}

    final UUID key;
    final ServerLevel level;
    final List<CompanionEntity> members = new ArrayList<>();
    final List<ServerPlayer> players = new ArrayList<>();
    final Blackboard board = new Blackboard();
    final Map<UUID, Leader> leaders;
    final Map<UUID, Assignment> assigned = new HashMap<>();
    /** Where each held when told to hold where she stood (her UUID and the order's time), and those still held this round. */
    private final Map<String, Vec3> holds = new HashMap<>();
    private final java.util.Set<String> heldNow = new java.util.HashSet<>();
    private final Map<UUID, Order> lastStanding = new HashMap<>(), lastHelp = new HashMap<>();
    private final Map<UUID, Halt> lastHalt = new HashMap<>();
    private final Map<UUID, Answer> answers = new LinkedHashMap<>();
    final List<Scheduled> lines = new ArrayList<>();
    final Map<UUID, Given> given = new HashMap<>();
    private final Map<String, Long> unreachable = new HashMap<>();
    private final Map<String, Long> saidNoWay = new HashMap<>();
    long lastThink = Long.MIN_VALUE / 2;
    boolean replan;

    SquadBrain(UUID key, ServerLevel level, Map<UUID, Leader> leaders) {
        this.key = key;
        this.level = level;
        this.leaders = leaders;
    }

    // --- a round

    void think(long now) {
        lastThink = now;
        replan = false;
        for (ServerPlayer p : players) leader(p, now).sample(p, now);
        perceive(now);
        plan(now);
    }

    Leader leader(ServerPlayer p, long now) {
        return leaders.computeIfAbsent(p.getUUID(), id -> new Leader(p, now));
    }

    public @Nullable Leader leaderOf(UUID id) {
        return leaders.get(id);
    }

    public Blackboard board() {
        return board;
    }

    public List<ServerPlayer> players() {
        return players;
    }

    public List<CompanionEntity> members() {
        return members;
    }

    /** Whether {@code e} is one of the squad: its players, its companions, or anyone the lib's squads put with them. */
    public boolean ours(Entity e) {
        if (players.contains(e) || members.contains(e)) return true;
        return !players.isEmpty() && SquadView.get().sameSquad(players.getFirst(), e);
    }

    /** What the squad sees: the enemies in sight of a companion now, or of a player a moment ago. */
    private void perceive(long now) {
        AABB box = null;
        for (Entity e : members) box = box == null ? e.getBoundingBox() : box.minmax(e.getBoundingBox());
        for (Entity e : players) box = box == null ? e.getBoundingBox() : box.minmax(e.getBoundingBox());
        if (box == null) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box.inflate(SIGHT), e -> board.enemy(e, now) && !ours(e))) {
            UUID by = null;
            for (CompanionEntity c : members) {
                if (Duty.canAct(c) && sees(c, e, COMPANION_FOV, c.getYHeadRot())) {
                    by = c.getUUID();
                    break;
                }
            }
            if (by != null) {
                board.know(e, now, by);
                board.sighted.remove(e.getUUID());
                continue;
            }
            ServerPlayer saw = null;
            for (ServerPlayer p : players) {
                if (sees(p, e, PLAYER_FOV, p.getYHeadRot())) {
                    saw = p;
                    break;
                }
            }
            if (saw == null) {
                board.sighted.remove(e.getUUID());
            } else {
                long since = board.sighted.computeIfAbsent(e.getUUID(), id -> now);
                if (now - since >= CALLOUT) board.know(e, now, saw.getUUID());
            }
        }
        board.forget(now);
        for (Blackboard.Known k : board.threats.values()) {
            if (k.who() instanceof Mob mob && mob.getTarget() != null && ours(mob.getTarget())) board.seenAt = now;
        }
        boolean fight = board.seenAt >= now - EVERY || board.hitAt >= now - EVERY;
        for (ServerPlayer p : players) {
            Leader l = leader(p, now);
            if (fight) l.releasedUntil = Math.max(l.releasedUntil, now + RELEASE);
            else if (board.quietSince != Long.MIN_VALUE / 2 && now - board.quietSince > OVER) l.releasedUntil = Math.min(l.releasedUntil, now);
            if (!board.threats.isEmpty() && l.releasedUntil > now) l.releasedUntil = Math.max(l.releasedUntil, now + OVER);
        }
    }

    /** Whether {@code viewer} sees {@code e}: in sight range, within its field of view (all round close by), nothing between. */
    static boolean sees(LivingEntity viewer, LivingEntity e, float fov, float headYaw) {
        double d = viewer.distanceToSqr(e);
        if (d > SIGHT * SIGHT) return false;
        if (d > NEAR * NEAR) {
            Vec3 to = e.position().subtract(viewer.position());
            float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG);
            if (Math.abs(Mth.wrapDegrees(yaw - headYaw)) > fov / 2) return false;
        }
        return viewer.hasLineOfSight(e);
    }

    /** Whether {@code leader}'s companions may fire on his lead now (跟我开火): he fired, or the squad was seen or hit. */
    public boolean released(UUID leader, long now) {
        Leader l = leaders.get(leader);
        return l != null && (l.releasedUntil > now || now - l.firedAt <= RELEASE);
    }

    // --- the jobs

    private void plan(long now) {
        heldNow.clear();
        List<CompanionEntity> able = new ArrayList<>();
        for (CompanionEntity c : members) if (Duty.canAct(c)) able.add(c);
        List<Spec> specs = new ArrayList<>();
        Map<UUID, List<CompanionEntity>> byLeader = new LinkedHashMap<>();
        for (CompanionEntity c : able) byLeader.computeIfAbsent(c.getOwnerUUID(), id -> new ArrayList<>()).add(c);
        Map<UUID, Halt> halts = new HashMap<>();
        for (Map.Entry<UUID, List<CompanionEntity>> e : byLeader.entrySet()) {
            ServerPlayer p = player(e.getKey());
            if (p == null) continue;
            Leader l = leader(p, now);
            Orders orders = Squads.orders(p);
            Map<Order, List<CompanionEntity>> groups = new LinkedHashMap<>();
            for (CompanionEntity c : e.getValue()) groups.computeIfAbsent(orders.standing(c.getUUID()), o -> new ArrayList<>()).add(c);
            Halt halt = Halt.of(l.still(now), board.anyKnown());
            halts.put(p.getUUID(), halt);
            for (Map.Entry<Order, List<CompanionEntity>> g : groups.entrySet()) standing(specs, p, l, g.getKey(), g.getValue(), halt, now);
            // Ordered to help someone up: one goes, one covers.
            Map<Order, List<CompanionEntity>> helps = new LinkedHashMap<>();
            for (CompanionEntity c : e.getValue()) {
                Order help = orders.help(c.getUUID());
                if (help != null && help.target() != null && help.target().entity() != null) helps.computeIfAbsent(help, o -> new ArrayList<>()).add(c);
            }
            for (Map.Entry<Order, List<CompanionEntity>> h : helps.entrySet()) {
                Entity who = level.getEntity(h.getKey().target().entity());
                if (who instanceof LivingEntity down && MedicalApi.get().isDowned(down)) help(specs, down, h.getValue(), ORDERED * 9, true);
            }
        }
        // Someone of the squad down: whoever fits best goes, whatever else (玩家倒地最优先).
        for (ServerPlayer p : players) {
            if (MedicalApi.get().isDowned(p) && specs.stream().noneMatch(s -> s.job().kind() == Job.Kind.HELP_UP && p.getUUID().equals(s.job().about()))) {
                help(specs, p, null, HELP, false);
            }
        }
        holds.keySet().retainAll(heldNow);
        if (able.isEmpty()) return;

        double[][] score = new double[able.size()][specs.size()];
        int[] kept = new int[able.size()];
        for (int m = 0; m < able.size(); m++) {
            CompanionEntity c = able.get(m);
            Assignment a = assigned.get(c.getUUID());
            kept[m] = -1;
            for (int j = 0; j < specs.size(); j++) {
                Spec s = specs.get(j);
                Long until = unreachable.get(c.getUUID() + "|" + s.job().key());
                score[m][j] = until != null && until > now ? Assign.CANNOT : s.score().applyAsDouble(c);
                if (a != null && a.job.key().equals(s.job().key())) kept[m] = j;
            }
        }
        int[] chosen = Assign.best(score, kept, KEEP);

        // Who takes up a new job a moment later: an order just heard, or getting up as her player moves on.
        List<CompanionEntity> delayed = new ArrayList<>();
        Map<UUID, Job> jobs = new HashMap<>();
        for (int m = 0; m < able.size(); m++) {
            CompanionEntity c = able.get(m);
            Job job = chosen[m] < 0 ? Job.stay(c.position(), c.getYRot()) : laid(c, specs.get(chosen[m]), halts, now);
            jobs.put(c.getUUID(), job);
            Assignment a = assigned.get(c.getUUID());
            Order standing = player(c.getOwnerUUID()) == null ? null : Squads.orders(c.getOwnerUUID()).standing(c.getUUID());
            Order help = player(c.getOwnerUUID()) == null ? null : Squads.orders(c.getOwnerUUID()).help(c.getUUID());
            boolean heard = a != null && (standing != null && !standing.equals(lastStanding.get(c.getUUID())) || help != null && !help.equals(lastHelp.get(c.getUUID())));
            Halt was = lastHalt.get(c.getUUID());
            boolean gettingUp = job.kind() == Job.Kind.FORMATION && job.halt() == Halt.MOVING && was != null && was.halted();
            if (a == null) {
                a = new Assignment(job);
                a.activeAt = now;
                assigned.put(c.getUUID(), a);
            } else {
                boolean changed = !a.job.key().equals(job.key()) || gettingUp;
                if (changed && (heard || gettingUp)) {
                    a.before = a.now(now);
                    delayed.add(c);
                } else if (now >= a.activeAt) {
                    a.before = null;
                }
                a.job = job;
            }
            if (standing != null) lastStanding.put(c.getUUID(), standing);
            if (help != null) lastHelp.put(c.getUUID(), help);
            else lastHelp.remove(c.getUUID());
            lastHalt.put(c.getUUID(), job.kind() == Job.Kind.FORMATION ? job.halt() : Halt.MOVING);
            board.watched.put(c.getUUID(), job.yaw());
        }
        stagger(delayed, now);
        halts(able, halts, now);
        answer(able, specs, chosen, now);
        noWay(able, specs, chosen, score, now);
        assigned.keySet().removeIf(id -> able.stream().noneMatch(c -> c.getUUID().equals(id)));
    }

    /**
     * Each of {@code delayed} takes up her new job after her own reaction (her character's), none at the same moment as
     * another (at least two ticks apart), so they do not move in lockstep.
     */
    private void stagger(List<CompanionEntity> delayed, long now) {
        if (delayed.isEmpty()) return;
        List<long[]> at = new ArrayList<>();
        for (int i = 0; i < delayed.size(); i++) at.add(new long[] {now + delayed.get(i).persona().reactionTicks(delayed.get(i).getRandom()), i});
        at.sort(Comparator.comparingLong(a -> a[0]));
        long prev = Long.MIN_VALUE / 2;
        for (long[] a : at) {
            long t = Math.max(a[0], prev + 2);
            assigned.get(delayed.get((int) a[1]).getUUID()).activeAt = t;
            prev = t;
        }
    }

    /** The jobs of a group of one player's companions under one standing order. */
    private void standing(List<Spec> specs, ServerPlayer p, Leader l, Order order, List<CompanionEntity> group, Halt halt, long now) {
        UUID pid = p.getUUID();
        Given at = given.getOrDefault(pid, new Given(p.position(), p.getYRot()));
        switch (order.kind()) {
            case FOLLOW, REGROUP -> {
                boolean regroup = order.kind() == OrderKind.REGROUP;
                List<Formation.Slot> slots = Formation.slots(l.ground, group.size(), l.pace(regroup), l.weapon, l.wideOnRight);
                for (int i = 0; i < slots.size(); i++) {
                    Formation.Slot slot = slots.get(i);
                    Vec3 base = Formation.at(p.position(), l.travel, slot);
                    Job job = new Job(Job.Kind.FORMATION, "form|" + pid + "|" + slot.kind().key() + "|" + i, pid, base, 0, null, slot.kind(), slot.high(), halt, regroup);
                    specs.add(new Spec(job, c -> group.contains(c)
                            ? ORDERED + Formation.fit(c.persona().specialty(), c.weapon(), c.persona().bravery(), slot.kind()) - 0.02 * c.position().distanceTo(base) - wounds(c, slot.kind().flank())
                            : Assign.CANNOT, false, slot));
                }
            }
            case HOLD, MOVE_TO -> {
                Target t = order.target();
                if (t == null) {
                    // Each holds where she stood when told, watching her own way round.
                    List<Float> ways = spread(at.yaw(), group.size());
                    for (int i = 0; i < group.size(); i++) {
                        CompanionEntity her = group.get(i);
                        String key = her.getUUID() + "|" + order.givenAt();
                        heldNow.add(key);
                        Vec3 spot = holds.computeIfAbsent(key, k -> her.position());
                        Job job = new Job(Job.Kind.HOLD, "hold|" + her.getUUID() + "|" + order.givenAt(), pid, spot, ways.get(i), null, null, false, Halt.MOVING, false);
                        specs.add(new Spec(job, c -> c == her ? ORDERED + 1 : Assign.CANNOT, false, null));
                    }
                } else {
                    ring(specs, pid, "hold|" + pid + "|" + order.givenAt(), t.pos(), facing(at.at(), t.pos(), at.yaw()), group, Job.Kind.HOLD,
                            order.kind() == OrderKind.MOVE_TO || order.target() != null);
                }
            }
            case RETREAT -> {
                Vec3 to = order.target() != null ? order.target().pos() : p.position().add(Formation.travel(at.yaw()).scale(-16));
                Vec3 enemies = board.enemies();
                float back = enemies != null ? yawOf(to, enemies) : yawOf(to, at.at());
                ring(specs, pid, "retreat|" + pid + "|" + order.givenAt(), to, back, group, Job.Kind.RETREAT, true);
            }
            case STACK -> door(specs, p, order, group, at, true);
            case HOLD_DOOR -> door(specs, p, order, group, at, false);
            default -> {}
        }
    }

    /**
     * Places about a point for a group to hold: the point itself for one; for more, a ring 2 blocks out, the first toward
     * where the player looked, each facing out.
     */
    private void ring(List<Spec> specs, UUID pid, String key, Vec3 centre, float facing, List<CompanionEntity> group, Job.Kind kind, boolean urgent) {
        int n = group.size();
        for (int i = 0; i < n; i++) {
            float yaw = n == 1 ? facing : Mth.wrapDegrees(facing + i * 360F / n);
            Vec3 spot = n == 1 ? centre : centre.add(Formation.travel(yaw).scale(2.0));
            Job job = new Job(kind, key + "|" + i, pid, spot, yaw, null, null, false, Halt.MOVING, urgent);
            specs.add(new Spec(job, c -> group.contains(c) ? ORDERED + 1 - 0.03 * c.position().distanceTo(spot) : Assign.CANNOT, true, null));
        }
    }

    /**
     * The places at a door, on the side the player aimed from: to stack, against the wall either side of it, nearest first
     * (assault, shotguns and submachine guns nearest, breachers by the door, the medic last); to hold it, off its line on
     * either side, 4 blocks out and then 6, facing it.
     */
    private void door(List<Spec> specs, ServerPlayer p, Order order, List<CompanionEntity> group, Given at, boolean stack) {
        Target t = order.target();
        if (t == null || t.block() == null) return;
        BlockPos door = t.block();
        Direction out = t.face() != null && t.face().getAxis().isHorizontal() ? t.face() : Direction.getNearest(p.getX() - door.getX() - 0.5, 0, p.getZ() - door.getZ() - 0.5);
        if (!out.getAxis().isHorizontal()) out = Direction.NORTH;
        Direction along = out.getClockWise();
        Vec3 middle = Vec3.atBottomCenterOf(door);
        int n = Math.max(group.size(), 2);
        for (int i = 0; i < n; i++) {
            int side = i % 2 == 0 ? 1 : -1, step = i / 2 + 1;
            BlockPos cell = stack ? door.relative(out).relative(along, side * step) : door.relative(out, 4 + 2 * (i / 2)).relative(along, side * (3 + i / 2));
            Vec3 spot = Vec3.atBottomCenterOf(cell);
            float yaw = yawOf(spot, middle);
            int index = i;
            Job job = new Job(stack ? Job.Kind.STACK : Job.Kind.DOOR, (stack ? "stack|" : "door|") + door.asLong() + "|" + i, p.getUUID(), spot, yaw, null, null, false,
                    Halt.MOVING, true);
            specs.add(new Spec(job, c -> group.contains(c)
                    ? ORDERED + (stack ? stackFit(c) * (n - index) / n : 1) - 0.02 * c.position().distanceTo(spot) : Assign.CANNOT, true, null));
        }
    }

    /** How near the door she belongs in a stack: assault, breacher, the rest, the medic last; a short gun nearer. */
    static double stackFit(CompanionEntity c) {
        double by = switch (c.persona().specialty()) {
            case ASSAULT -> 1.0;
            case BREACHER -> 0.9;
            case SUPPORT -> 0.5;
            case MARKSMAN -> 0.3;
            case MEDIC -> 0.2;
        };
        return by + switch (c.weapon()) {
            case SHOTGUN, SMG -> 0.5;
            case PISTOL -> 0.3;
            case RIFLE, NONE -> 0.2;
            default -> 0;
        };
    }

    /** Someone down: one to help them up (a medic first, then the nearest), and, with another to spare, one to cover her. */
    private void help(List<Spec> specs, LivingEntity down, @Nullable List<CompanionEntity> bound, double weight, boolean ordered) {
        Vec3 at = down.position();
        Vec3 enemies = board.enemies();
        Job helping = new Job(Job.Kind.HELP_UP, "help|" + down.getUUID(), null, at, 0, down.getUUID(), null, false, Halt.MOVING, true);
        specs.add(new Spec(helping, c -> (bound == null || bound.contains(c)) && c != down
                ? weight + (c.persona().specialty() == Specialty.MEDIC ? 0.5 : 0) - 0.02 * c.position().distanceTo(at) - wounds(c, true) : Assign.CANNOT, ordered, null));
        float out = enemies != null ? yawOf(at, enemies) : yawOf(players.isEmpty() ? at : players.getFirst().position(), at);
        Vec3 spot = at.add(Formation.travel(out).scale(2.5));
        Job covering = new Job(Job.Kind.COVER, "cover|" + down.getUUID(), null, spot, out, down.getUUID(), null, false, Halt.MOVING, true);
        // Covering takes something to fire with: a gun with a round in it or among what she carries.
        specs.add(new Spec(covering, c -> (bound == null || bound.contains(c)) && c != down && armed(c)
                ? weight / 2 + (c.persona().specialty() == Specialty.SUPPORT || c.weapon() == WeaponClass.MG ? 0.3 : 0) - 0.02 * c.position().distanceTo(spot) : Assign.CANNOT, false, null));
    }

    /** Whether she has something to fire with: a gun with a round in it, or one among what she carries. */
    static boolean armed(CompanionEntity c) {
        dev.apoc.mobs.bandit.gun.Firearm gun = c.firearm();
        return gun != null && (gun.loaded(c) || gun.hasRounds(c, dev.apoc.companion.Carried.of(c)));
    }

    /** How much her wounds count against a job out in front: the worse hurt, the less she fits. */
    static double wounds(CompanionEntity c, boolean exposed) {
        return exposed ? 0.5 * (1 - c.getHealth() / c.getMaxHealth()) : 0;
    }

    /** The job as she does it: her place in the formation as her gun and his halt put it, and where she watches. */
    private Job laid(CompanionEntity c, Spec spec, Map<UUID, Halt> halts, long now) {
        Job job = spec.job();
        if (job.kind() != Job.Kind.FORMATION || spec.slot() == null) return job;
        ServerPlayer p = player(job.leader());
        Leader l = p == null ? null : leaders.get(p.getUUID());
        if (p == null || l == null) return job;
        Halt halt = halts.getOrDefault(p.getUUID(), Halt.MOVING);
        float travel = Formation.yaw(l.travel);
        Formation.Slot placed = Formation.place(spec.slot(), c.weapon());
        if (halt == Halt.MOVING) {
            return new Job(job.kind(), job.key(), job.leader(), Formation.at(p.position(), l.travel, placed), Mth.wrapDegrees(travel + placed.sector()), null,
                    job.slot(), placed.high(), halt, job.urgent());
        }
        float ring = ringWay(c, p.getUUID());
        if (halt == Halt.WATCH) {
            return new Job(job.kind(), job.key(), job.leader(), Formation.at(p.position(), l.travel, placed), Mth.wrapDegrees(travel + ring), null, job.slot(),
                    placed.high(), halt, false);
        }
        Assignment a = assigned.get(c.getUUID());
        boolean resting = halt == Halt.REST && a != null && a.rest != Rest.WATCH;
        double radius = resting ? REST_NEAR : c.weapon() == WeaponClass.MARKSMAN ? RING_FAR : RING;
        Vec3 spot = p.position().add(Formation.travel(travel + ring).scale(radius));
        return new Job(job.kind(), job.key(), job.leader(), spot, Mth.wrapDegrees(travel + ring), null, job.slot(), placed.high(), halt, false);
    }

    /**
     * Which way round she watches while her player halts: the ring's ways ({@link Formation#ring}) handed to his
     * following companions so that together they turn the least from their places' own ways.
     */
    private float ringWay(CompanionEntity her, UUID leader) {
        List<CompanionEntity> his = new ArrayList<>();
        List<Float> ways = new ArrayList<>();
        for (CompanionEntity c : members) {
            Assignment a = assigned.get(c.getUUID());
            if (Duty.canAct(c) && leader.equals(c.getOwnerUUID()) && a != null && a.job.kind() == Job.Kind.FORMATION && a.job.slot() != null) {
                his.add(c);
                ways.add(slotWay(a.job.slot()));
            }
        }
        if (!his.contains(her)) {
            his.add(her);
            ways.add(180F);
        }
        List<Float> ring = Formation.ring(his.size());
        int[] best = Rings.least(ways, ring);
        return ring.get(best[his.indexOf(her)]);
    }

    /** A place's own way, for sorting: left negative, right positive, behind 180. */
    private static float slotWay(SlotKind kind) {
        return switch (kind) {
            case FORWARD -> -70;
            case CLOSE -> 35;
            case WIDE -> 90;
            case REAR_HIGH -> 120;
            case REAR_GUARD -> 180;
        };
    }

    /**
     * As each player halts: crouching to watch, one of his companions says so (as chatty as she is). Once he has rested a
     * while ({@link Halt#REST}) one keeps watch, by turns; the others rest, each her own way: see to her gun, stand easy,
     * or, under a roof, sit or lie down; now and then one of them chats.
     */
    private void halts(List<CompanionEntity> able, Map<UUID, Halt> halts, long now) {
        for (Map.Entry<UUID, Halt> e : halts.entrySet()) {
            Leader l = leaders.get(e.getKey());
            if (l == null) continue;
            Halt was = l.halt, halt = e.getValue();
            l.halt = halt;
            List<CompanionEntity> his = new ArrayList<>();
            for (CompanionEntity c : able) {
                Assignment a = assigned.get(c.getUUID());
                if (e.getKey().equals(c.getOwnerUUID()) && a != null && a.job.kind() == Job.Kind.FORMATION) his.add(c);
            }
            if (his.isEmpty()) continue;
            his.sort(Comparator.comparing(CompanionEntity::getUUID));
            if (halt == Halt.RING && was != Halt.RING && was != Halt.REST) {
                CompanionEntity c = his.stream().max(Comparator.comparingDouble(o -> o.persona().chattiness())).orElseThrow();
                if (c.getRandom().nextFloat() < c.persona().chattiness()) lines.add(new Scheduled(c, Lines.HALT_WATCH, Map.of(), now + c.persona().fastest()));
            }
            if (halt != Halt.REST) {
                for (CompanionEntity c : his) assigned.get(c.getUUID()).rest = Rest.WATCH;
                continue;
            }
            boolean turn = was != Halt.REST || now >= l.sentryUntil;
            if (turn) {
                l.sentry = was != Halt.REST ? 0 : l.sentry + 1;
                l.sentryUntil = now + WATCH_TURN;
                if (was != Halt.REST) l.chatAt = now + 100;
            }
            // One keeps watch while the others rest; alone, she rests and watches by turns (her player is there).
            CompanionEntity sentry = his.size() > 1 ? his.get(Math.floorMod(l.sentry, his.size())) : Math.floorMod(l.sentry, 2) == 1 ? his.getFirst() : null;
            for (CompanionEntity c : his) {
                Assignment a = assigned.get(c.getUUID());
                if (c == sentry) {
                    a.rest = Rest.WATCH;
                } else if (turn || a.rest == Rest.WATCH) {
                    boolean roofed = Terrain.roofed(level, BlockPos.containing(a.job.anchor()));
                    List<Rest> ways = roofed ? List.of(Rest.CHECK_GEAR, Rest.IDLE, Rest.SIT, Rest.LIE, Rest.SIT) : List.of(Rest.CHECK_GEAR, Rest.IDLE, Rest.IDLE);
                    a.rest = ways.get(c.getRandom().nextInt(ways.size()));
                }
            }
            List<CompanionEntity> talkers = his.stream().filter(c -> c != sentry).toList();
            if (now >= l.chatAt && !talkers.isEmpty() && !Speech.busy(his.getFirst())) {
                CompanionEntity talker = talkers.get(talkers.size() <= 1 ? 0 : level.getRandom().nextInt(talkers.size()));
                Persona who = talker.persona();
                if (Speech.say(talker, Lines.REST_CHAT, Map.of())) l.chatAt = now + (long) ((CHAT_LEAST + talker.getRandom().nextInt(CHAT_MORE)) * who.chatter());
            }
        }
    }

    // --- answering orders

    /** {@code leader} gave an order, or changed his rule: one of his companions answers it this round. */
    void heard(ServerPlayer leader, @Nullable Order order, @Nullable Engagement engagement) {
        answers.put(leader.getUUID(), new Answer(leader.getUUID(), order, engagement));
        if (order != null) given.put(leader.getUUID(), new Given(leader.position(), leader.getYRot()));
        replan = true;
    }

    /** Each order heard is answered by one voice: hers if it was for her alone, else the one who takes it up first. */
    private void answer(List<CompanionEntity> able, List<Spec> specs, int[] chosen, long now) {
        for (Answer answer : answers.values()) {
            List<CompanionEntity> his = new ArrayList<>();
            for (CompanionEntity c : able) if (answer.leader().equals(c.getOwnerUUID())) his.add(c);
            if (his.isEmpty()) continue;
            String event;
            Map<String, Component> fills = Map.of();
            CompanionEntity who;
            if (answer.engagement() != null) {
                event = switch (answer.engagement()) {
                    case FREE_FIRE -> Lines.ACK_ROE_FREE;
                    case ON_MY_LEAD -> Lines.ACK_ROE_LEAD;
                    case HOLD_FIRE -> Lines.ACK_ROE_HOLD;
                };
                who = first(his, now);
            } else {
                Order order = answer.order();
                UUID to = order.to();
                List<CompanionEntity> bound = to == null ? his : his.stream().filter(c -> c.getUUID().equals(to)).toList();
                if (bound.isEmpty()) continue;
                event = switch (order.kind()) {
                    case FOLLOW -> Lines.ACK_FOLLOW;
                    case HOLD, HOLD_DOOR -> Lines.ACK_HOLD;
                    case MOVE_TO -> Lines.ACK_MOVE;
                    case REGROUP -> Lines.ACK_REGROUP;
                    case RETREAT -> Lines.ACK_RETREAT;
                    case STACK -> Lines.ACK_STACK;
                    case FOCUS_FIRE -> Lines.ACK_FOCUS;
                    case HELP_UP -> Lines.REVIVING;
                };
                who = null;
                if (order.kind() == OrderKind.HELP_UP && order.target() != null) {
                    for (int m = 0; m < able.size(); m++) {
                        if (chosen[m] >= 0 && specs.get(chosen[m]).job().kind() == Job.Kind.HELP_UP && order.target().entity() != null
                                && order.target().entity().equals(specs.get(chosen[m]).job().about()) && bound.contains(able.get(m))) who = able.get(m);
                    }
                    Entity down = order.target().entity() == null ? null : level.getEntity(order.target().entity());
                    if (down != null) fills = Speech.name(down.getDisplayName());
                }
                if (who == null) who = first(bound, now);
            }
            Assignment a = assigned.get(who.getUUID());
            long at = a != null && a.activeAt > now ? a.activeAt : now + who.persona().reactionTicks(who.getRandom());
            lines.removeIf(s -> s.her().getOwnerUUID() != null && s.her().getOwnerUUID().equals(answer.leader()) && s.event().startsWith("ack_"));
            lines.add(new Scheduled(who, event, fills, at));
        }
        answers.clear();
    }

    /** Of {@code his}, the one who takes up her job first (the quickest to react). */
    private CompanionEntity first(List<CompanionEntity> his, long now) {
        CompanionEntity best = his.getFirst();
        long soonest = Long.MAX_VALUE;
        for (CompanionEntity c : his) {
            Assignment a = assigned.get(c.getUUID());
            long t = a == null ? now : Math.max(now, a.activeAt);
            if (t < soonest) {
                soonest = t;
                best = c;
            }
        }
        return best;
    }

    /** Says the lines whose time has come. Every tick. */
    void speak(long now) {
        if (lines.isEmpty()) return;
        List<Scheduled> due = new ArrayList<>();
        lines.removeIf(s -> {
            if (now < s.at()) return false;
            due.add(s);
            return true;
        });
        for (Scheduled s : due) if (s.her().isAlive() && !s.her().isRemoved()) Speech.say(s.her(), s.event(), s.fills());
    }

    // --- what no one can do

    /** She could not get to {@code job}: not hers to try for a while. */
    void unreachable(CompanionEntity her, Job job, long now) {
        unreachable.put(her.getUUID() + "|" + job.key(), now + UNREACHABLE);
        replan = true;
    }

    /**
     * A job that must be done (an order, someone to help up) that no one could take, though there were companions to:
     * none could get there. One of them says so.
     */
    private void noWay(List<CompanionEntity> able, List<Spec> specs, int[] chosen, double[][] score, long now) {
        unreachable.values().removeIf(until -> until <= now);
        saidNoWay.values().removeIf(until -> until <= now);
        boolean[] taken = new boolean[specs.size()];
        for (int c : chosen) if (c >= 0) taken[c] = true;
        for (int j = 0; j < specs.size(); j++) {
            Spec s = specs.get(j);
            if (!s.must() || taken[j]) continue;
            CompanionEntity said = null;
            boolean anyBound = false;
            for (int m = 0; m < able.size(); m++) {
                boolean bound = s.score().applyAsDouble(able.get(m)) != Assign.CANNOT;
                if (!bound) continue;
                anyBound = true;
                if (score[m][j] != Assign.CANNOT) {
                    anyBound = false; // someone could, but had better to do
                    break;
                }
                said = able.get(m);
            }
            if (anyBound && said != null && !saidNoWay.containsKey(s.job().key())) {
                saidNoWay.put(s.job().key(), now + UNREACHABLE * 2L);
                Speech.sayText(said, "apoc_companion.squad.say.no_way", Map.of(), UNREACHABLE);
            }
        }
    }

    // --- helpers

    private @Nullable ServerPlayer player(@Nullable UUID id) {
        if (id == null) return null;
        for (ServerPlayer p : players) if (p.getUUID().equals(id)) return p;
        return null;
    }

    /** {@code n} ways round, the first {@code first}, evenly apart. */
    private static List<Float> spread(float first, int n) {
        List<Float> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(Mth.wrapDegrees(first + i * 360F / Math.max(1, n)));
        return out;
    }

    /** The yaw from {@code from} toward {@code to}. */
    static float yawOf(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(-(to.x - from.x), to.z - from.z) * Mth.RAD_TO_DEG);
    }

    /** Which way a point held faces: on, from where the player was toward it; where he looked, if he stood on it. */
    private static float facing(Vec3 from, Vec3 point, float looked) {
        return from.distanceToSqr(point) < 4 ? looked : yawOf(from, point);
    }

    /** {@code her}'s job now; null if she has none from this brain. */
    public @Nullable Assignment assignment(UUID her) {
        return assigned.get(her);
    }
}
