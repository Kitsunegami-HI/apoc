package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.body.Throws;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.Beds;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Order;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Orders;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Target;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ai.boat.Decks;
import dev.apoc.mobs.ai.boat.Place;
import dev.apoc.mobs.npc.Awareness;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A squad's brain (design doc: companions, squad AI, 结构): one for every squad with companions on duty in a world, on the
 * server, thinking every {@link #EVERY} ticks. Each round it reads its players ({@link Leader}), what the squad sees
 * ({@link Blackboard}), and each player's orders ({@link Squads#orders}: only her own player's orders bind a companion,
 * and one he selected takes his order alone); lists the jobs there are (a place in his formation, a point to hold or go
 * to, a door, someone to help up and someone to cover that, one held to bring round with a kit, a bed one is sent to lie
 * down in) and hands them out one each ({@link Assign}), by fit: what she is good at, her gun, how far she is, her
 * wounds, and the job she is on counting more. A job no one can do is said. One lying in a bed awake, or carried on a
 * shoulder, takes no job ({@link CompanionEntity#laidUp}); any order of her player's that reaches her gets her out of
 * the bed, and others see to her there as to anyone hurt.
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
    /** A job's weight: an order (someone down or hurt weighs more: {@link Casualties}). */
    static final double ORDERED = 10;
    /** The weight of going to lie down in a bed she was sent to: more than anything else there is (she alone may). */
    static final double BED_WEIGHT = ORDERED * 20;
    /** The surgery kit, in what is said when none of them carries one. */
    static final String SURGERY_KIT = "apoc_companion.squad.item.surgery_kit";
    /** How near the one treating her must be for one being treated by another to hold still for it (blocks). */
    static final double STILL_NEAR = 8;
    /** How far from her player she takes a position in a fight (blocks), a marksman; regrouping; from a point held. */
    static final double LEASH = 16, LEASH_MARKSMAN = 24, LEASH_REGROUP = 6, LEASH_HOLD = 8;
    /** A contact is not called out again within this long (ticks) unless it is this far from the last one (blocks). */
    static final int CONTACT_AGAIN = 100;
    static final double CONTACT_APART = 12;
    /** How long after a contact the others may answer it (ticks, at least); how likely, as chatty as she is. */
    static final int REPLY_AFTER = 30;
    /** Quiet this long after a fight (ticks), it is over: each tops off her gun ({@link TopOff}), and one says so if they fired. */
    public static final int FIGHT_OVER = 100;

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
    record Spec(Job job, ToDoubleFunction<CompanionEntity> score, boolean must, @Nullable Formation.Slot slot) {}

    final UUID key;
    final ServerLevel level;
    final List<CompanionEntity> members = new ArrayList<>();
    final List<ServerPlayer> players = new ArrayList<>();
    /**
     * Its players' companions held here (待救: {@link #rescuable}), off duty and out of {@link #members}, to be brought round
     * with a surgery kit; as of the last grouping ({@link SquadBrains}).
     */
    final List<CompanionEntity> held = new ArrayList<>();
    final Blackboard board = new Blackboard();
    final Map<UUID, Leader> leaders;
    final Map<UUID, Assignment> assigned = new HashMap<>();
    /** What kind of non-forced care/support job a directive may put off in favour of fighting. */
    private enum DeferKind { RESCUE, SELF_TREAT, SUPPORT }

    /** The job the rules gave each this round, before any outside directive ({@link TacticalDirective}). */
    private final Map<UUID, Job> ruled = new HashMap<>();
    /**
     * Those whom the rules gave someone down, self-treatment, or ally support to see to this round, which a directive may
     * have them put off: each with the fighting job she takes up instead.
     */
    private final Map<UUID, Job> deferrable = new HashMap<>();
    private final Map<UUID, DeferKind> deferKinds = new HashMap<>();
    /** Posts still held this round. A post on deck goes with the boat. */
    private final Map<String, Place> holds = new HashMap<>();
    private final java.util.Set<String> heldNow = new java.util.HashSet<>();
    private final Map<UUID, Order> lastStanding = new HashMap<>(), lastHelp = new HashMap<>();
    /** The last supply trip each took up (its job's key): going on with it is nothing new to her. */
    private final Map<UUID, String> lastTrip = new HashMap<>();
    private final Map<UUID, Halt> lastHalt = new HashMap<>();
    private final Map<UUID, Answer> answers = new LinkedHashMap<>();
    final List<Scheduled> lines = new ArrayList<>();
    final Map<UUID, Given> given = new HashMap<>();
    private final Map<String, Long> unreachable = new HashMap<>();
    private final Map<String, Long> saidNoWay = new HashMap<>();
    long lastThink = Long.MIN_VALUE / 2;
    boolean replan;
    /** Each player's retreat under fire, by his id. */
    final Map<UUID, Bound> bounds = new HashMap<>();
    /** Whom each reloading companion was on: her id to the enemy's, handed to another while she reloads. */
    final Map<UUID, UUID> handed = new HashMap<>();
    /** Those of the squad down that smoke was sent for. */
    final java.util.Set<UUID> smokedFor = new java.util.HashSet<>();
    /** Those of the squad down being dragged back in a retreat under fire: their id to where. */
    final Map<UUID, Vec3> drags = new HashMap<>();
    /** Who is to throw smoke, and where: her id to the point (a retreat, a rescue). */
    final Map<UUID, Vec3> smokes = new HashMap<>();
    /** Those of the squad down in sight of enemies who shoot, dragged out of it first: their id to where she drags them; those brought there. */
    final Map<UUID, Vec3> hauls = new HashMap<>();
    private final java.util.Set<UUID> hauled = new java.util.HashSet<>();
    /** The ways in through doors and walls under way, by the order (design doc: 实际做法：突入); words come before their round. */
    final Map<Order, Breach> breaches = new HashMap<>();
    final java.util.Set<Order> words = new java.util.HashSet<>();
    /** Flashbangs the squad's players have thrown, still in the air: one of them into a room they are stacked on is the word. */
    final List<net.minecraft.world.entity.projectile.Projectile> playerFlashes = new ArrayList<>();
    /** Following players indoors: through doorways one at a time, bounding along corridors. */
    final Indoors indoors = new Indoors();
    /** Where each one being treated by another holds still: her id to the place. */
    private final Map<UUID, Vec3> stills = new HashMap<>();
    /** Who is putting medicine on whom now: the patient's id to hers (never two on one). */
    private final Map<UUID, UUID> applying = new HashMap<>();
    /** Who of the squad was down at the last round; players gone down since, to be called out; those whose rescue was called out. */
    private final java.util.Set<UUID> wasDown = new java.util.HashSet<>(), playersDown = new java.util.HashSet<>(), calledFor = new java.util.HashSet<>();
    private boolean downSeen;
    /** Those kept down by fire now, or with an enemy on them: a casualty goes to another if another can. */
    private final java.util.Set<UUID> pinnedNow = new java.util.HashSet<>();
    /** Whether each could treat each with what she carries this round: "her id|their id". */
    private final Map<String, Boolean> kits = new HashMap<>();
    /** Whether each carries a surgery kit that brings each held one round this round: "her id|their id". */
    private final Map<String, Boolean> kitsFor = new HashMap<>();
    /** Whether each carries what stops the bleeding of each one down this round: "her id|their id". */
    private final Map<String, Boolean> staunches = new HashMap<>();
    /** Those given a fighting job of their own this round (a position, a bound): a jam of theirs their fight clears. */
    private final java.util.Set<UUID> fightsFor = new java.util.HashSet<>();
    /** After a fight, who is to top off her gun, from when (design doc: 打完补弹; {@link TopOff}): her id to the game time. */
    final Map<UUID, Long> topOff = new HashMap<>();

    /** A retreat under fire, by bounds ({@link Bounding}): which half moves now, since when, and where each mover goes. */
    static final class Bound {
        final long givenAt;
        final List<UUID> cover, move;
        int phase;
        long phaseAt;
        final Map<UUID, Vec3> spots = new HashMap<>(), holds = new HashMap<>();
        boolean done;

        Bound(long givenAt, List<UUID> cover, List<UUID> move, long now) {
            this.givenAt = givenAt;
            this.cover = cover;
            this.move = move;
            this.phaseAt = now;
        }

        /** Those moving in this bound: the movers first, then those who kept them down, by turns; alone, every other bound. */
        List<UUID> moving() {
            if (cover.isEmpty()) return phase % 2 == 0 ? move : List.of();
            return phase % 2 == 0 ? move : cover;
        }
    }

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
        target(now);
        plan(now);
        fightOver(now);
    }

    Leader leader(ServerPlayer p, long now) {
        return leaders.computeIfAbsent(p.getUUID(), id -> new Leader(p, now));
    }

    /** The doorway {@code her} is to slice the pie at, and her steps; null when she is not the one to. */
    public @Nullable Indoors.Pie pie(CompanionEntity her) {
        return her.getOwnerUUID() == null ? null : indoors.pie(her.getOwnerUUID(), her.getUUID());
    }

    /** For tests' messages: the doorway {@code leader}'s companions follow him through. */
    public String indoors(UUID leader) {
        return indoors.describe(leader);
    }

    /** For tests: who follows {@code leader} through a doorway now, in order. */
    public List<UUID> throughQueue(UUID leader) {
        return indoors.queue(leader);
    }

    /** For tests: whether {@code leader}'s companions are following him through a doorway now. */
    public boolean goingThrough(UUID leader) {
        return indoors.goingThrough(leader);
    }

    /** For tests: whether {@code leader}'s companions bound along a corridor now. */
    public boolean bounding(UUID leader) {
        return indoors.bounding(leader);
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

    /**
     * Whether {@code e} is an enemy of the squad: hostile of itself or one who hurt one of the squad ({@link
     * Blackboard#enemy}), one better let be that it has begun on all the same, or a mob after one of the squad now; never one
     * of the squad.
     */
    public boolean enemy(LivingEntity e, long now) {
        if (ours(e)) return false;
        if (board.enemy(e, now) || e.getType().is(ApocTags.Entities.LET_BE) && e.isAlive() && begunOn(e)) return true;
        return e.isAlive() && e instanceof Mob mob && mob.getTarget() != null && ours(mob.getTarget()) && !MedicalApi.get().isDowned(e);
    }

    /** Whether the squad has begun on {@code e}, which it would let be of itself: one of it was ordered to fire at it, or has just hurt it. */
    private boolean begunOn(LivingEntity e) {
        if (e.getLastHurtByMob() != null && ours(e.getLastHurtByMob())) return true;
        for (CompanionEntity c : members) {
            ServerPlayer owner = player(c.getOwnerUUID());
            Order marked = owner == null ? null : Squads.orders(owner).focus(c.getUUID());
            if (marked != null && marked.target() != null && e.getUUID().equals(marked.target().entity())) return true;
        }
        return false;
    }

    /**
     * What the squad sees (不透视): what each companion's own senses hold (apoc-mobs' {@link Awareness}: noticing over time,
     * within her field of view, remembering where one was last seen), and what the squad's players see, a moment late, as
     * if called out.
     */
    private void perceive(long now) {
        java.util.Set<UUID> seenNow = new java.util.HashSet<>();
        for (CompanionEntity c : members) {
            if (!Duty.canAct(c)) continue;
            for (Map.Entry<LivingEntity, Awareness.Sighting> s : c.awareness().known().entrySet()) {
                LivingEntity e = s.getKey();
                if (!enemy(e, now)) continue;
                Awareness.Sighting seen = s.getValue();
                if (seen.inSight()) {
                    board.know(e, e.position(), now, c.getUUID());
                    board.sighted.remove(e.getUUID());
                    seenNow.add(e.getUUID());
                } else {
                    board.remember(e, seen.at(), seen.tick(), c.getUUID());
                }
            }
        }
        AABB box = null;
        for (Entity e : members) box = box == null ? e.getBoundingBox() : box.minmax(e.getBoundingBox());
        for (Entity e : players) box = box == null ? e.getBoundingBox() : box.minmax(e.getBoundingBox());
        if (box == null) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box.inflate(SIGHT), e -> !seenNow.contains(e.getUUID()) && enemy(e, now))) {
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
                if (now - since >= CALLOUT) board.know(e, e.position(), now, saw.getUUID());
            }
        }
        board.forget(now, e -> enemy(e, now));
        for (Blackboard.Known k : board.threats.values()) {
            if (k.who() instanceof Mob mob && mob.getTarget() != null && ours(mob.getTarget())) board.seenAt = now;
        }
        if (board.anyKnown() && board.fightSince == Long.MIN_VALUE / 2) {
            board.fightSince = now;
            board.fired = false;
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

    // --- in a fight

    /**
     * Hands out whom each fires at ({@link Targeting}): one marked for focus to all it is marked for; then what threatens a
     * player most; then by weapon and specialty, spread out. Those reloading, out of rounds or with their gun jammed get
     * none, so what they were on goes to the others meanwhile.
     */
    private void target(long now) {
        if (!board.anyKnown()) {
            board.targets.clear();
            return;
        }
        List<Targeting.Shooter> shooters = new ArrayList<>();
        Map<UUID, UUID> focus = new HashMap<>();
        for (CompanionEntity c : members) {
            if (!Duty.free(c)) continue;
            boolean caring = caring(c, now), jammed = Jams.jammed(c);
            boolean able = armed(c) && !board.reloading(c.getUUID(), now) && !caring && !jammed;
            if ((caring || jammed) && board.targets.containsKey(c.getUUID())) handed.put(c.getUUID(), board.targets.get(c.getUUID()));
            shooters.add(new Targeting.Shooter(c.getUUID(), c.position(), c.weapon(), c.persona().specialty(), board.targets.get(c.getUUID()), able));
            ServerPlayer owner = player(c.getOwnerUUID());
            Order marked = owner == null ? null : Squads.orders(owner).focus(c.getUUID());
            if (marked != null && marked.target() != null && marked.target().entity() != null) focus.put(c.getUUID(), marked.target().entity());
        }
        List<Targeting.Foe> foes = new ArrayList<>();
        List<Blackboard.Known> known = board.known();
        for (Blackboard.Known k : known) {
            LivingEntity e = k.who();
            double toPlayer = Double.POSITIVE_INFINITY;
            for (ServerPlayer p : players) toPlayer = Math.min(toPlayer, p.position().distanceTo(k.at()));
            boolean onPlayer = e instanceof Mob mob && mob.getTarget() instanceof ServerPlayer p && players.contains(p)
                    && (Threats.shoots(e) || p.position().distanceTo(k.at()) <= Targeting.NEAR_PLAYER);
            int crowd = 0;
            for (Blackboard.Known o : known) if (o != k && o.at().distanceTo(k.at()) <= 6) crowd++;
            boolean handedOver = false;
            for (Map.Entry<UUID, UUID> t : handed.entrySet()) if (t.getValue().equals(e.getUUID()) && busy(t.getKey(), now)) handedOver = true;
            foes.add(new Targeting.Foe(e.getUUID(), k.at(), Threats.kind(e), Threats.weak(e), Threats.shoots(e), Threats.marksman(e), toPlayer, onPlayer, crowd,
                    handedOver));
        }
        handed.keySet().removeIf(id -> !busy(id, now));
        board.targets.clear();
        board.targets.putAll(Targeting.assign(shooters, foes, focus));
    }

    /** Whether the companion {@code id} has handed her target over: reloading, seeing to a casualty, or her gun jammed. */
    private boolean busy(UUID id, long now) {
        CompanionEntity c = member(id);
        return board.reloading(id, now) || c != null && (caring(c, now) || Jams.jammed(c));
    }

    /** Whether {@code c} is seeing to one of the squad now: treating, helping up, dragging. */
    private boolean caring(CompanionEntity c, long now) {
        Assignment a = assigned.get(c.getUUID());
        return a != null && caring(a.now(now));
    }

    /** Whether {@code j} is seeing to one of the squad: treating, helping up, bringing one held round, dragging. */
    static boolean caring(Job j) {
        return j.kind() == Job.Kind.TREAT || j.kind() == Job.Kind.HELP_UP || j.kind() == Job.Kind.RESCUE || j.kind() == Job.Kind.DRAG;
    }

    /**
     * Whether {@code her} may begin a reload that takes {@code ticks} now: no more than half the squad's companions reload at
     * once (one at least may). If she may, she is down as reloading, and her target goes to another at once.
     */
    public boolean mayReload(CompanionEntity her, int ticks, long now) {
        if (board.reloading(her.getUUID(), now)) return true;
        int able = 0;
        for (CompanionEntity c : members) if (Duty.canAct(c)) able++;
        if (board.reloadingNow(now) >= Math.max(1, able / 2)) return false;
        board.reloading.put(her.getUUID(), now + ticks);
        UUID was = board.targets.remove(her.getUUID());
        if (was != null) handed.put(her.getUUID(), was);
        replan = true;
        return true;
    }

    /** {@code her}'s reload, begun, ends at {@code until} (game time). */
    public void reloadingUntil(CompanionEntity her, long until) {
        board.reloading.put(her.getUUID(), until);
    }

    /** {@code her} is done reloading (or broke off). */
    public void reloaded(CompanionEntity her) {
        if (board.reloading.remove(her.getUUID()) != null) replan = true;
    }

    /**
     * {@code her} has just noticed {@code e} (her senses): if she is the first of them to, and no contact was called out
     * lately near it, she calls it out to her player a moment later (her reaction): its clock bearing from where he faces,
     * how far from him, what it is, and high or low. Another, not busy, may answer.
     */
    void noticed(CompanionEntity her, LivingEntity e, long now) {
        if (!enemy(e, now) || !Duty.canAct(her)) return;
        Blackboard.Known k = board.known(e.getUUID());
        if (k != null && !k.by().equals(her.getUUID()) && members.stream().anyMatch(c -> c.getUUID().equals(k.by()))) return; // another of them was first
        if (now - board.contactTick < CONTACT_AGAIN && board.contactAt != null && board.contactAt.distanceTo(e.position()) < CONTACT_APART) return;
        ServerPlayer owner = player(her.getOwnerUUID());
        if (owner == null) return;
        board.contactTick = now;
        board.contactAt = e.position();
        board.know(e, e.position(), now, her.getUUID());
        long at = now + her.persona().reactionTicks(her.getRandom());
        lines.add(new Scheduled(her, Lines.CONTACT, Callout.fills(owner.position(), owner.getYHeadRot(), e.position(), Threats.name(e)), at));
        // Another, not busy, may answer: as chatty as she is.
        for (CompanionEntity c : members) {
            if (c == her || !Duty.canAct(c) || board.reloading(c.getUUID(), now) || c.getRandom().nextFloat() >= Math.max(0.35F, c.persona().chattiness())) continue;
            lines.add(new Scheduled(c, Lines.CONTACT_REPLY, Map.of(), at + REPLY_AFTER + c.persona().reactionTicks(c.getRandom())));
            break;
        }
    }

    /**
     * A while after a fight, quiet: each whose gun wants it tops it off, one after another ({@link TopOff}); and if they
     * fired in it, the chattiest of them says it is over.
     */
    private void fightOver(long now) {
        if (board.anyKnown() || board.fightSince == Long.MIN_VALUE / 2 || board.quietSince == Long.MIN_VALUE / 2 || now - board.quietSince < FIGHT_OVER) return;
        boolean fired = board.fired;
        board.fightSince = Long.MIN_VALUE / 2;
        board.fired = false;
        board.lines.clear();
        board.reloading.clear();
        bounds.clear();
        smokes.clear();
        drags.clear();
        smokedFor.clear();
        topOffs(now);
        if (!fired) return;
        CompanionEntity talker = null;
        for (CompanionEntity c : members) if (Duty.canAct(c) && (talker == null || c.persona().chattiness() > talker.persona().chattiness())) talker = c;
        if (talker != null) Speech.say(talker, Lines.FIGHT_OVER, Map.of());
        // The others catch their breath (the voice list: the line or the breath, one of the two each).
        for (CompanionEntity c : members) if (c != talker && Duty.canAct(c)) dev.apoc.companion.speech.Reactions.make(c, dev.apoc.companion.speech.Reactions.CATCH_BREATH);
    }

    /**
     * Those whose gun wants topping off now ({@link TopOff#needs}), each from after her own reaction, none less than
     * {@link TopOff#APART} after another.
     */
    private void topOffs(long now) {
        topOff.clear();
        List<long[]> at = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            CompanionEntity c = members.get(i);
            if (Duty.free(c) && TopOff.needs(c)) at.add(new long[] {now + c.persona().reactionTicks(c.getRandom()), i});
        }
        at.sort(Comparator.comparingLong(a -> a[0]));
        long prev = Long.MIN_VALUE / 2;
        for (long[] a : at) {
            long t = Math.max(a[0], prev + TopOff.APART);
            topOff.put(members.get((int) a[1]).getUUID(), t);
            prev = t;
        }
    }

    /** {@code her} has topped off her gun after the fight, or had nothing to: not again till after the next. */
    public void toppedOff(CompanionEntity her) {
        if (topOff.remove(her.getUUID()) != null) replan = true;
    }

    /** For tests: whether {@code her} is to top off her gun after the fight, and has not yet. */
    public boolean toppingOff(UUID her) {
        return topOff.containsKey(her);
    }

    /** Whether the squad is in a fight: an enemy known. */
    public boolean fighting() {
        return board.anyKnown();
    }

    /** Where {@code her} is to throw smoke, if she is (a retreat, a rescue); taken by her as she throws it. */
    public @Nullable Vec3 smokeFor(UUID her) {
        return smokes.get(her);
    }

    public void smoked(UUID her) {
        smokes.remove(her);
    }

    // --- the jobs

    /** Downtime is a preference. An actual contact, recent fire or a player aiming always takes precedence. */
    public boolean quietFor(CompanionEntity c, long now) {
        Leader leader = leaders.get(c.getOwnerUUID());
        return leader != null && !leader.aiming && now - leader.firedAt >= FIGHT_OVER
                && !board.anyKnown() && now - board.hitAt >= FIGHT_OVER && now - board.seenAt >= FIGHT_OVER
                && board.fightSince == Long.MIN_VALUE / 2 && c.hurtTime == 0
                && !c.body().fight().pinned() && c.body().fight().sinceShot(now) >= FIGHT_OVER;
    }

    private final Map<UUID, CompanionEntity> workGuards = new HashMap<>();
    private final Map<UUID, CompanionEntity> continuingCare = new HashMap<>();

    // Keep a treatment already in progress when a teammate can take the shot. A new patient
    // still needs a safe place. A new order and a close threat both invalidate the hand-off.
    private void keepCare(List<CompanionEntity> able, long now) {
        continuingCare.clear();
        if (!fighting()) return;
        for (var c : able) {
            if (!c.body().tending() || c.getOwnerUUID() == null) continue;
            var a = assigned.get(c.getUUID());
            if (a == null) continue;
            var job = a.now(now);
            if (!caring(job) || job.about() == null || FireControl.pointBlank(c, this, now) != null) continue;
            var orders = Squads.orders(c.getOwnerUUID());
            if (orders.focus(c.getUUID()) != null || !orders.standing(c.getUUID()).equals(lastStanding.get(c.getUUID()))
                    || !java.util.Objects.equals(orders.help(c.getUUID()), lastHelp.get(c.getUUID()))) continue;
            for (var g : able) {
                if (!c.getOwnerUUID().equals(g.getOwnerUUID()) || orders.help(g.getUUID()) != null
                        || orders.bed(g.getUUID()) != null || orders.standing(g.getUUID()).kind().breach()) continue;
                if (WorkCover.covers(g, c, this, now)) {
                    continuingCare.put(job.about(), c);
                    break;
                }
            }
        }
    }

    private boolean playerRedirected(CompanionEntity c, long now) {
        if (c.getOwnerUUID() == null) return false;
        Orders orders = Squads.orders(c.getOwnerUUID());
        UUID id = c.getUUID();
        var standing = orders.standing(id);
        if (orders.focus(id) != null || orders.bed(id) != null) return true;
        if (standing == Order.START) return false;
        if (now - standing.givenAt() < 20) return true;
        if (standing.kind() == OrderKind.REGROUP) {
            var leader = player(c.getOwnerUUID());
            return leader != null && c.distanceToSqr(leader) > LEASH_REGROUP * LEASH_REGROUP;
        }
        return standing.kind() == OrderKind.MOVE_TO && standing.target() != null
                && post(c, standing).now().distanceToSqr(c.position()) > LEASH_HOLD * LEASH_HOLD;
    }

    @Nullable CompanionEntity guardOf(UUID member) { return workGuards.get(member); }

    private void plan(long now) {
        heldNow.clear();
        kitsFor.clear();
        staunches.clear();
        fightsFor.clear();
        List<CompanionEntity> able = new ArrayList<>();
        for (CompanionEntity c : members) {
            if (Duty.free(c)) able.add(c);
            else if (c.lyingAwake()) bedDone(c);
        }
        List<Spec> specs = new ArrayList<>();
        Map<UUID, List<CompanionEntity>> byLeader = new LinkedHashMap<>();
        for (CompanionEntity c : able) byLeader.computeIfAbsent(c.getOwnerUUID(), id -> new ArrayList<>()).add(c);
        Map<UUID, Halt> halts = new HashMap<>();
        for (Map.Entry<UUID, List<CompanionEntity>> e : byLeader.entrySet()) {
            ServerPlayer p = player(e.getKey());
            if (p == null) continue;
            Leader l = leader(p, now);
            Orders orders = Squads.orders(p);
            // Ordered to lie down in a bed: that alone, until she lies there.
            List<CompanionEntity> his = new ArrayList<>();
            for (CompanionEntity c : e.getValue()) {
                Order bed = orders.bed(c.getUUID());
                if (bed == null || !bed(specs, c, bed, orders, now)) his.add(c);
            }
            Map<Order, List<CompanionEntity>> groups = new LinkedHashMap<>();
            for (CompanionEntity c : his) groups.computeIfAbsent(orders.standing(c.getUUID()), o -> new ArrayList<>()).add(c);
            if (board.anyKnown() || l.aiming || now - board.hitAt < FIGHT_OVER || now - l.firedAt < FIGHT_OVER)
                orders.downtime().cancel(null);
            Halt halt = Halt.of(l.still(now), board.anyKnown());
            halts.put(p.getUUID(), halt);
            for (Map.Entry<Order, List<CompanionEntity>> g : groups.entrySet()) standing(specs, p, l, g.getKey(), g.getValue(), halt, now);
            // A supply trip is temporary. Fighting and casualty jobs retain priority.
            for (CompanionEntity c : his) {
                Job collect = orders.supplies().job(p, c, now, board.anyKnown());
                if (collect != null) specs.add(new Spec(collect, candidate -> candidate == c ? ORDERED + 3 : Assign.CANNOT, false, null));
            }
            // Ordered to help someone up: one goes, one covers. One held is brought round with a kit instead.
            Map<Order, List<CompanionEntity>> helps = new LinkedHashMap<>();
            for (CompanionEntity c : his) {
                Order help = orders.help(c.getUUID());
                if (help != null && help.target() != null && help.target().entity() != null) helps.computeIfAbsent(help, o -> new ArrayList<>()).add(c);
            }
            for (Map.Entry<Order, List<CompanionEntity>> h : helps.entrySet()) {
                Entity who = level.getEntity(h.getKey().target().entity());
                if (who instanceof LivingEntity down && down(down) && !carried(down)) help(specs, able, down, h.getValue(), ORDERED * 9, true);
                else if (who instanceof LivingEntity held && rescuable(held)) rescue(specs, held, h.getValue(), ORDERED * 9);
            }
        }
        // Ways in no longer ordered are over.
        breaches.values().removeIf(b -> b.seen != now);
        words.removeIf(o -> now - o.givenAt() > 200);
        // The players' flashbangs once gone off (else they pile up between ways in).
        playerFlashes.removeIf(f -> f.isRemoved());
        // Those of the squad down or hurt: one job for each, and one to cover it (玩家倒地最优先); those held, after them.
        keepCare(able, now);
        casualties(specs, able, now);
        // Each her own worn armour, at a quiet moment (修护甲): after every casualty, before her place.
        mends(specs, able);
        // Guns jammed (卡壳): in a fight one of the squad covers each whose gun is; out of her fight she clears hers where she stands.
        jams(specs, able);
        // After a fight, each tops off her gun where she stands, once, in her turn (打完补弹).
        reloads(specs, able, now);
        holds.keySet().retainAll(heldNow);
        // Those not able to take a job (down, in a bed, carried) have none: none left over for when they are up again.
        assigned.keySet().removeIf(id -> able.stream().noneMatch(c -> c.getUUID().equals(id)));
        if (able.isEmpty()) return;

        double[][] score = new double[able.size()][specs.size()];
        int[] kept = new int[able.size()];
        for (int m = 0; m < able.size(); m++) {
            CompanionEntity c = able.get(m);
            Assignment a = assigned.get(c.getUUID());
            boolean redirected = playerRedirected(c, now);
            kept[m] = -1;
            for (int j = 0; j < specs.size(); j++) {
                Spec s = specs.get(j);
                String way = c.getUUID() + "|" + s.job().key();
                // A place about him that she could not get to while he stood is hers to go after as soon as he moves on.
                if (s.job().kind() == Job.Kind.FORMATION && !s.job().halt().halted()) unreachable.remove(way);
                Long until = unreachable.get(way);
                score[m][j] = until != null && until > now ? Assign.CANNOT : s.score().applyAsDouble(c);
                if (redirected && !s.must() && (caring(s.job()) || s.job().kind() == Job.Kind.COVER
                        || s.job().kind() == Job.Kind.REPAIR || s.job().kind() == Job.Kind.RELOAD))
                    score[m][j] = Assign.CANNOT;
                if (a != null && a.job.key().equals(s.job().key())) {
                    kept[m] = j;
                    if (caring(s.job()) && continuingCare.get(s.job().about()) == c) score[m][j] += Casualties.PINNED + 1;
                }
            }
        }
        int[] chosen = Assign.best(score, kept, KEEP);

        // Indoors: through doorways one at a time, along corridors by bounds (on his following companions, as of this round).
        Map<UUID, List<CompanionEntity>> following = new HashMap<>();
        for (int m = 0; m < able.size(); m++) {
            if (chosen[m] >= 0 && specs.get(chosen[m]).job().kind() == Job.Kind.FORMATION && specs.get(chosen[m]).job().halt() == Halt.MOVING) {
                following.computeIfAbsent(able.get(m).getOwnerUUID(), id -> new ArrayList<>()).add(able.get(m));
            }
        }
        indoors.round(this, following, now);

        // Compute post-directive jobs first so a deferred ally-treatment never makes the patient hold still.
        Map<UUID, Job> jobs = new HashMap<>(), before = new HashMap<>();
        ruled.clear();
        deferrable.clear();
        deferKinds.clear();
        for (int m = 0; m < able.size(); m++) {
            CompanionEntity c = able.get(m);
            Job job = chosen[m] < 0 ? Job.stay(c.position(), c.getYRot()) : laid(c, specs.get(chosen[m]), halts, now);
            jobs.put(c.getUUID(), job);
        }
        // Decide work and overwatch before the actor can defer a rescue to take its combat slot.
        for (var e : byLeader.entrySet()) {
            var p = player(e.getKey());
            if (p != null) Squads.orders(p).search().plan(p, e.getValue(), this, jobs, now);
        }
        WorkCover.assign(this, able, jobs, workGuards, now);
        for (CompanionEntity c : able) {
            Job job = jobs.get(c.getUUID());
            ruled.put(c.getUUID(), job);
            DeferKind dk = deferKind(c, job);
            Job instead = dk != null ? fightingJob(c, specs) : null;
            if (instead != null) {
                deferrable.put(c.getUUID(), instead);
                deferKinds.put(c.getUUID(), dk);
            }
            TacticalDirective directive = TacticalDirective.active(c, now);
            if (directive != null) job = directed(c, job, directive);
            // There is no formation to fit to the blocks below the boat.
            if (c.aboard() != null && (job.kind() == Job.Kind.FORMATION || job.kind() == Job.Kind.HOLD || job.kind() == Job.Kind.COVER || job.kind() == Job.Kind.FIGHT)) {
                Place post = job.kind() == Job.Kind.HOLD || job.kind() == Job.Kind.FIGHT ? post(c) : null;
                Vec3 at = post != null && post.on() == c.aboard() ? post.now() : c.position();
                job = job.at(at, job.yaw(), job.halt());
            } else if (job.kind() == Job.Kind.FORMATION) job = indoors.adjust(this, c, job, following.getOrDefault(c.getOwnerUUID(), List.of()), now);
            jobs.put(c.getUUID(), job);
        }

        // One treated by another holds still for it once the other is near (she may fire from there all the same).
        Map<UUID, CompanionEntity> treatedBy = new HashMap<>();
        for (CompanionEntity c : able) {
            Job j = jobs.get(c.getUUID());
            if (j != null && j.kind() == Job.Kind.TREAT && j.about() != null && !j.about().equals(c.getUUID())) {
                treatedBy.put(j.about(), c);
            }
        }
        stills.keySet().retainAll(treatedBy.keySet());

        // Who takes up a new job a moment later: an order just heard, or getting up as her player moves on.
        List<CompanionEntity> delayed = new ArrayList<>();
        for (int m = 0; m < able.size(); m++) {
            CompanionEntity c = able.get(m);
            Job job = jobs.get(c.getUUID());
            CompanionEntity by = treatedBy.get(c.getUUID());
            if (by != null && by.distanceTo(c) <= STILL_NEAR) {
                job = still(c);
                jobs.put(c.getUUID(), job);
            }
            Assignment a = assigned.get(c.getUUID());
            if (a != null) before.put(c.getUUID(), a.now(now));
            Order standing = player(c.getOwnerUUID()) == null ? null : Squads.orders(c.getOwnerUUID()).standing(c.getUUID());
            Order help = player(c.getOwnerUUID()) == null ? null : Squads.orders(c.getOwnerUUID()).help(c.getUUID());
            boolean heard = a != null && (standing != null && !standing.equals(lastStanding.get(c.getUUID())) || help != null && !help.equals(lastHelp.get(c.getUUID()))
                    || job.kind() == Job.Kind.RESUPPLY && !job.key().equals(lastTrip.get(c.getUUID())));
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
                // Seeing to a casualty she leaves at once: another may be at it already.
                if (a.before != null && (caring(a.before) || a.before.kind() == Job.Kind.SEARCH) && !a.before.key().equals(job.key())) a.before = null;
                a.job = job;
            }
            if (standing != null) lastStanding.put(c.getUUID(), standing);
            if (help != null) lastHelp.put(c.getUUID(), help);
            else lastHelp.remove(c.getUUID());
            if (job.kind() == Job.Kind.RESUPPLY) lastTrip.put(c.getUUID(), job.key());
            lastHalt.put(c.getUUID(), job.kind() == Job.Kind.FORMATION ? job.halt() : Halt.MOVING);
            // Her watch is the way she watched before she saw to anyone: hers to hand over as she treats herself.
            if (!caring(job)) board.watched.put(c.getUUID(), job.yaw());
        }
        stagger(delayed, now);
        rescueSmoke(able, jobs);
        halts(able, halts, now);
        answer(able, specs, chosen, now);
        casualtyLines(able, jobs, before, now);
        applying.entrySet().removeIf(e -> {
            Assignment a = assigned.get(e.getValue());
            Job j = a == null ? null : a.now(now);
            return j == null || j.kind() != Job.Kind.TREAT || !e.getKey().equals(j.about());
        });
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

    /**
     * {@code her}, ordered to lie down in a bed ({@link OrderKind#LIE_DOWN}): a job of hers alone, weighing more than any
     * other, to go there; her body lies her down in it once there, and the order is done. The bed gone, the order is over;
     * somebody else lying in it, she says so and it is over. Whether she has the job.
     */
    private boolean bed(List<Spec> specs, CompanionEntity her, Order order, Orders orders, long now) {
        BlockPos at = order.target() == null ? null : order.target().block();
        Beds.Bed bed = at == null ? null : Beds.at(level, at);
        if (bed == null || bed.taken()) {
            orders.bedDone(her.getUUID());
            if (bed != null) lines.add(new Scheduled(her, Lines.BED_TAKEN, Map.of(), now + her.persona().reactionTicks(her.getRandom())));
            return false;
        }
        Job job = new Job(Job.Kind.BED, "bed|" + her.getUUID() + "|" + order.givenAt(), her.getOwnerUUID(), Vec3.atBottomCenterOf(bed.head()),
                bed.toHead().toYRot(), null, null, false, Halt.MOVING, true);
        specs.add(new Spec(job, c -> c == her ? BED_WEIGHT : Assign.CANNOT, true, null));
        return true;
    }

    /** {@code c} lies awake in the bed she was sent to: the order is done (her body says so as she lies down; this, whatever laid her there). */
    private void bedDone(CompanionEntity c) {
        ServerPlayer p = player(c.getOwnerUUID());
        Order order = p == null ? null : Squads.orders(p).bed(c.getUUID());
        CompanionEntity.InBed in = c.bed();
        Beds.Bed bed = order == null || order.target() == null || order.target().block() == null ? null : Beds.at(level, order.target().block());
        if (bed != null && in != null && bed.head().equals(in.head())) Squads.orders(p).bedDone(c.getUUID());
    }

    /** Follow a departing owner on foot when all contacts are stale and the group is no longer exchanging fire.
     * Keep the blackboard: any new contact resumes combat, and even stale threats still rule out teleportation. */
    private boolean leavingContact(ServerPlayer owner, Leader leader, Order order, List<CompanionEntity> group, long now) {
        if (order.kind() != OrderKind.FOLLOW && order.kind() != OrderKind.REGROUP) return false;
        if (!leader.onTheMove() || leader.paceNow() < .18 || now - leader.firedAt < 40
                || now - board.hitAt < 40 || now - board.threwAt < 40) return false;
        for (var known : board.threats.values()) {
            Vec3 away = owner.position().subtract(known.at()).multiply(1, 0, 1);
            if (now - known.seen() < 40 || away.lengthSqr() < 16 * 16 || away.dot(leader.going()) <= 0) return false;
        }
        for (CompanionEntity c : group) {
            // Going now would cut her reload short, and she would go with an empty gun. (Whose turn is next begins as it ends.)
            if (c.body().fight().sinceShot(now) < 40 || c.body().fight().pinned() || board.reloading(c.getUUID(), now)
                    || Squads.orders(owner).focus(c.getUUID()) != null) return false;
        }
        return true;
    }

    /** A point he named is shared. Told to stay, each keeps her own place. */
    private Place post(CompanionEntity her, Order order) {
        UUID who = order.target() == null || order.to() != null ? her.getUUID() : her.getOwnerUUID();
        String key = who + "|" + order.givenAt();
        heldNow.add(key);
        return holds.computeIfAbsent(key, k -> order.target() == null ? Place.on(Decks.under(her), her.position()) : Place.of(level, order.target().pos()));
    }

    public @Nullable Place post(CompanionEntity her) {
        Order order = Squads.orders(her.getOwnerUUID()).standing(her.getUUID());
        return order.kind() == OrderKind.HOLD || order.kind() == OrderKind.MOVE_TO ? post(her, order) : null;
    }

    /** The jobs of a group of one player's companions under one standing order. */
    private void standing(List<Spec> specs, ServerPlayer p, Leader l, Order order, List<CompanionEntity> group, Halt halt, long now) {
        UUID pid = p.getUUID();
        Given at = given.getOrDefault(pid, new Given(p.position(), p.getYRot()));
        if (board.anyKnown() && !leavingContact(p, l, order, group, now)) {
            switch (order.kind()) {
                case FOLLOW, REGROUP, HOLD, MOVE_TO -> {
                    fight(specs, p, order, group, at);
                    return;
                }
                case RETREAT -> {
                    if (bound(specs, p, order, group, at, now)) return;
                }
                default -> {}
            }
        }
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
                        Vec3 spot = post(her, order).now();
                        Job job = new Job(Job.Kind.HOLD, "hold|" + her.getUUID() + "|" + order.givenAt(), pid, spot, ways.get(i), null, null, false, Halt.MOVING, false);
                        specs.add(new Spec(job, c -> c == her ? ORDERED + 1 : Assign.CANNOT, false, null));
                    }
                } else {
                    Vec3 centre = post(group.getFirst(), order).now();
                    ring(specs, pid, "hold|" + pid + "|" + order.givenAt(), centre, facing(at.at(), t.pos(), at.yaw()), group, Job.Kind.HOLD, true);
                }
            }
            case RETREAT -> {
                Vec3 to = order.target() != null ? order.target().pos() : p.position().add(Formation.travel(at.yaw()).scale(-16));
                Vec3 enemies = board.enemies();
                float back = enemies != null ? yawOf(to, enemies) : yawOf(to, at.at());
                ring(specs, pid, "retreat|" + pid + "|" + order.givenAt(), to, back, group, Job.Kind.RETREAT, true);
            }
            case STACK, OPEN_GO, FLASH_GO, CHARGE_GO, WALL_CHARGE -> Breaches.plan(this, specs, p, order, group, now);
            case HOLD_DOOR -> door(specs, p, order, group);
            default -> {}
        }
    }

    /**
     * In a fight (an enemy known), each of a group under one order takes a position of her own within her leash: of her
     * player as they follow (16 blocks, a marksman 24; regrouping, 6), of the point held (8). Each faces whom the brain has
     * her fire at, or the enemy.
     */
    private void fight(List<Spec> specs, ServerPlayer p, Order order, List<CompanionEntity> group, Given at) {
        UUID pid = p.getUUID();
        Vec3 enemies = board.enemies();
        for (CompanionEntity her : group) {
            Vec3 centre;
            double leash;
            switch (order.kind()) {
                case REGROUP -> {
                    centre = p.position();
                    leash = LEASH_REGROUP;
                }
                case HOLD, MOVE_TO -> {
                    centre = post(her, order).now();
                    leash = LEASH_HOLD;
                }
                default -> {
                    centre = p.position();
                    leash = marksman(her) ? LEASH_MARKSMAN : LEASH;
                }
            }
            UUID target = board.targets.get(her.getUUID());
            Blackboard.Known k = target == null ? null : board.known(target);
            float yaw = k != null ? yawOf(her.position(), k.at()) : enemies != null ? yawOf(her.position(), enemies) : at.yaw();
            Job job = new Job(Job.Kind.FIGHT, "fight|" + her.getUUID() + "|" + order.givenAt(), pid, centre, yaw, target, null, false, Halt.MOVING, false, leash);
            specs.add(new Spec(job, c -> c == her ? ORDERED + 1 : Assign.CANNOT, false, null));
            fightsFor.add(her.getUUID());
        }
    }

    /** Whether {@code her} is a marksman, by what she is good at or by her weapon: she may take a position further off. */
    static boolean marksman(CompanionEntity her) {
        return her.persona().specialty() == Specialty.MARKSMAN || her.weapon() == WeaponClass.MARKSMAN;
    }

    /**
     * A retreat under fire, by bounds ({@link Bounding}): those moving this bound go back to cover about their spots, the
     * others keep the enemy down from where they are; when the movers are there (or it took too long) the halves swap.
     * When the last bound has brought them to the point, false: they hold it as any retreat does. Smoke, if one of them
     * carries it, goes down between them and the enemy as it begins.
     */
    private boolean bound(List<Spec> specs, ServerPlayer p, Order order, List<CompanionEntity> group, Given at, long now) {
        UUID pid = p.getUUID();
        Vec3 to = order.target() != null ? order.target().pos() : at.at().add(Formation.travel(at.yaw()).scale(-16));
        Vec3 enemies = board.enemies();
        Bound b = bounds.get(pid);
        if (b == null || b.givenAt != order.givenAt()) {
            List<Bounding.Member> ms = new ArrayList<>();
            for (CompanionEntity c : group) ms.add(new Bounding.Member(c.getUUID(), c.weapon(), c.persona().specialty()));
            List<List<UUID>> split = Bounding.split(ms);
            b = new Bound(order.givenAt(), split.get(0), split.get(1), now);
            bounds.put(pid, b);
            if (enemies != null) {
                Vec3 middle = Vec3.ZERO;
                for (CompanionEntity c : group) middle = middle.add(c.position());
                middle = middle.scale(1.0 / group.size());
                Vec3 toward = new Vec3(enemies.x - middle.x, 0, enemies.z - middle.z);
                double d = toward.length();
                Vec3 between = d < 1e-6 ? middle : middle.add(toward.scale(Math.min(6, d / 2) / d));
                for (CompanionEntity c : group) {
                    if (dev.apoc.companion.body.Throws.carries(c, dev.apoc.companion.body.Throws.Kind.SMOKE)) {
                        smokes.put(c.getUUID(), between);
                        break;
                    }
                }
            }
        }
        if (b.done) return false;
        // Back at the point, all of them (but one dragging someone): it is over, they hold it.
        boolean home = b.phase > 0;
        for (CompanionEntity c : group) if (Duty.canAct(c) && !dragging(c) && Math.hypot(c.getX() - to.x, c.getZ() - to.z) > Bounding.THERE) home = false;
        if (home) {
            b.done = true;
            return false;
        }
        List<UUID> moving = b.moving();
        if (b.spots.isEmpty()) place(b, group, to);
        boolean arrived = true;
        for (UUID id : moving) {
            CompanionEntity c = member(id);
            Vec3 spot = b.spots.get(id);
            if (c != null && Duty.canAct(c) && !dragging(c) && spot != null && Math.hypot(c.getX() - spot.x, c.getZ() - spot.z) > Bounding.THERE) arrived = false;
        }
        if (moving.isEmpty() ? now - b.phaseAt >= Bounding.ALONE_COVER : arrived || now - b.phaseAt >= Bounding.LONGEST) {
            b.phase++;
            b.phaseAt = now;
            place(b, group, to);
            moving = b.moving();
        }
        for (CompanionEntity her : group) {
            Vec3 spot = b.spots.get(her.getUUID());
            UUID target = board.targets.get(her.getUUID());
            boolean moves = moving.contains(her.getUUID()) && spot != null;
            Vec3 anchor = moves ? spot : b.holds.computeIfAbsent(her.getUUID(), id -> her.position());
            float yaw = enemies != null ? yawOf(anchor, enemies) : yawOf(to, at.at());
            Job job = new Job(Job.Kind.BOUND, "bound|" + her.getUUID() + "|" + order.givenAt() + "|" + (moves ? "move" + b.phase : "cover" + b.phase), pid, anchor, yaw, target,
                    null, false, Halt.MOVING, moves, moves ? 3 : 2.5);
            specs.add(new Spec(job, c -> c == her ? ORDERED + 1 : Assign.CANNOT, false, null));
            fightsFor.add(her.getUUID());
        }
        return true;
    }

    /** Where those moving in this bound of {@code b} go: a step back from where they all are, toward {@code to}; the rest hold where they are. */
    private void place(Bound b, List<CompanionEntity> group, Vec3 to) {
        b.spots.clear();
        b.holds.clear();
        List<UUID> moving = b.moving();
        Vec3 from = Vec3.ZERO;
        int n = 0;
        for (CompanionEntity c : group) {
            from = from.add(c.position());
            n++;
        }
        if (n == 0) return;
        from = from.scale(1.0 / n);
        List<Vec3> spots = Bounding.spots(from, to, moving.size());
        for (int i = 0; i < moving.size(); i++) b.spots.put(moving.get(i), spots.get(i));
        for (CompanionEntity c : group) if (!b.spots.containsKey(c.getUUID())) b.holds.put(c.getUUID(), c.position());
    }

    /** Whether {@code c} is dragging someone back, as of the last round. */
    private boolean dragging(CompanionEntity c) {
        Assignment a = assigned.get(c.getUUID());
        return a != null && a.job.kind() == Job.Kind.DRAG;
    }

    private @Nullable CompanionEntity member(UUID id) {
        for (CompanionEntity c : members) if (c.getUUID().equals(id)) return c;
        return null;
    }

    /** Whether {@code pid}'s retreat is going by bounds now (a fight on, not yet back at the point). */
    private boolean bounding() {
        for (Bound b : bounds.values()) if (!b.done) return true;
        return false;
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
     * The places to hold a door from, on the side the player aimed from: off its line on either side, 4 blocks out and then
     * 6, facing it. (A stack on a door is a way in: {@link Breaches}.)
     */
    private void door(List<Spec> specs, ServerPlayer p, Order order, List<CompanionEntity> group) {
        Target t = order.target();
        if (t == null || t.block() == null) return;
        BlockPos door = t.block();
        Direction out = t.face() != null && t.face().getAxis().isHorizontal() ? t.face() : Direction.getNearest(p.getX() - door.getX() - 0.5, 0, p.getZ() - door.getZ() - 0.5);
        if (!out.getAxis().isHorizontal()) out = Direction.NORTH;
        Direction along = out.getClockWise();
        Vec3 middle = Vec3.atBottomCenterOf(door);
        int n = Math.max(group.size(), 2);
        for (int i = 0; i < n; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            BlockPos cell = door.relative(out, 4 + 2 * (i / 2)).relative(along, side * (3 + i / 2));
            Vec3 spot = Vec3.atBottomCenterOf(cell);
            float yaw = yawOf(spot, middle);
            Job job = new Job(Job.Kind.DOOR, "door|" + door.asLong() + "|" + i, p.getUUID(), spot, yaw, null, null, false, Halt.MOVING, true);
            specs.add(new Spec(job, c -> group.contains(c) ? ORDERED + 1 - 0.02 * c.position().distanceTo(spot) : Assign.CANNOT, true, null));
        }
    }

    // --- casualties (design doc: companions, squad AI, 实际做法：救治)

    /**
     * One down or out cold: she cannot see to herself (apoc-medical's down, or out cold). Not one held (lib 1.27.0
     * {@code MedicalApi#isHeld}: a companion waiting to be rescued, 待救): getting up does nothing for her, only a surgery kit
     * or bed does, so no one is sent to help her up; one with a kit is sent to bring her round ({@link #rescuable}).
     */
    public static boolean down(LivingEntity e) {
        MedicalApi medical = MedicalApi.get();
        return (medical.isDowned(e) || medical.isOut(e)) && !medical.isHeld(e);
    }

    /**
     * One held (lib 1.27.0 {@code MedicalApi#isHeld}: a companion waiting to be rescued, 待救) whom a surgery kit could bring
     * round: alive, and not in the ark's infirmary waiting for her revival fee (no kit brings her round there). Only once
     * she lies on a surgery bed ({@link #onBed}; lib 1.31.0) does a kit do it.
     */
    public static boolean rescuable(LivingEntity e) {
        if (!e.isAlive() || e.isRemoved() || !MedicalApi.get().isHeld(e)) return false;
        MinecraftServer server = e.getServer();
        return server == null || Hires.of(server).plight(e.getUUID()) != Plight.INFIRMARY;
    }

    /** Whether one held lies on a surgery bed (lib 1.31.0 {@code MedicalApi#onSurgeryBed}): only there does a kit bring her round. */
    public static boolean onBed(LivingEntity e) {
        return MedicalApi.get().onSurgeryBed(e);
    }

    /** Whether {@code e} is carried on someone's shoulder (riding a player): seen to once put down, not on him. */
    static boolean carried(LivingEntity e) {
        return e.getVehicle() instanceof Player;
    }

    /**
     * The squad's casualties, each one job and never two, and one to cover it ({@link Casualties} weighs them):
     * <ul>
     *   <li>One down or out cold (a player first, then a companion) is helped up: in a retreat under fire, dragged back to
     *   the point first; in sight of enemies who shoot (her player's rule free fire or on his lead), dragged to the nearest
     *   cover first, unless one of them carries smoke (it goes down between her and them) or there is none near. Still
     *   bleeding, one who carries what stops it stops it first ({@link #help}).</li>
     *   <li>One on their feet who has something to treat ({@link #treat}): herself, or another; none while an enemy known
     *   sees them (she gets into cover first).</li>
     *   <li>Holding fire, no one goes to one whom a known enemy sees (save on her player's order).</li>
     *   <li>One held (待救), after all of them and only under free fire ({@link #heldRescue}): brought round with a surgery
     *   kit at a quiet moment.</li>
     * </ul>
     */
    private void casualties(List<Spec> specs, List<CompanionEntity> able, long now) {
        kits.clear();
        pinnedNow.clear();
        for (CompanionEntity c : able) {
            if (c.awareness().suppression() >= dev.apoc.companion.body.Fight.PINNED || FireControl.pointBlank(c, this, now) != null) pinnedNow.add(c.getUUID());
        }
        List<LivingEntity> down = new ArrayList<>();
        for (ServerPlayer p : players) if (down(p)) down.add(p);
        for (CompanionEntity c : members) if (down(c)) down.add(c);
        wentDown(down);
        // One carried on a shoulder is seen to once put down.
        down.removeIf(SquadBrain::carried);
        // In a retreat under fire, one of them drags them back instead (helping them up comes once they are back).
        Vec3 back = bounding() ? retreatPoint() : null;
        for (LivingEntity d : down) if (back != null) drags.putIfAbsent(d.getUUID(), back);
        // Dragged until they are back at the point (or up again).
        drags.entrySet().removeIf(e -> down.stream().noneMatch(d -> d.getUUID().equals(e.getKey()))
                || down.stream().anyMatch(d -> d.getUUID().equals(e.getKey()) && Math.hypot(d.getX() - e.getValue().x, d.getZ() - e.getValue().z) <= Bounding.THERE - 1));
        hauls.keySet().removeIf(id -> down.stream().noneMatch(d -> d.getUUID().equals(id)));
        hauled.removeIf(id -> down.stream().noneMatch(d -> d.getUUID().equals(id)));
        List<Blackboard.Known> known = board.known();
        for (LivingEntity d : down) {
            // Her player sent them to her: that is the one job for her (see plan).
            if (seenTo(specs, d)) continue;
            double weight = Casualties.weight(d instanceof Player, true, 0);
            Vec3 to = drags.get(d.getUUID());
            if (to != null) {
                drag(specs, d, to, weight, Bounding.THERE, true);
                continue;
            }
            Vec3 haul = continuingCare.containsKey(d.getUUID()) ? null : haul(d, able, known, now);
            if (haul != null) {
                drag(specs, d, haul, weight, 1, false);
                Vec3 enemies = board.enemies();
                float out = enemies != null ? yawOf(d.position(), enemies) : d.getYRot();
                cover(specs, d, weight, null, d.position().add(Formation.travel(out).scale(2.5)), out, false);
                continue;
            }
            help(specs, able, d, null, weight, false);
        }
        for (ServerPlayer p : players) if (!down(p) && !dev.apoc.companion.story.HandsOff.on(p)) treat(specs, p, able, known);
        for (CompanionEntity c : able) treat(specs, c, able, known);
        // One lying in a bed awake is seen to there by another (on a surgery bed, a kit brings back a part at zero).
        for (CompanionEntity c : members) if (c.lyingAwake()) treat(specs, c, able, known);
        for (CompanionEntity h : held) heldRescue(specs, h, known);
    }

    /** Whether one of {@code specs} already sees to {@code down}: helping them up, or stopping their bleeding first. */
    private static boolean seenTo(List<Spec> specs, LivingEntity down) {
        return specs.stream().anyMatch(s -> (s.job().kind() == Job.Kind.HELP_UP || s.job().kind() == Job.Kind.TREAT) && down.getUUID().equals(s.job().about()));
    }

    /**
     * Someone down: one to help them up (a medic first, then the nearest), and, with another to spare, one to cover her.
     * Still bleeding, and one of those who could go carries what stops it (apoc-medical's word, lib 1.38.0
     * {@code MedicalApi#stopsBleeding}), that one stops it first (the lead, 2026-12-19: got up bleeding, one bleeds out in
     * moments): a treatment, by the same weights; once it has stopped, the next round has her helped up.
     */
    private void help(List<Spec> specs, List<CompanionEntity> able, LivingEntity down, @Nullable List<CompanionEntity> bound, double weight, boolean ordered) {
        if (seenTo(specs, down)) return;
        Vec3 at = down.position();
        Vec3 enemies = board.enemies();
        // Holding fire, none goes to one an enemy sees: on her player's order all the same.
        boolean seen = Casualties.seen(level, at, down.getBbHeight(), board.known(), false);
        java.util.Set<CompanionEntity> staunch = new java.util.HashSet<>();
        for (CompanionEntity c : able) if (c != down && (bound == null || bound.contains(c)) && staunches(c, down)) staunch.add(c);
        Job helping = staunch.isEmpty() ? new Job(Job.Kind.HELP_UP, "help|" + down.getUUID(), null, at, 0, down.getUUID(), null, false, Halt.MOVING, true)
                : new Job(Job.Kind.TREAT, "treat|" + down.getUUID(), null, at, 0, down.getUUID(), null, false, Halt.MOVING, true);
        specs.add(new Spec(helping, c -> (bound == null || bound.contains(c)) && c != down && (ordered || !seen || !holdsFire(c))
                && (staunch.isEmpty() || staunch.contains(c))
                ? weight + Casualties.rescueFit(c.persona().specialty(), false, c.position().distanceTo(at), wounds(c, true)) - pinned(c, helping) : Assign.CANNOT, ordered, null));
        float out = enemies != null ? yawOf(at, enemies) : yawOf(players.isEmpty() ? at : players.getFirst().position(), at);
        cover(specs, down, weight, bound, at.add(Formation.travel(out).scale(2.5)), out, seen && !ordered);
    }

    /**
     * One to cover {@code who} being seen to, for half its weight: one who has something to fire with, a support or
     * machine gunner first. At {@code spot}, watching {@code yaw}. Holding fire, none where an enemy sees them ({@code seen}).
     */
    private void cover(List<Spec> specs, LivingEntity who, double weight, @Nullable List<CompanionEntity> bound, Vec3 spot, float yaw, boolean seen) {
        Job covering = new Job(Job.Kind.COVER, "cover|" + who.getUUID(), null, spot, yaw, who.getUUID(), null, false, Halt.MOVING, true);
        // Covering takes something to fire with: a gun with a round in it or among what she carries, and not jammed.
        specs.add(new Spec(covering, c -> (bound == null || bound.contains(c)) && c != who && armed(c) && !Jams.jammed(c) && (!seen || !holdsFire(c))
                ? Casualties.cover(weight) + Casualties.coverFit(c.persona().specialty() == Specialty.SUPPORT || c.weapon() == WeaponClass.MG, c.position().distanceTo(spot))
                        - pinned(c, covering) : Assign.CANNOT, false, null));
    }

    /**
     * Ordered to one held (待救): once she lies on a surgery bed (lib 1.31.0), one of {@code bound} who carries a surgery kit
     * goes and brings her round with it, whatever the rule, as an ordered help-up goes (pinned down, another goes if another
     * can; she runs there): a medic first, then the nearest. Another covers her. Not on a bed, or none of them carries a
     * kit: nobody goes (one says which as she answers the order), and the order stands.
     * No smoke is thrown for it: she is past harm.
     */
    private void rescue(List<Spec> specs, LivingEntity held, List<CompanionEntity> bound, double weight) {
        if (specs.stream().anyMatch(s -> s.job().kind() == Job.Kind.RESCUE && held.getUUID().equals(s.job().about()))) return;
        // Off a surgery bed no kit brings her round: nobody goes until she is laid on one (the order stands).
        if (!onBed(held) || bound.stream().noneMatch(c -> c != held && kitFor(c, held))) return;
        Vec3 at = held.position();
        Job rescuing = new Job(Job.Kind.RESCUE, "rescue|" + held.getUUID(), null, at, 0, held.getUUID(), null, false, Halt.MOVING, true);
        specs.add(new Spec(rescuing, c -> bound.contains(c) && c != held && kitFor(c, held)
                ? weight + Casualties.fit(medic(c), c.position().distanceTo(at), wounds(c, true)) - pinned(c, rescuing) : Assign.CANNOT, true, null));
        Vec3 enemies = board.enemies();
        float out = enemies != null ? yawOf(at, enemies) : yawOf(players.isEmpty() ? at : players.getFirst().position(), at);
        cover(specs, held, weight, bound, at.add(Formation.travel(out).scale(2.5)), out, false);
    }

    /**
     * One of the squad held (待救), on their own: only under free fire, only once she lies on a surgery bed (lib 1.31.0), and
     * at a quiet moment, since she is past harm and in no hurry. One who carries a surgery kit goes and brings her round, a
     * medic first, then the nearest; not while a known
     * enemy sees where she lies (the one kneeling at her with her); not one kept down by fire or with an enemy on her; only
     * one following her player or holding a point (not at a door, in a retreat or regrouping), and only to one within
     * {@link Casualties#HELD_NEAR} of her. It weighs less than anyone living ({@link Casualties#HELD}), so the downed and the
     * wounded come first. No smoke and no cover: no enemy sees them. Under the other rules, only on her player's order.
     */
    private void heldRescue(List<Spec> specs, CompanionEntity held, List<Blackboard.Known> known) {
        if (specs.stream().anyMatch(s -> s.job().kind() == Job.Kind.RESCUE && held.getUUID().equals(s.job().about()))) return;
        if (!rescuable(held) || !onBed(held) || Casualties.seen(level, held.position(), held.getBbHeight(), known, false)) return;
        Vec3 at = held.position();
        Job rescuing = new Job(Job.Kind.RESCUE, "rescue|" + held.getUUID(), null, at, 0, held.getUUID(), null, false, Halt.MOVING, false);
        specs.add(new Spec(rescuing, c -> c != held && rule(c) == Engagement.FREE_FIRE && free(c) && !pinnedNow.contains(c.getUUID())
                && c.position().distanceTo(at) <= Casualties.HELD_NEAR && kitFor(c, held)
                ? Casualties.HELD + Casualties.fit(medic(c), c.position().distanceTo(at), wounds(c, true)) : Assign.CANNOT, false, null));
    }

    /** Whether {@code c} carries a surgery kit that brings {@code held} round now (lib 1.29.0 {@code MedicalApi#planRescue}); once a round. */
    private boolean kitFor(CompanionEntity c, LivingEntity held) {
        return kitsFor.computeIfAbsent(c.getUUID() + "|" + held.getUUID(), k -> Carried.kitFor(c, held) != null);
    }

    /** Whether {@code c} may go off on her own: she follows her player or holds a point (not at a door, in a retreat, regrouping). */
    private boolean free(CompanionEntity c) {
        ServerPlayer owner = player(c.getOwnerUUID());
        if (owner == null) return false;
        OrderKind kind = Squads.orders(owner).standing(c.getUUID()).kind();
        return kind == OrderKind.FOLLOW || kind == OrderKind.HOLD || kind == OrderKind.MOVE_TO;
    }

    /**
     * {@code w}, on their feet, if they have something to treat that one of them carries the medicine for (apoc-medical
     * says so: lib's {@code MedicalApi#plan}): one job, treating them. She does it herself if she can, else another, a
     * medic first unless she is much further off ({@link Casualties#fit}), not one pinned down if another can. Not while an
     * enemy known sees them: she gets into cover first (her fight takes her there), and then she is seen to. In a fight,
     * another covers it: by one treating herself, watching the way she watched (her sector, handed over).
     */
    private void treat(List<Spec> specs, LivingEntity w, List<CompanionEntity> able, List<Blackboard.Known> known) {
        boolean exposed = Casualties.seen(level, w.position(), w.getBbHeight(), known, false);
        CompanionEntity current = continuingCare.get(w.getUUID());
        if (exposed && current == null) return;
        java.util.Set<CompanionEntity> can = new java.util.HashSet<>();
        for (CompanionEntity c : able) if ((!exposed || current == c) && carriesFor(c, w)) can.add(c);
        if (can.isEmpty()) return;
        double weight = Casualties.weight(w instanceof Player, false, w.getHealth() / w.getMaxHealth());
        float sector = w instanceof CompanionEntity ? board.watched.getOrDefault(w.getUUID(), w.getYRot()) : w.getYHeadRot();
        Vec3 at = w.position();
        Job treating = new Job(Job.Kind.TREAT, "treat|" + w.getUUID(), null, at, sector, w.getUUID(), null, false, Halt.MOVING, true);
        specs.add(new Spec(treating, c -> !can.contains(c) ? Assign.CANNOT : c == w ? weight + Casualties.SELF
                : weight + Casualties.fit(medic(c), c.position().distanceTo(at), wounds(c, true)) - pinned(c, treating), false, null));
        if (!board.anyKnown()) return;
        Vec3 enemies = board.enemies();
        cover(specs, w, weight, null, at, w instanceof CompanionEntity || enemies == null ? sector : yawOf(at, enemies), false);
    }

    /**
     * Each with a low piece of armour and something to mend it with ({@link ArmourRepair#next}) mends it where she is (design
     * doc: companions, squad AI, 修护甲), at a quiet moment: no enemy known to the squad (so none sees her), not kept down,
     * following her player or holding a point (not at a door, at a way in, in a retreat or regrouping); never in a bed or
     * carried (laid up, she is none of {@code able}), and a bed she is sent to weighs more. Hers alone, weighing less than
     * any casualty or its cover and more than her place ({@link ArmourRepair#WEIGHT}).
     */
    private void mends(List<Spec> specs, List<CompanionEntity> able) {
        if (fighting()) return;
        for (CompanionEntity c : able) {
            if (!free(c) || pinnedNow.contains(c.getUUID()) || ArmourRepair.next(c) == null) continue;
            Job mending = new Job(Job.Kind.REPAIR, "repair|" + c.getUUID(), c.getOwnerUUID(), c.position(), board.watched.getOrDefault(c.getUUID(), c.getYRot()),
                    c.getUUID(), null, false, Halt.MOVING, false);
            specs.add(new Spec(mending, o -> o == c ? ArmourRepair.WEIGHT : Assign.CANNOT, false, null));
        }
    }

    /**
     * Guns jammed (design doc: companions, squad AI, 卡壳; the lead, 2026-12-19; lib 1.35.0 {@code GunWear#jammed}):
     * <ul>
     *   <li>One of {@code able} whose gun is jammed and who has no fight of her own this round (out of a fight; or in one at
     *   a door, at a way in) clears it where she stands: a job of hers alone ({@link Jams#CLEAR}), more than her place, a
     *   point, a door or mending her armour, less than any casualty. One at a fight of her own clears it in cover there
     *   ({@code body.Fight}).</li>
     *   <li>In a fight, one of the squad covers each whose gun is jammed while it is: a companion clearing hers, or a squad
     *   player (his is his to clear), unless a casualty's cover is on them already. Beside them, watching toward the enemy;
     *   one who has something to fire with (and not jammed herself), a support or machine gunner first, the nearer first,
     *   one kept down only if no other can ({@link Jams#COVER}: more than a place in a fight, less than any casualty's
     *   cover). The one who takes it up says she has them ({@link Lines#COVERING}).</li>
     * </ul>
     */
    private void jams(List<Spec> specs, List<CompanionEntity> able) {
        for (CompanionEntity c : able) {
            if (fightsFor.contains(c.getUUID()) || c.firearm() == null || !Jams.jammed(c)) continue;
            Job clearing = new Job(Job.Kind.CLEAR, "clear|" + c.getUUID(), c.getOwnerUUID(), c.position(), board.watched.getOrDefault(c.getUUID(), c.getYRot()),
                    c.getUUID(), null, false, Halt.MOVING, false);
            specs.add(new Spec(clearing, o -> o == c ? Jams.CLEAR : Assign.CANNOT, false, null));
        }
        if (!fighting()) return;
        List<LivingEntity> jammed = new ArrayList<>();
        for (CompanionEntity c : able) if (c.firearm() != null && Jams.jammed(c)) jammed.add(c);
        for (ServerPlayer p : players) if (!down(p) && Jams.jammed(p)) jammed.add(p);
        Vec3 enemies = board.enemies();
        for (LivingEntity w : jammed) {
            if (specs.stream().anyMatch(s -> s.job().kind() == Job.Kind.COVER && w.getUUID().equals(s.job().about()))) continue;
            Vec3 at = w.position();
            float yaw = enemies != null ? yawOf(at, enemies) : w instanceof CompanionEntity ? board.watched.getOrDefault(w.getUUID(), w.getYRot()) : w.getYHeadRot();
            Job covering = new Job(Job.Kind.COVER, "cover|jam|" + w.getUUID(), null, at, yaw, w.getUUID(), null, false, Halt.MOVING, true);
            specs.add(new Spec(covering, c -> c != w && armed(c) && !Jams.jammed(c)
                    ? Jams.COVER + Casualties.coverFit(c.persona().specialty() == Specialty.SUPPORT || c.weapon() == WeaponClass.MG, c.position().distanceTo(at))
                            - pinned(c, covering) : Assign.CANNOT, false, null));
        }
    }

    /**
     * After a fight (design doc: companions, squad AI, 打完补弹; {@link TopOff}): one of {@code able} whose turn has come
     * ({@link #topOff}) and whose gun still wants it tops it off where she stands, a job of hers alone ({@link TopOff#WEIGHT}),
     * following her player or holding a point. An enemy known, none do: what is left of it is off.
     */
    private void reloads(List<Spec> specs, List<CompanionEntity> able, long now) {
        if (fighting()) {
            topOff.clear();
            return;
        }
        topOff.keySet().removeIf(id -> members.stream().noneMatch(c -> c.getUUID().equals(id)));
        for (CompanionEntity c : able) {
            Long at = topOff.get(c.getUUID());
            if (at == null || now < at || !free(c)) continue;
            if (!TopOff.needs(c)) {
                topOff.remove(c.getUUID());
                continue;
            }
            Job topping = new Job(Job.Kind.RELOAD, "reload|" + c.getUUID(), c.getOwnerUUID(), c.position(), board.watched.getOrDefault(c.getUUID(), c.getYRot()),
                    c.getUUID(), null, false, Halt.MOVING, false);
            specs.add(new Spec(topping, o -> o == c ? TopOff.WEIGHT : Assign.CANNOT, false, null));
        }
    }

    /** Whether {@code c} carries something that stops the bleeding of {@code down} now (lib 1.38.0); worked out once a round. */
    private boolean staunches(CompanionEntity c, LivingEntity down) {
        return staunches.computeIfAbsent(c.getUUID() + "|" + down.getUUID(), k -> {
            net.neoforged.neoforge.items.IItemHandler carried = dev.apoc.companion.Carried.of(c);
            for (int i = 0; i < carried.getSlots(); i++) {
                net.minecraft.world.item.ItemStack s = carried.getStackInSlot(i);
                if (!s.isEmpty() && MedicalApi.get().plan(c, down, s) != null && MedicalApi.get().stopsBleeding(c, down, s)) return true;
            }
            return false;
        });
    }

    /** Whether {@code c} carries something that treats {@code w} now (herself, perhaps); worked out once a round. */
    private boolean carriesFor(CompanionEntity c, LivingEntity w) {
        return kits.computeIfAbsent(c.getUUID() + "|" + w.getUUID(), k -> {
            net.neoforged.neoforge.items.IItemHandler carried = dev.apoc.companion.Carried.of(c);
            for (int i = 0; i < carried.getSlots(); i++) {
                net.minecraft.world.item.ItemStack s = carried.getStackInSlot(i);
                if (!s.isEmpty() && MedicalApi.get().plan(c, w, s) != null) return true;
            }
            return false;
        });
    }

    /**
     * Where {@code d}, down, is dragged first: out of the sight of the enemies known who shoot, to the nearest cover
     * ({@link Casualties#coverNear}), when they see her there and her player's rule lets them fire (free fire, or on his
     * lead). Not when one of them carries smoke and may throw it (it goes down between her and them instead), nor once
     * smoke was thrown for her, nor with no cover near or no one able to get there; not again once she was brought there.
     * Null for none: she is helped up where she is.
     */
    private @Nullable Vec3 haul(LivingEntity d, List<CompanionEntity> able, List<Blackboard.Known> known, long now) {
        UUID id = d.getUUID();
        if (rule(d).quiet() || smokedFor.contains(id) || hauled.contains(id) || !Casualties.seen(level, d.position(), d.getBbHeight(), known, true)) {
            hauls.remove(id);
            return null;
        }
        for (CompanionEntity c : able) if (Throws.carries(c, Throws.Kind.SMOKE) && Throws.allowed(c, this, now)) return null;
        if (able.stream().noneMatch(c -> c != d && !blocked(c, "drag|" + id, now))) return null;
        Vec3 there = hauls.get(id);
        // The one dragging her there: she is brought as far as she goes, and is seen to there, seen or not.
        for (CompanionEntity c : able) {
            Assignment a = there == null ? null : assigned.get(c.getUUID());
            if (a != null && a.job.kind() == Job.Kind.DRAG && id.equals(a.job.about()) && Math.hypot(c.getX() - there.x, c.getZ() - there.z) <= Casualties.HAULED) {
                hauled.add(id);
                hauls.remove(id);
                return null;
            }
        }
        if (there == null || Casualties.seen(level, there, d.getBbHeight(), known, true)) {
            there = Casualties.coverNear(level, d.position(), d.getBbHeight(), known);
            if (there == null) return null;
            hauls.put(id, there);
        }
        return there;
    }

    /** Whether {@code c} may not try {@code key} for a while: she could not get to it. */
    private boolean blocked(CompanionEntity c, String key, long now) {
        Long until = unreachable.get(c.getUUID() + "|" + key);
        return until != null && until > now;
    }

    /** One of the squad down: one drags them to {@code to} (back in a retreat, or into cover), a medic first, then the nearest. */
    private void drag(List<Spec> specs, LivingEntity down, Vec3 to, double weight, double leash, boolean must) {
        Job dragging = new Job(Job.Kind.DRAG, "drag|" + down.getUUID(), null, to, 0, down.getUUID(), null, false, Halt.MOVING, true, leash);
        specs.add(new Spec(dragging, c -> c != down
                ? weight + Casualties.rescueFit(c.persona().specialty(), true, c.position().distanceTo(down.position()), wounds(c, true)) - pinned(c, dragging) : Assign.CANNOT, must, null));
    }

    /** One treated by another, holding still for it where she is, watching her way. */
    private Job still(CompanionEntity c) {
        Vec3 at = stills.computeIfAbsent(c.getUUID(), id -> c.position());
        return new Job(Job.Kind.HOLD, "still|" + c.getUUID(), c.getOwnerUUID(), at, board.watched.getOrDefault(c.getUUID(), c.getYRot()), null, null, false, Halt.MOVING, false);
    }

    /** The rule of engagement {@code e} is under: her player's, or his own. */
    private Engagement rule(LivingEntity e) {
        UUID player = e instanceof ServerPlayer p ? p.getUUID() : e instanceof CompanionEntity c ? c.getOwnerUUID() : null;
        return player == null ? Engagement.DEFAULT : Squads.orders(player).engagement();
    }

    /** Whether {@code c}'s player has her hold fire. */
    private boolean holdsFire(CompanionEntity c) {
        return rule(c).quiet();
    }

    private static boolean medic(CompanionEntity c) {
        return c.persona().specialty() == Specialty.MEDIC;
    }

    /**
     * What being kept down by fire, or having an enemy on her, counts against her taking {@code job} up: another goes if
     * another can. One on it already keeps it, and stays down till she can go on (she says she cannot get there).
     */
    private double pinned(CompanionEntity c, Job job) {
        Assignment a = assigned.get(c.getUUID());
        return pinnedNow.contains(c.getUUID()) && (a == null || !a.job.key().equals(job.key())) ? Casualties.PINNED : 0;
    }

    /**
     * {@code her} puts something on {@code patient} now, if no one else is (never two on one). Whether she may; she keeps
     * the patient until {@link #applied}, or until her job is no longer treating them.
     */
    public boolean apply(CompanionEntity her, LivingEntity patient) {
        UUID at = applying.get(patient.getUUID());
        if (at != null && !at.equals(her.getUUID())) return false;
        applying.put(patient.getUUID(), her.getUUID());
        return true;
    }

    /** {@code her} is done with {@code patient}, or stopped. */
    public void applied(CompanionEntity her, UUID patient) {
        applying.remove(patient, her.getUUID());
    }

    /** Who is putting something on {@code patient} now; null for no one. For tests. */
    public @Nullable UUID applier(UUID patient) {
        return applying.get(patient);
    }

    /**
     * Who of the squad has gone down or got up since the last round: a companion down says so (not out cold); helped up,
     * she thanks them; a player down is called out after the round, by the one going to him.
     */
    private void wentDown(List<LivingEntity> down) {
        java.util.Set<UUID> ids = new java.util.HashSet<>();
        for (LivingEntity d : down) ids.add(d.getUUID());
        if (downSeen) {
            for (CompanionEntity c : members) {
                boolean is = ids.contains(c.getUUID()), was = wasDown.contains(c.getUUID());
                if (is && !was && MedicalApi.get().isDowned(c) && !MedicalApi.get().isOut(c)) Speech.say(c, Lines.DOWNED, Map.of());
                else if (!is && was && c.isAlive()) Speech.say(c, Lines.REVIVED_THANKS, Map.of());
            }
            for (ServerPlayer p : players) if (ids.contains(p.getUUID()) && !wasDown.contains(p.getUUID())) playersDown.add(p.getUUID());
        }
        playersDown.retainAll(ids);
        calledFor.retainAll(ids);
        wasDown.clear();
        wasDown.addAll(ids);
        downSeen = true;
    }

    /**
     * The casualties' lines, a moment after the round, each at her own pace: a player gone down, called out by the one
     * going to him (or the nearest); one of them down, the one going to her says she is coming, with her name, and so does
     * one going to one held of her own accord (sent, her answer to the order says it); one treating herself asks another to
     * watch her way ({@code {sector}}: ahead, right, behind or left of her player); one taking up the cover of one whose gun
     * is jammed says she has them.
     */
    private void casualtyLines(List<CompanionEntity> able, Map<UUID, Job> jobs, Map<UUID, Job> before, long now) {
        for (UUID pid : playersDown) {
            // Sent to him by his order, she answers it with his name instead.
            if (calledFor.contains(pid)) continue;
            ServerPlayer p = player(pid);
            CompanionEntity who = p == null ? null : goingTo(able, jobs, pid);
            if (p != null && who == null) who = able.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(p))).orElse(null);
            if (who == null) continue;
            calledFor.add(pid);
            lines.add(new Scheduled(who, Lines.PLAYER_DOWNED, Map.of(), now + who.persona().reactionTicks(who.getRandom())));
        }
        playersDown.clear();
        for (CompanionEntity c : members) {
            if (!wasDown.contains(c.getUUID()) || carried(c)) continue;
            CompanionEntity who = goingTo(able, jobs, c.getUUID());
            for (CompanionEntity scout : able) {
                if (Persona.HARU.equals(scout.character()) && scout.rapport().sight(c, now)
                        && !calledFor.contains(c.getUUID()) && who == null
                        && !holdsFire(scout) && Speech.say(scout, Lines.TRAIL, Map.of())) {
                    calledFor.add(c.getUUID());
                }
            }
            if (calledFor.contains(c.getUUID()) || who == null) continue;
            calledFor.add(c.getUUID());
            lines.add(new Scheduled(who, Lines.REVIVING, Speech.name(c.getDisplayName()), now + who.persona().reactionTicks(who.getRandom())));
        }
        for (CompanionEntity c : able) {
            Job j = jobs.get(c.getUUID()), was = before.get(c.getUUID());
            if (j == null || j.kind() != Job.Kind.RESCUE || j.urgent() || j.about() == null || was != null && was.key().equals(j.key())) continue;
            Entity held = level.getEntity(j.about());
            if (held != null) lines.add(new Scheduled(c, Lines.REVIVING, Speech.name(held.getDisplayName()), now + c.persona().reactionTicks(c.getRandom())));
        }
        // One taking up the cover of one whose gun is jammed says she has them.
        for (CompanionEntity c : able) {
            Job j = jobs.get(c.getUUID()), was = before.get(c.getUUID());
            if (j == null || j.kind() != Job.Kind.COVER || !j.key().startsWith("cover|jam|") || was != null && was.key().equals(j.key())) continue;
            lines.add(new Scheduled(c, Lines.COVERING, Map.of(), now + c.persona().fastest()));
        }
        for (CompanionEntity c : able) {
            Job j = jobs.get(c.getUUID()), was = before.get(c.getUUID());
            if (j == null || j.kind() != Job.Kind.TREAT || !c.getUUID().equals(j.about()) || was != null && was.key().equals(j.key())) continue;
            ServerPlayer owner = player(c.getOwnerUUID());
            Map<String, Component> fills = new LinkedHashMap<>();
            fills.put("sector", Casualties.sector(j.yaw(), owner != null ? owner.getYHeadRot() : c.getYRot()).text());
            lines.add(new Scheduled(c, Lines.COVER_ME, fills, now + c.persona().fastest()));
        }
    }

    /** Of {@code able}, the one helping up or dragging {@code id}; null for none. */
    private static @Nullable CompanionEntity goingTo(List<CompanionEntity> able, Map<UUID, Job> jobs, UUID id) {
        for (CompanionEntity c : able) {
            Job j = jobs.get(c.getUUID());
            if (j != null && (j.kind() == Job.Kind.HELP_UP || j.kind() == Job.Kind.DRAG) && id.equals(j.about())) return c;
        }
        return null;
    }

    /** Where a retreat under fire goes: the first player's retreat point still being bounded to. */
    private @Nullable Vec3 retreatPoint() {
        for (Map.Entry<UUID, Bound> e : bounds.entrySet()) {
            if (e.getValue().done) continue;
            ServerPlayer p = player(e.getKey());
            if (p == null) continue;
            Order order = Squads.orders(p).squad(dev.apoc.companion.squad.OrderKind.Slot.STANDING);
            Given at = given.getOrDefault(p.getUUID(), new Given(p.position(), p.getYRot()));
            if (order != null && order.target() != null) return order.target().pos();
            return at.at().add(Formation.travel(at.yaw()).scale(-16));
        }
        return null;
    }

    /**
     * Someone being helped up in a fight with those who shoot about (or having their bleeding stopped first, down): smoke
     * between them and the nearest that shoots, once, from whoever carries it (the one covering first, then the one
     * helping, then any of them).
     */
    private void rescueSmoke(List<CompanionEntity> able, Map<UUID, Job> jobs) {
        if (!board.anyKnown()) return;
        for (Job help : jobs.values()) {
            if (help.about() == null || smokedFor.contains(help.about())) continue;
            boolean staunching = help.kind() == Job.Kind.TREAT && level.getEntity(help.about()) instanceof LivingEntity d && down(d);
            if (help.kind() != Job.Kind.HELP_UP && !staunching) continue;
            Blackboard.Known shooter = null;
            for (Blackboard.Known k : board.known()) {
                if (Threats.shoots(k.who()) && (shooter == null || k.at().distanceToSqr(help.anchor()) < shooter.at().distanceToSqr(help.anchor()))) shooter = k;
            }
            if (shooter == null) continue;
            List<CompanionEntity> order = new ArrayList<>();
            for (CompanionEntity c : able) if (jobs.get(c.getUUID()).kind() == Job.Kind.COVER && help.about().equals(jobs.get(c.getUUID()).about())) order.add(c);
            for (CompanionEntity c : able) if (jobs.get(c.getUUID()) == help) order.add(c);
            order.addAll(able);
            Vec3 toward = shooter.at().subtract(help.anchor()).multiply(1, 0, 1);
            Vec3 at = help.anchor().add(toward.lengthSqr() < 1e-6 ? Vec3.ZERO : toward.normalize().scale(Math.min(3, toward.length() / 2)));
            for (CompanionEntity c : order) {
                if (dev.apoc.companion.body.Throws.carries(c, dev.apoc.companion.body.Throws.Kind.SMOKE)) {
                    smokes.put(c.getUUID(), at);
                    smokedFor.add(help.about());
                    break;
                }
            }
        }
    }

    /** Whether she has something to fire with: a gun not worn out, with a round in it, or one among what she carries. */
    static boolean armed(CompanionEntity c) {
        dev.apoc.mobs.bandit.gun.Firearm gun = c.firearm();
        return gun != null && !Guns.wornOut(c.getMainHandItem()) && (gun.loaded(c) || gun.hasRounds(c, dev.apoc.companion.Carried.of(c)));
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
        // Only adapt a normal follow assignment after urgent jobs have been allocated. Aboard a craft she keeps her seat there.
        var orders = Squads.orders(p);
        var leisure = orders.downtime();
        var meal = leisure.place(p, c.getUUID(), now);
        if (meal == null && leisure.relaxed() && !job.urgent() && quietFor(c,now)
                && orders.standing(c.getUUID()).kind()==OrderKind.FOLLOW
                && (c.together().room().active() || c.together().sofa().active())) {
            var spot=c.together().sofa().active()?c.together().sofa().destination():c.together().room().destination();
            return new Job(Job.Kind.SOCIAL,"room|"+c.getUUID(),p.getUUID(),spot,c.getYRot(),null,null,false,Halt.REST,false);
        }
        if (!job.urgent() && (meal != null || leisure.relaxed() && l.still(now) >= 16)
                && orders.standing(c.getUUID()).kind() == OrderKind.FOLLOW && quietFor(c, now) && !CraftCabin.get().aboard(p)
                && c.aboard() == null && Decks.under(p) == null) {
            Vec3 centre = meal != null ? meal.centre() : p.position();
            Vec3 seat;
            if (meal != null) seat = meal.seat();
            else {
                List<UUID> following = members.stream().filter(m -> p.getUUID().equals(m.getOwnerUUID()) && Duty.free(m)
                        && orders.standing(m.getUUID()).kind() == OrderKind.FOLLOW).map(CompanionEntity::getUUID).sorted().toList();
                seat = dev.apoc.companion.squad.Downtime.seat(centre, travel, following.indexOf(c.getUUID()), following.size());
                if (Persona.HARU.equals(c.character())) {
                    // Preserve the reserved sector in a group. A sole companion can sit at her captain's elbow.
                    Vec3 way = following.size() == 1 ? Formation.travel(travel + 88) : seat.subtract(centre).normalize();
                    seat = centre.add(way.scale(c.rapport().close() ? 1.35 : 1.8));
                }
            }
            String key = (meal == null ? "relax|" : "table|" + meal.invited() + "|") + c.getUUID();
            return new Job(Job.Kind.SOCIAL, key, p.getUUID(), seat, yawOf(seat, centre), null, null, false, Halt.REST, false);
        }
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
            if (Squads.orders(e.getKey()).downtime().relaxed() && l.still(now) > 180 && now >= l.chatAt
                    && !Squads.orders(e.getKey()).engagement().quiet()) {
                var companions = able.stream().filter(c -> e.getKey().equals(c.getOwnerUUID()) && c.relaxed()
                        && c.stance() == dev.apoc.companion.Doing.Stance.SIT && c.meal().isEmpty()
                        && quietFor(c, now)).toList();
                if (!companions.isEmpty()) {
                    var speaker = companions.get(level.getRandom().nextInt(companions.size()));
                    if (!Speech.busy(speaker) && (speaker.rapport().chat(now) || Speech.say(speaker, Lines.AT_EASE, Map.of())))
                        l.chatAt = now + (long) ((CHAT_LEAST + level.getRandom().nextInt(CHAT_MORE)) * speaker.persona().chatter());
                    else l.chatAt = now + 100;
                }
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

    // --- going in through a door (design doc: 实际做法：突入)

    /** {@code leader} gave the word to go in on {@code order}: the breach under it takes it (in its round, if it has none yet). */
    void word(ServerPlayer leader, Order order) {
        Breach b = breaches.get(order);
        if (b != null) b.word = true;
        else words.add(order);
        replan = true;
    }

    /** What {@code her} is to do at a door now; null for nothing. */
    public @Nullable Breach.Work work(UUID her) {
        for (Breach b : breaches.values()) {
            Breach.Work w = b.work.get(her);
            if (w != null) return w;
        }
        return null;
    }

    /** {@code her} did {@code task} at the door ({@code thrown}: the flashbang she threw in). */
    public void done(CompanionEntity her, Breach.Task task, @Nullable net.minecraft.world.entity.projectile.Projectile thrown) {
        Breaches.done(this, her, task, thrown);
    }

    /** Whether {@code her} is going into or clearing a room now: she fires freely there (design doc: 实际做法：突入). */
    public boolean clearing(UUID her) {
        return Breaches.clearing(this, her) != null;
    }

    /** The way {@code her} watches while she clears a room (her sector); null when she is not clearing one. */
    public @Nullable Float sector(UUID her) {
        Breach b = Breaches.clearing(this, her);
        return b == null ? null : b.ways.get(her);
    }

    /** The way in under {@code leader}'s squad-wide order now; null for none. For tests and the screen. */
    public @Nullable Breach breachOf(UUID leader) {
        for (Breach b : breaches.values()) if (b.leader.equals(leader) && b.order.to() == null) return b;
        for (Breach b : breaches.values()) if (b.leader.equals(leader)) return b;
        return null;
    }

    // --- answering orders

    /**
     * {@code leader} gave an order, or changed his rule: one of his companions answers it this round. An order that reaches
     * one of his lying in a bed awake gets her up to do it; one to lie down in the very bed she lies in is done already.
     */
    void heard(ServerPlayer leader, @Nullable Order order, @Nullable Engagement engagement) {
        answers.put(leader.getUUID(), new Answer(leader.getUUID(), order, engagement));
        if (order != null) {
            // What those who hold and watch go by: another kind of order in between turns none of them round.
            if (order.kind().slot() == OrderKind.Slot.STANDING) given.put(leader.getUUID(), new Given(leader.position(), leader.getYRot()));
            for (CompanionEntity c : members) {
                if (!leader.getUUID().equals(c.getOwnerUUID()) || order.to() != null && !order.to().equals(c.getUUID())) continue;
                if (order.kind() == OrderKind.HOLD || order.kind() == OrderKind.MOVE_TO) post(c, order);
                if (!c.lyingAwake()) continue;
                if (MedicalApi.get().tended(c) || order.kind() == OrderKind.MEAL
                        || order.kind() == OrderKind.FOCUS_FIRE || order.kind() == OrderKind.HOLD) continue;
                // To a supply pod only those go who have something there: the rest lie on.
                if (order.kind() == OrderKind.RESUPPLY && !Squads.orders(leader).supplies().going(c.getUUID())) continue;
                CompanionEntity.InBed in = c.bed();
                Beds.Bed there = order.kind() == OrderKind.LIE_DOWN && order.target() != null && order.target().block() != null
                        ? Beds.at(level, order.target().block()) : null;
                if (there != null && in != null && there.head().equals(in.head())) Squads.orders(leader).bedDone(c.getUUID());
                else c.getUpFromBed();
            }
        }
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
                    case HOLD_FIRE, SILENT -> Lines.ACK_ROE_HOLD;
                };
                who = first(his, now);
            } else {
                Order order = answer.order();
                UUID to = order.to();
                List<CompanionEntity> bound = to == null ? his : his.stream().filter(c -> c.getUUID().equals(to)).toList();
                // Sent to a supply pod, one of those who go says so; nobody, if they are held up.
                if (order.kind() == OrderKind.RESUPPLY) {
                    List<CompanionEntity> all = bound;
                    bound = new ArrayList<>();
                    for (int m = 0; m < able.size(); m++) {
                        if (chosen[m] >= 0 && specs.get(chosen[m]).job().kind() == Job.Kind.RESUPPLY && all.contains(able.get(m))) bound.add(able.get(m));
                    }
                }
                if (bound.isEmpty()) continue;
                event = switch (order.kind()) {
                    case FOLLOW -> Lines.ACK_FOLLOW;
                    case HOLD, HOLD_DOOR -> Lines.ACK_HOLD;
                    case MOVE_TO, RESUPPLY, MEAL -> Lines.ACK_MOVE;
                    case REGROUP -> Lines.ACK_REGROUP;
                    case RETREAT -> Lines.ACK_RETREAT;
                    case STACK, OPEN_GO, FLASH_GO, CHARGE_GO, WALL_CHARGE, GO -> Lines.ACK_STACK;
                    case FOCUS_FIRE -> Lines.ACK_FOCUS;
                    case HELP_UP -> Lines.REVIVING;
                    case LIE_DOWN -> Lines.ACK_BED;
                };
                // Sent to a bed that turned out taken (or gone): she has said so instead.
                if (order.kind() == OrderKind.LIE_DOWN && (to == null || Squads.orders(answer.leader()).bed(to) != order)) continue;
                who = null;
                if (order.kind() == OrderKind.HELP_UP && order.target() != null) {
                    for (int m = 0; m < able.size(); m++) {
                        Job.Kind kind = chosen[m] < 0 ? null : specs.get(chosen[m]).job().kind();
                        if ((kind == Job.Kind.HELP_UP || kind == Job.Kind.RESCUE) && order.target().entity() != null
                                && order.target().entity().equals(specs.get(chosen[m]).job().about()) && bound.contains(able.get(m))) who = able.get(m);
                    }
                    Entity down = order.target().entity() == null ? null : level.getEntity(order.target().entity());
                    if (down != null) fills = Speech.name(down.getDisplayName());
                    if (down != null) calledFor.add(down.getUUID());
                    // One held off a surgery bed: one says she has to be laid on one first, and nobody goes (the order stands).
                    // On one, and none of them carries a surgery kit: one says so, and nobody goes.
                    if (down instanceof LivingEntity held && rescuable(held) && !onBed(held)) {
                        event = Lines.NEEDS_BED;
                    } else if (down instanceof LivingEntity held && rescuable(held) && bound.stream().noneMatch(c -> kitFor(c, held))) {
                        event = Lines.NO_ITEM;
                        fills = Map.of("item", Component.translatable(SURGERY_KIT));
                    }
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

    /**
     * She could not get to {@code job}: not hers to try for a while. Sent to a bed she cannot get to, she says so and the
     * order is over.
     */
    void unreachable(CompanionEntity her, Job job, long now) {
        if (job.kind() == Job.Kind.RESUPPLY) {
            ServerPlayer owner = player(her.getOwnerUUID());
            if (owner != null) Squads.orders(owner).supplies().failed(owner, her, job);
            replan = true;
            return;
        }
        if (job.kind() == Job.Kind.BED) {
            ServerPlayer owner = player(her.getOwnerUUID());
            if (owner != null && Squads.orders(owner).bedDone(her.getUUID())) Speech.say(her, Lines.CANT_REACH, Map.of());
            replan = true;
            return;
        }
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

    // --- an outside directive (TacticalDirective: the squad AI's learned tactics)

    /** The job the rules gave {@code her} this round, before any directive; null if none. */
    public @Nullable Job ruled(UUID her) {
        return ruled.get(her);
    }

    /** Whether the rules gave {@code her} a care or support job this round that a directive may have her put off. */
    public boolean canPutOff(UUID her) {
        return deferrable.containsKey(her);
    }

    /** Whether the rules gave {@code her} someone down to see to this round that a directive may put off. */
    public boolean canPutOffRescue(UUID her) {
        return deferKinds.get(her) == DeferKind.RESCUE;
    }

    /** Whether the rules gave {@code her} self-treatment this round that a directive may put off. */
    public boolean canPutOffSelfTreat(UUID her) {
        return deferKinds.get(her) == DeferKind.SELF_TREAT;
    }

    /** Whether the rules gave {@code her} ally treatment or non-downed cover (treating/jammed) that a directive may put off. */
    public boolean canPutOffSupport(UUID her) {
        return deferKinds.get(her) == DeferKind.SUPPORT;
    }

    /** Her fighting job this round: the one the rules gave her, or the one she takes up if she puts off a casualty; else null. */
    public @Nullable Job fighting(UUID her) {
        Job instead = deferrable.get(her);
        if (instead != null) return instead;
        Job job = ruled.get(her);
        return job != null && job.kind() == Job.Kind.FIGHT ? job : null;
    }

    /**
     * Classifies {@code c}'s {@code job} if an outside directive may put it off: under free fire, in a fight, not on her
     * player's order, and not in a retreat. Handles rescuing/dragging/covering someone down ({@link DeferKind#RESCUE}),
     * treating herself ({@link DeferKind#SELF_TREAT}), and treating or covering a live squadmate (including covering one
     * whose gun is jammed) ({@link DeferKind#SUPPORT}).
     */
    private @Nullable DeferKind deferKind(CompanionEntity c, Job job) {
        if (workGuards.containsValue(c) || workGuards.containsKey(c.getUUID()) && (c.body().tending()
                || job.kind() != Job.Kind.HELP_UP && job.kind() != Job.Kind.DRAG)) return null;
        if (!board.anyKnown() || rule(c) != Engagement.FREE_FIRE || bounding() || c.getOwnerUUID() == null) return null;
        UUID about = job.about();
        if (about == null) return null;
        Order help = Squads.orders(c.getOwnerUUID()).help(c.getUUID());
        if (help != null && help.target() != null && about.equals(help.target().entity())) return null;
        return switch (job.kind()) {
            case TREAT -> about.equals(c.getUUID()) ? DeferKind.SELF_TREAT : DeferKind.SUPPORT;
            case HELP_UP, DRAG -> !about.equals(c.getUUID()) && level.getEntity(about) instanceof LivingEntity who && down(who)
                    ? DeferKind.RESCUE : null;
            case COVER -> !about.equals(c.getUUID()) && level.getEntity(about) instanceof LivingEntity who
                    ? (down(who) ? DeferKind.RESCUE : DeferKind.SUPPORT) : null;
            default -> null;
        };
    }

    /**
     * What {@code d} makes of {@code c}'s {@code job} this round. Given a deferrable care/support job, she keeps it only
     * when {@code d}'s macro matches ({@link TacticalDirective.MacroAction#RESCUE_OR_DRAG},
     * {@link TacticalDirective.MacroAction#SELF_MEDICATE}, or {@link TacticalDirective.MacroAction#SUPPORT_ALLY}); else she
     * takes up her fighting job and it waits. At her fighting job she fires at the directive's target (one known), from
     * the same anchor and leash: the point and the rest are her body's ({@code body.Fight}). Any other job is the rules'.
     */
    private Job directed(CompanionEntity c, Job job, TacticalDirective d) {
        Job instead = deferrable.get(c.getUUID());
        if (instead != null) {
            DeferKind dk = deferKinds.get(c.getUUID());
            TacticalDirective.MacroAction m = d.macro();
            boolean keep = (dk == DeferKind.RESCUE && m == TacticalDirective.MacroAction.RESCUE_OR_DRAG)
                    || (dk == DeferKind.SELF_TREAT && m == TacticalDirective.MacroAction.SELF_MEDICATE)
                    || (dk == DeferKind.SUPPORT && m == TacticalDirective.MacroAction.SUPPORT_ALLY);
            if (keep) return job;
            job = instead;
        }
        if (job.kind() != Job.Kind.FIGHT) return job;
        UUID t = d.targetId();
        Blackboard.Known k = t == null ? null : board.known(t);
        if (k == null) return job;
        board.targets.put(c.getUUID(), t);
        return new Job(job.kind(), job.key(), job.leader(), job.anchor(), yawOf(c.position(), k.at()), t, job.slot(), job.high(), job.halt(),
                job.urgent(), job.leash());
    }

    /** The fighting job the rules laid out for {@code c} this round (under her standing order, in a fight), if any. */
    private static @Nullable Job fightingJob(CompanionEntity c, List<Spec> specs) {
        String mine = "fight|" + c.getUUID() + "|";
        for (Spec s : specs) if (s.job().kind() == Job.Kind.FIGHT && s.job().key().startsWith(mine)) return s.job();
        return null;
    }
}
