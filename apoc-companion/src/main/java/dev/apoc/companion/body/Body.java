package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Halt;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Leader;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.brain.Terrain;
import dev.apoc.lib.service.MedicalApi;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/**
 * A companion's body at her job (design doc: companions, squad AI, 各人自己的身体): the squad brain says what and where
 * about ({@link Job}); her body picks the exact spot ({@link Spots}), goes there at her player's pace (creeping as he
 * sneaks, running as he sprints, running when far behind or sent), then stands as the job wants: facing her side and
 * watching it, crouched in a ring, at rest (sitting or lying where it is safe), and so on. Her gun is down when nothing
 * threatens or a friend is before her, ready otherwise. Distant followers may rejoin a peaceful owner. Otherwise she retries a failed path
 * and reports unreachable assignments. Out of an aiming player's line of fire she moves at once.
 *
 * <p>Her paces are speeds a player has (blocks a tick), turned into her navigation's speed modifier ({@link #modifier}):
 * a mob's speed on the ground goes with the square of the modifier, a player's with his own speed, so that the old
 * modifiers (walk 1.1, jog 1.5, run 1.9) had her jog at 6 and run at 9.7 blocks a second against his 4.3 and 5.6.
 * Following him on the move, she makes for where her place will be by the time she next picks a spot, at his pace and
 * as much faster as she is off her place, without stopping at each spot; when he turns back she stands until his
 * formation has turned round after him. The fight's own paces ({@link Fight#RUN}) are as they were.
 */
public final class Body {
    /**
     * Within this of her spot's middle she is there (blocks), once she has got there; to get there, within this (she goes
     * on to the middle of her spot's block, not stopping at its edge); within this, when her way there has ended short.
     */
    static final double ARRIVE = 0.6, SETTLE = 0.3, NEAR_ENOUGH = 1.25;
    /** Further than this from her spot she runs, whatever else (blocks); further than this from her place, she may run. */
    static final double CATCH_UP = 12, WELL_BEHIND = 6;
    /** This far from her place in his formation (level with the ground) she has been left behind. */
    static final double LEFT_BEHIND = 16;
    /**
     * How far a mob goes in a tick on level ground once up to speed, over the square of its speed (its movement speed
     * times its navigation's modifier, counted twice: as the input and as the push), from vanilla's friction (0.6 × 0.91)
     * and the 0.98 every input is scaled by. A player's speed counts once: 0.1 walking, 0.13 sprinting, 0.03 sneaking.
     */
    static final double GROUND = 0.98 / (1 - 0.6 * 0.91);
    /**
     * A player's speeds on level ground (blocks a tick): sneaking (1.3 a second), walking (4.32), sprinting (5.61), and
     * sprinting with a jump at each landing (about 7.1).
     */
    static final double SNEAKING = 0.03 * GROUND, WALKING = 0.1 * GROUND, SPRINTING = 0.13 * GROUND, SPRINT_JUMPING = 7.1 / 20;
    /**
     * Her paces (blocks a tick): creeping as he sneaks; strolling to a new spot while he stands (three quarters of his
     * walk); jogging a little faster than he walks, to make up her place; running as fast as he sprints, a little more.
     * Following him on the move she goes at his own pace ({@link #pace}).
     */
    static final double CREEP_PACE = SNEAKING * 1.3, STROLL_PACE = WALKING * 0.75, JOG_PACE = WALKING * 1.12, RUN_PACE = SPRINTING * 1.05;
    /** Her movement speed (her attribute's, {@link CompanionEntity#attributes}). */
    static final double SPEED = 0.25;
    /** A jog and a run as her navigation's speed modifiers: out of a line of fire, and to one down to help up. */
    static final double JOG = modifier(JOG_PACE), RUN = modifier(RUN_PACE);
    /** Following him, how much faster she goes for each block she is off her place (blocks a tick). */
    static final double GAIN = 0.04;
    /** Ticks between new spots and new paths; between tries where there was no way; tries before she gives up on it. */
    static final int REPICK = 10, NO_PATH = 20, TRIES = 3;
    /** Following him on the move, how far ahead of her place she picks her spot (ticks of his going): where it will be when she next picks. */
    static final int LEAD = REPICK;
    /** How near a bed she must be to lie down in it (blocks, flat, from the nearer half's middle). */
    static final double BED_NEAR = 1.8;
    /** How near someone down she must be to help them up (blocks), and how long it may not count before she gives up (ticks). */
    static final double HELP_NEAR = 2.2;
    static final int HELP_STUCK = 40;
    /** A friend this near before her muzzle, and this near its line (blocks), has her lower her gun. */
    static final double FRIEND_NEAR = 4, FRIEND_WIDE = 0.8;

    private final CompanionEntity her;
    private final Fight fight;
    private final Care care;
    private final Mending mending;
    private final Unjamming unjamming;
    private final Holster holster;
    private final Reloading reloading;
    private final Breaching breaching;
    private final Slicing slicing;
    private @Nullable Job job;
    private @Nullable BlockPos spot, escape, pathedTo;
    private @Nullable Vec3 pickedFor;
    private long nextRejoin;
    private long escapeAt = Long.MIN_VALUE / 2;
    private long pickedAt = Long.MIN_VALUE / 2, retryAt, arrivedAt = -1, pathAt = Long.MIN_VALUE / 2;
    private int fails, helpStuck;
    private boolean helping, lying;
    private long nextGear, nextLook, lookBackUntil;
    /** The brain's anchor for her job as last seen, and since when (it is set each round, and he goes on between). */
    private @Nullable Vec3 anchorWas;
    private long anchorAt;
    /** Following him on the move: where her place was last tick, and how fast it goes (blocks a tick, over the last few). */
    private @Nullable Vec3 placeWas;
    private double placeSpeed;
    private float idleYaw;
    private float waterCost;
    private boolean waterFree;
    /** Why she last picked a spot or a way out, for tests' traces. */
    private String why = "";
    /** Whether her spot was picked as she followed him on the move (ahead of her place, not hers to keep once he stops). */
    private boolean pickedFollowing;

    public Body(CompanionEntity her) {
        this.her = her;
        this.fight = new Fight(her);
        this.care = new Care(her);
        this.mending = new Mending(her);
        this.unjamming = new Unjamming(her);
        this.holster = new Holster(her);
        this.reloading = new Reloading(her);
        this.breaching = new Breaching(her);
        this.slicing = new Slicing(her);
    }

    /** Her body in a fight: at the fighting jobs ({@link Job.Kind#fighting}). */
    public Fight fight() {
        return fight;
    }

    /** Her two guns, and going from one to the other ({@link Holster}). */
    public Holster holster() {
        return holster;
    }

    /**
     * Whether she has a treatment under way: something she is putting on someone, a kit held on one held, or one down she
     * is at helping up. A hit in the open does not break it off ({@link ReflexGoal}; the lead, 2026-12-19).
     */
    public boolean tending() {
        return care.busy() || helping && job().kind() == Job.Kind.HELP_UP;
    }

    /** Her job now, as the brain has it (or staying where she is). */
    public Job job() {
        return SquadBrains.job(her);
    }

    /**
     * Whether her job wants her to drop the rest: an order to be somewhere or someone to help up, treat or bring round she
     * has not got to, far behind her place, or standing in the line of fire of a squad player who aims.
     */
    public boolean urgent() {
        Job j = job();
        if (j.kind() == Job.Kind.STAY || j.kind().fighting()) return false;
        if (j.kind() == Job.Kind.SEARCH || j.kind() == Job.Kind.HELP_UP || j.kind() == Job.Kind.TREAT || j.kind() == Job.Kind.RESCUE || j.kind() == Job.Kind.BREACH
                || j.kind() == Job.Kind.PIE || j.kind() == Job.Kind.BED) return true;
        SquadBrain brain = SquadBrains.of(her);
        if (brain != null && Spots.inLineOfFire(her, brain, true) != null) return true;
        Vec3 to = spot != null && job != null && job.key().equals(j.key()) ? Vec3.atBottomCenterOf(spot) : j.anchor();
        double d = flat(her.position(), to);
        return d > CATCH_UP || j.urgent() && d > ARRIVE + 0.4;
    }

    public void start() {
        waterCost = her.getPathfindingMalus(PathType.WATER);
        her.setPathfindingMalus(PathType.WATER, 0);
        waterFree = true;
        pickedAt = Long.MIN_VALUE / 2;
    }

    public void stop() {
        if (job != null && job.kind() == Job.Kind.SEARCH && her.getOwnerUUID() != null)
            Squads.orders(her.getOwnerUUID()).search().pause(her.getUUID());
        her.getNavigation().stop();
        her.meals().interrupt();
        care.cancel();
        mending.cancel();
        unjamming.cancel();
        reloading.cancel();
        breaching.stop();
        slicing.stop();
        if (waterFree) her.setPathfindingMalus(PathType.WATER, waterCost);
        waterFree = false;
        if (lying || her.stance() == Doing.Stance.SIT) getUp();
    }

    public void tick() {
        long now = her.level().getGameTime();
        SquadBrain brain = SquadBrains.of(her);
        SquadBrain.Assignment a = SquadBrains.assignment(her);
        Job j = job();
        if (job == null || !job.key().equals(j.key())) {
            spot = null;
            fails = 0;
            helping = false;
            helpStuck = 0;
            arrivedAt = -1;
        }
        job = j;
        Leader leader = her.getOwnerUUID() == null ? null : SquadBrains.leader(her.getOwnerUUID());
        // Slicing no more (whatever she does now): her lean back.
        if (j.kind() != Job.Kind.PIE) slicing.stop();
        // Smoke the brain asked her for (to cover a rescue), if she has it and the rule lets her.
        if (brain != null) Throws.askedSmoke(her, brain, now);
        // Out of a fight, her jammed gun cleared where she stands (design doc: 卡壳); at any other job it begins again later.
        if (j.kind() == Job.Kind.CLEAR) {
            care.cancel();
            mending.cancel();
            if (lying || her.stance() == Doing.Stance.SIT) getUp();
            clear(j, now);
            return;
        }
        unjamming.cancel();
        // After a fight, her gun topped off where she stands (design doc: 打完补弹); at any other job, nothing loaded.
        if (j.kind() == Job.Kind.RELOAD) {
            care.cancel();
            mending.cancel();
            if (lying || her.stance() == Doing.Stance.SIT) getUp();
            reloading.tick(j, now);
            return;
        }
        reloading.cancel();
        // Her own armour, mended where she is (design doc: 修护甲); at any other job she lets it be, nothing spent.
        if (j.kind() == Job.Kind.REPAIR) {
            care.cancel();
            if (lying || her.stance() == Doing.Stance.SIT) getUp();
            mending.tick(j, now);
            return;
        }
        mending.cancel();
        if (j.kind() == Job.Kind.HELP_UP) {
            helpUp(j, now);
            return;
        }
        if (j.kind() == Job.Kind.TREAT) {
            care.tick(j, now);
            return;
        }
        // One held (待救): to her, and a surgery kit she carries held on her.
        if (j.kind() == Job.Kind.RESCUE) {
            care.rescue(j, now);
            return;
        }
        care.cancel();
        if (her.together().music().active() && her.together().music().approach(now)) return;
        if (her.together().sofa().approach(now)) return;
        if (!her.together().engaged() && her.together().room().approach(now)) return;
        if (her.together().approach(now)) {
            if (lying || her.stance() != Doing.Stance.STAND) getUp();
            return;
        }
        if (j.kind() == Job.Kind.SEARCH) {
            if (lying || her.stance() == Doing.Stance.SIT) getUp();
            if (her.getOwner() instanceof ServerPlayer owner)
                Squads.orders(owner).search().work(owner, her, j, now);
            return;
        }
        if (j.kind() == Job.Kind.RESUPPLY && her.getOwner() instanceof ServerPlayer owner
                && Squads.orders(owner).supplies().collect(owner, her, j, brain)) {
            her.getNavigation().stop();
            return;
        }
        // On her way to a supply pod: straight there, whatever he aims at and whoever stands by it; it takes a moment.
        if (j.kind() == Job.Kind.RESUPPLY) {
            if (lying || her.stance() == Doing.Stance.SIT) getUp();
            her.setStance(Doing.Stance.STAND);
            her.setGun(Doing.Gun.LOWERED);
            go(j.anchor(), RUN, now);
            return;
        }
        // Sent to a bed: there, and down in it.
        if (j.kind() == Job.Kind.BED) {
            bed(j, now);
            return;
        }
        // At the door of a way in: her hands at it (design doc: 实际做法：突入).
        if (j.kind() == Job.Kind.BREACH) {
            breaching.tick(j, now);
            return;
        }
        // Through a doorway after her player, the first of them: slicing the pie on her way.
        if (j.kind() == Job.Kind.PIE) {
            slicing.tick(j, now);
            return;
        }
        boolean resting = j.kind() == Job.Kind.FORMATION && j.halt() == Halt.REST && a != null && a.rest() != SquadBrain.Rest.WATCH;
        if (j.kind() == Job.Kind.SOCIAL && lying) getUp();
        if (!resting && j.kind() != Job.Kind.SOCIAL && (lying || her.stance() == Doing.Stance.SIT)) getUp();

        if (j.kind() == Job.Kind.FORMATION && brain != null && now >= nextRejoin
                && her.getOwner() instanceof ServerPlayer owner && her.distanceToSqr(owner) >= CatchUp.REJOIN_SQR) {
            nextRejoin = now + SquadBrain.EVERY;
            if (CatchUp.returnToOwner(her, brain, j)) {
                spot = escape = pathedTo = null;
                placeWas = pickedFor = anchorWas = null;
                pickedAt = pathAt = Long.MIN_VALUE / 2;
                arrivedAt = -1;
                retryAt = fails = 0;
                why = "rejoined owner";
                return;
            }
        }
        // A formation or cover on blocks would take her over the side.
        if (her.aboard() != null) {
            her.getNavigation().stop();
            if (brain != null) brain.board().claim(her.getUUID(), her.position());
            gun(j, a, brain, leader);
            return;
        }
        // Out of a player's line of fire first, the nearest way out: at once, running, if he aims.
        ServerPlayer inLine = brain == null ? null : Spots.inLineOfFire(her, brain, false);
        boolean aimedAt = inLine != null && Aiming.aiming(inLine);
        if (inLine != null) {
            if (escape == null || now - escapeAt >= REPICK) {
                escape = Spots.pick(her, brain, her.position(), 3.5, false, j.yaw(), false, escape);
                escapeAt = now;
                why = "out of the line of fire" + (aimedAt ? ", aimed" : "");
            }
            if (escape != null) {
                arrivedAt = -1;
                go(Vec3.atBottomCenterOf(escape), aimedAt ? RUN : JOG, now);
                her.setStance(Doing.Stance.STAND);
                her.setGun(Doing.Gun.LOWERED);
                return;
            }
        } else {
            escape = null;
        }
        // He has turned back (goes against the way his formation faces, which turns after him a round at a time): the
        // places swing round him through where he is going. She stays where she is, out of his way, until they are round.
        if (j.kind() == Job.Kind.FORMATION && leader != null && leader.onTheMove() && leader.going().dot(leader.travel()) < 0
                && flat(her.position(), j.anchor()) < LEFT_BEHIND) {
            her.getNavigation().stop();
            why = "he turned back";
            lookOnTheWay(j, now);
            gun(j, a, brain, leader);
            return;
        }
        // Her place now; following him on the move, she makes for where it will be by the time she picks again.
        boolean following = following(j, leader);
        Vec3 place = place(j, leader, now);
        placeSpeed = !following ? 0 : placeWas == null ? leader.speed() : placeSpeed * 0.5 + flat(place, placeWas) * 0.5;
        placeWas = following ? place : null;
        Vec3 ahead = following ? place.add(leader.travel().scale(leader.speed() * LEAD)) : place;
        // Prefer the player's route to a distant flank after a failed path or a large separation.
        if (j.kind() == Job.Kind.FORMATION && leader != null && leader.at() != null
                && flat(her.position(), place) >= LEFT_BEHIND && flat(her.position(), leader.at()) >= 12) {
            Vec3 via = fails > 0 || flat(her.position(), leader.at()) >= 32 ? leader.waypoint(her.position(), this::footing) : null;
            ahead = via != null ? via : leader.at().lerp(place, .35);
        }
        String bad = spot == null || brain == null ? null : Spots.why(her, brain, Vec3.atBottomCenterOf(spot), tight(j) ? Spots.TIGHT : Spots.APART);
        boolean moved = pickedFor == null || flat(pickedFor, ahead) > 1.0;
        // Following him, she is never to get to her spot and stop: nearly there, a spot further on.
        boolean reached = following && spot != null && now - pickedAt >= 2 && flat(her.position(), Vec3.atBottomCenterOf(spot)) <= NEAR_ENOUGH;
        // In a stack, off her very place (it was taken a moment), she looks again now and then.
        boolean offPlace = tight(j) && spot != null && !spot.equals(BlockPos.containing(j.anchor())) && now - pickedAt >= REPICK * 2;
        if (spot == null || bad != null || offPlace || aimedAt && arrivedAt >= 0 || moved && now - pickedAt >= REPICK || reached
                || arrivedAt < 0 && now - pickedAt >= REPICK * 4) {
            why = spot == null ? "a new job" : bad != null ? "her spot: " + bad : offPlace ? "off her place" : aimedAt && arrivedAt >= 0 ? "aimed at" : moved && now - pickedAt >= REPICK
                    ? "her place moved" : reached ? "nearly there, he goes on" : "not there yet";
            pick(j, ahead, following, brain, now);
        }

        Vec3 to = Vec3.atBottomCenterOf(spot);
        double d = flat(her.position(), to);
        // There: close to her spot's middle, or as close as her way there brought her. Following him on the move, never:
        // she keeps going at his pace.
        boolean inSpot = her.blockPosition().equals(spot);
        boolean there = !following && Math.abs(her.getY() - to.y) <= 1.2
                && (d <= (arrivedAt >= 0 ? ARRIVE : SETTLE) || !inSpot && her.getNavigation().isDone() && spot.equals(pathedTo) && d <= NEAR_ENOUGH);
        if (!there) {
            arrivedAt = -1;
            boolean hurry = aimedAt || j.urgent() || d > CATCH_UP;
            go(to, modifier(pace(leader, following, place, d, hurry)), now);
            her.setStance(leader != null && leader.sneaking() && !hurry ? Doing.Stance.CROUCH : Doing.Stance.STAND);
            lookOnTheWay(j, now);
        } else {
            her.getNavigation().stop();
            // Shoulder to shoulder, as near as her way brought her is not near enough: the last of it straight.
            if (tight(j) && d > ARRIVE) her.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.0);
            if (arrivedAt < 0) arrivedAt = now;
            stand(j, a, leader, now);
        }
        gun(j, a, brain, leader);
    }

    // --- getting there

    /**
     * A spot for her job about {@code centre}: the one she has, unless it is clearly beaten, or she follows him on the move,
     * or did when she picked it (a spot ahead of where her place was, which is no spot of hers once he stops).
     */
    private void pick(Job j, Vec3 centre, boolean following, @Nullable SquadBrain brain, long now) {
        double radius;
        boolean view = false, high = j.high();
        switch (j.kind()) {
            case FORMATION -> {
                radius = switch (j.halt()) {
                    case MOVING -> 1.5;
                    case WATCH -> 2.5;
                    default -> high ? 2.0 : 1.2;
                };
                view = j.halt() == Halt.WATCH || j.halt() != Halt.MOVING && high;
            }
            case SOCIAL -> radius = 1.1;
            case STACK -> radius = 0.5;
            case ENTER -> radius = 0.6;
            case DOOR -> {
                radius = 1.5;
                view = true;
            }
            case RETREAT -> radius = 2.5;
            default -> radius = 1.5;
        }
        // Shoulder to shoulder in a stack and going in, and never in a doorway's funnel there; there her very place, not the
        // one she happens to have.
        boolean tight = tight(j);
        double apart = tight ? Spots.TIGHT : Spots.APART;
        BlockPos kept = following || pickedFollowing || tight ? null : spot;
        BlockPos found = Spots.pick(her, brain, centre, radius, high, j.yaw(), view, kept, apart, tight);
        if (found == null) found = Spots.pick(her, brain, centre, radius + (tight ? 1 : 2), high, j.yaw(), view, kept, apart, tight);
        if (found == null) found = her.blockPosition();
        if (!found.equals(spot)) pathAt = Long.MIN_VALUE / 2;
        spot = found;
        pickedFollowing = following;
        pickedFor = centre;
        pickedAt = now;
        if (brain != null) brain.board().claim(her.getUUID(), Vec3.atBottomCenterOf(found));
    }

    /** Whether there is somewhere to stand at {@code p}, a point he went through, or right beside it. */
    private boolean footing(Vec3 p) {
        BlockPos at = BlockPos.containing(p);
        for (BlockPos by : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) if (Terrain.standable(her, by)) return true;
        return false;
    }

    private void go(Vec3 to, double speed, long now) {
        // No way is made from the air (put there, or falling): first she lands.
        if (now < retryAt || !her.onGround() && !her.isInWater()) return;
        var nav = her.getNavigation();
        if (nav.isDone() || now - pathAt >= REPICK) {
            pathAt = now;
            pathedTo = BlockPos.containing(to);
            BlockPos target = BlockPos.containing(to);
            Path path = nav.createPath(to.x, to.y, to.z, 0);
            // A way that ends short of it is still a way, if it gets her nearer: no way at all is one that does not.
            boolean none = path == null || !path.canReach() && (path.getEndNode() == null
                    || path.getEndNode().distanceTo(target) > 1.5F && path.getEndNode().distanceTo(target) >= Math.sqrt(her.blockPosition().distSqr(target)) - 1);
            if (none) {
                boolean follow = job != null && job.kind() == Job.Kind.FORMATION;
                // Following him on the move, or left behind, she never gives him up. He standing and she near, a place she cannot
                // get to is not hers for a while.
                boolean goesOn = follow && (!job.halt().halted() || flat(her.position(), job.anchor()) >= LEFT_BEHIND);
                retryAt = now + (follow && !job.halt().halted() || job != null && job.urgent() ? NO_PATH / 4 : NO_PATH);
                if (follow) pickedAt = Long.MIN_VALUE / 2;
                fails = Math.min(TRIES, fails + 1);
                if (fails >= TRIES && job != null && !goesOn) {
                    SquadBrains.unreachable(her, job);
                    fails = 0;
                }
                if (path == null) return;
            } else {
                fails = 0;
            }
            nav.moveTo(path, speed);
        }
        nav.setSpeedModifier(speed);
        // In the block already, the way there is done at once: on to its middle, straight.
        if (nav.isDone() && her.blockPosition().equals(BlockPos.containing(to))) her.getMoveControl().setWantedPosition(to.x, to.y, to.z, speed);
    }

    /** Whether her job keeps her shoulder to shoulder with the others and out of doorways' funnels: a stack, going in. */
    private static boolean tight(Job j) {
        return j.kind() == Job.Kind.STACK || j.kind() == Job.Kind.ENTER;
    }

    /** Whether she keeps her place in his formation as he goes on: he is on the move, not halted. */
    private static boolean following(Job j, @Nullable Leader leader) {
        return j.kind() == Job.Kind.FORMATION && j.halt() == Halt.MOVING && leader != null && leader.onTheMove();
    }

    /**
     * Where her job's anchor is now: as the brain set it at its last round (it thinks every {@link SquadBrain#EVERY}
     * ticks), and, as she follows him on the move, gone on as far as he has gone since.
     */
    private Vec3 place(Job j, @Nullable Leader leader, long now) {
        if (!j.anchor().equals(anchorWas)) {
            anchorWas = j.anchor();
            anchorAt = now;
        }
        if (!following(j, leader)) return j.anchor();
        Vec3 was = leader.at();
        if (was != null && her.getOwner() instanceof ServerPlayer him && him.level() == her.level()) {
            return j.anchor().add(him.getX() - was.x, 0, him.getZ() - was.z);
        }
        return j.anchor().add(leader.travel().scale(leader.speed() * Math.min(now - anchorAt, SquadBrain.EVERY)));
    }

    /**
     * How fast she goes to her spot (blocks a tick). In a hurry (sent, aimed at, far off), running. Following him on the
     * move, as fast as her place goes (his pace, and nothing once he stops) and {@link #GAIN} faster for each block she is
     * off her place (slower for each she is ahead of it), up to a jog, a creep as he sneaks, or a run as he sprints or when
     * she is well behind. Else at a stroll (creeping as he sneaks), jogging when well off her spot.
     */
    private double pace(@Nullable Leader leader, boolean following, Vec3 place, double d, boolean hurry) {
        double lag = flat(her.position(), place);
        if (job != null && job.kind() == Job.Kind.FORMATION && leader != null && lag > 4
                && (hurry || lag > WELL_BEHIND || following && leader.sprinting())) {
            double cap = CatchUp.pace(leader.speed(), lag);
            if (hurry || lag >= 12) return cap;
            if (!leader.sneaking() && following && leader.travel().dot(place.subtract(her.position())) > 0)
                return Math.min(cap, placeSpeed + GAIN * lag);
        }
        if (hurry) return run(leader);
        boolean sneaks = leader != null && leader.sneaking();
        if (!sneaks && job != null && job.kind() == Job.Kind.SOCIAL && lag > 3
                && dev.apoc.companion.character.Persona.HARU.equals(her.character())) return JOG_PACE;
        if (!following) return sneaks ? CREEP_PACE : d > WELL_BEHIND ? JOG_PACE : STROLL_PACE;
        Vec3 me = her.position(), travel = leader.travel();
        double behind = (place.x - me.x) * travel.x + (place.z - me.z) * travel.z, off = flat(me, place);
        double most = leader.sprinting() || off > WELL_BEHIND ? (sneaks ? JOG_PACE : run(leader)) : sneaks ? CREEP_PACE : JOG_PACE;
        return Mth.clamp(placeSpeed + GAIN * (behind < 0 ? behind : off), 0, most);
    }

    /**
     * Her run (blocks a tick): a little faster than he sprints, or than he goes now if that is faster (sprinting and
     * jumping, up to that). A distant formation slot gets more headroom in CatchUp.
     */
    private static double run(@Nullable Leader leader) {
        return leader == null ? RUN_PACE : Mth.clamp(leader.speed(), SPRINTING, SPRINT_JUMPING) * 1.05;
    }

    /** The modifier of her movement speed at which she goes {@code pace} blocks a tick on level ground, once up to speed. */
    public static double modifier(double pace) {
        return Math.sqrt(pace / GROUND) / SPEED;
    }

    /** On her way: her head to her side, as far as it turns; the last of the file now and then looks back. */
    private void lookOnTheWay(Job j, long now) {
        float yaw = j.yaw();
        if (j.slot() != null && (j.slot() == dev.apoc.companion.brain.SlotKind.REAR_GUARD || j.slot() == dev.apoc.companion.brain.SlotKind.REAR_HIGH)) {
            if (now >= lookBackUntil + 140 + (her.getId() % 5) * 20) lookBackUntil = now + 40;
            if (now < lookBackUntil) yaw = her.yBodyRot + 180;
        }
        if (Math.abs(Mth.wrapDegrees(yaw - her.yBodyRot)) <= 100) look(yaw, 0);
    }

    // --- there

    /** As her job wants her once there: how she stands, which way she faces, at rest or not. */
    private void stand(Job j, @Nullable SquadBrain.Assignment a, @Nullable Leader leader, long now) {
        boolean sneaking = leader != null && leader.sneaking();
        long there = now - arrivedAt;
        float sweep = 18 * Mth.sin((now + her.getId() * 13) / 30F);
        switch (j.kind()) {
            case FORMATION -> {
                switch (j.halt()) {
                    case MOVING, WATCH -> {
                        her.setStance(sneaking ? Doing.Stance.CROUCH : Doing.Stance.STAND);
                        face(j.yaw() + (j.halt() == Halt.WATCH ? sweep : 0));
                    }
                    case RING -> {
                        her.setStance(Doing.Stance.CROUCH);
                        face(j.yaw() + sweep);
                    }
                    case REST -> rest(j, a == null ? SquadBrain.Rest.WATCH : a.rest(), now, sweep);
                }
            }
            case SOCIAL -> {
                if (!(her.getOwner() instanceof ServerPlayer owner)) return;
                var meal = Squads.orders(owner).downtime().place(owner, her.getUUID(), now);
                Vec3 centre = meal == null ? owner.position() : meal.centre();
                var mark = Squads.orders(owner).ping(now);
                boolean notice = mark != null && mark.order() == null && her.rapport().stillLooking(mark, now);
                Vec3 lookAt = notice ? mark.target().pos() : centre;
                face(Formation.yaw(lookAt.subtract(her.position())));
                if (notice) her.getLookControl().setLookAt(lookAt.x, lookAt.y, lookAt.z, 24, 20);
                else if (meal == null) {
                    Vec3 eyes = her.rapport().eyeContact(owner, now);
                    her.getLookControl().setLookAt(eyes.x, eyes.y, eyes.z, 18, 12);
                }
                boolean settled = there >= (meal == null ? 58 : 8) && her.distanceToSqr(centre) <= 4.5 * 4.5;
                her.setStance(settled ? Doing.Stance.SIT : Doing.Stance.STAND);
                if (settled) her.meals().atRest(meal);
            }
            case HOLD, RETREAT, DOOR, COVER, ENTER -> {
                her.setStance(there > 20 || sneaking ? Doing.Stance.CROUCH : Doing.Stance.STAND);
                face(j.yaw() + (there > 40 ? sweep * 0.6F : 0));
            }
            case STACK -> {
                her.setStance(sneaking ? Doing.Stance.CROUCH : Doing.Stance.STAND);
                face(j.yaw());
            }
            default -> {}
        }
    }

    /** At rest: keeping watch crouched, seeing to her gun now and then, standing easy and looking about, sitting or lying. */
    private void rest(Job j, SquadBrain.Rest how, long now, float sweep) {
        switch (how) {
            case WATCH -> {
                her.setStance(Doing.Stance.CROUCH);
                face(j.yaw() + sweep);
            }
            case CHECK_GEAR -> {
                her.setStance(Doing.Stance.STAND);
                face(j.yaw());
                if (now >= nextGear) {
                    nextGear = now + 160 + her.getRandom().nextInt(80);
                    if (her.firearm() != null) her.reloading(50, false);
                }
            }
            case IDLE -> {
                her.setStance(Doing.Stance.STAND);
                if (now >= nextLook) {
                    nextLook = now + 60 + her.getRandom().nextInt(60);
                    idleYaw = j.yaw() + her.getRandom().nextInt(120) - 60;
                    if (her.getRandom().nextInt(6) == 0) her.act("act_yawn", 50);
                }
                face(idleYaw);
            }
            case SIT -> {
                her.setStance(Doing.Stance.SIT);
                her.meals().atRest(null);
                face(j.yaw());
            }
            case LIE -> {
                her.setStance(Doing.Stance.LIE);
                lying = true;
                face(j.yaw());
            }
        }
    }

    /** Up from sitting or lying. */
    private void getUp() {
        if (lying) her.act("act_get_up", 20);
        lying = false;
        her.setStance(Doing.Stance.STAND);
    }

    // --- lying down in a bed

    /**
     * To the bed she was sent to (its head at the job's anchor), walking, her gun down; there (within {@link #BED_NEAR} of
     * either half), she lies down in it, awake: on a surgery bed by apoc-medical's way (lib 1.32.0
     * {@code MedicalApi#lieOnSurgeryBed}), in an ordinary bed as one sleeps in it. Then her player's order is done. With no
     * way there, after a few tries the brain hears she cannot get there; somebody else in it, the brain sees it.
     */
    private void bed(Job j, long now) {
        dev.apoc.companion.squad.Beds.Bed bed = dev.apoc.companion.squad.Beds.at(her.level(), BlockPos.containing(j.anchor()));
        her.setGun(Doing.Gun.LOWERED);
        if (bed == null || bed.taken()) {
            her.getNavigation().stop();
            return;
        }
        if (her.stance() != Doing.Stance.STAND) her.setStance(Doing.Stance.STAND);
        if (bed.reach(her.position()) > BED_NEAR || Math.abs(her.getY() - bed.head().getY()) > 1.2) {
            BlockPos half = flat(her.position(), Vec3.atBottomCenterOf(bed.foot())) < flat(her.position(), Vec3.atBottomCenterOf(bed.head())) ? bed.foot() : bed.head();
            toBed(j, half, now);
            return;
        }
        her.getNavigation().stop();
        // Only on her player's order still standing (not a job left over from before she last lay down).
        if (!(her.getOwner() instanceof ServerPlayer owner) || dev.apoc.companion.squad.Squads.orders(owner).bed(her.getUUID()) == null) return;
        if (!dev.apoc.companion.squad.Beds.operational(owner, bed)) {
            dev.apoc.companion.squad.Squads.orders(owner).bedDone(her.getUUID());
            return;
        }
        boolean lies = bed.surgery() ? MedicalApi.get().lieOnSurgeryBed(her, bed.head()) : sleep(bed);
        if (lies) dev.apoc.companion.squad.Squads.orders(owner).bedDone(her.getUUID());
    }

    /** In the ordinary bed {@code bed}, as one sleeps in it (its head, the bed taken). Whether she lies there. */
    private boolean sleep(dev.apoc.companion.squad.Beds.Bed bed) {
        if (bed.taken() || her.isPassenger()) return false;
        her.setDeltaMovement(Vec3.ZERO);
        her.startSleeping(bed.head());
        return her.isSleeping();
    }

    /** On her way to {@code half} of the bed: a way to beside it now and then; with none, after a few tries she cannot get there. */
    private void toBed(Job j, BlockPos half, long now) {
        if (now < retryAt || !her.onGround() && !her.isInWater()) return;
        var nav = her.getNavigation();
        if (!nav.isDone() && now - pathAt < REPICK) return;
        pathAt = now;
        Path path = nav.createPath(half, 1);
        if (path == null || !path.canReach() && (path.getEndNode() == null || path.getEndNode().distanceTo(half) > BED_NEAR + 0.5F)) {
            retryAt = now + NO_PATH / 4;
            if (++fails >= TRIES) {
                SquadBrains.unreachable(her, j);
                fails = 0;
            }
            if (path == null) return;
        } else {
            fails = 0;
        }
        nav.moveTo(path, JOG);
    }

    // --- her jammed gun

    /** Out of a fight, her gun jammed: she stops where she stands, her gun to hand, facing her way, and clears it ({@link Unjamming}). */
    private void clear(Job j, long now) {
        her.getNavigation().stop();
        her.setGun(Doing.Gun.HOLD);
        face(j.yaw());
        unjamming.tick(now);
    }

    // --- helping someone up

    private void helpUp(Job j, long now) {
        Entity e = j.about() == null ? null : ((net.minecraft.server.level.ServerLevel) her.level()).getEntity(j.about());
        if (!(e instanceof LivingEntity down) || !SquadBrain.down(down)) {
            her.getNavigation().stop();
            return;
        }
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.LOWERED);
        her.getLookControl().setLookAt(down, 30, 30);
        if (her.distanceTo(down) > HELP_NEAR) {
            SquadBrain brain = SquadBrains.of(her);
            if (brain != null && brain.fighting() && her.awareness().suppression() >= Fight.PINNED) {
                // Too much fire to get to them: she stays down and says so (the brain may send smoke, or another).
                her.getNavigation().stop();
                her.setStance(Doing.Stance.CROUCH);
                her.say(dev.apoc.companion.Lines.CANT_REACH);
                return;
            }
            go(down.position(), RUN, now);
            return;
        }
        her.getNavigation().stop();
        if (MedicalApi.get().help(her, down)) {
            helpStuck = 0;
            if (!helping) {
                her.act("act_revive", 100);
                helping = true;
            }
        } else if (++helpStuck > HELP_STUCK) {
            SquadBrains.unreachable(her, j);
            helpStuck = 0;
        }
    }

    // --- her gun and head

    /**
     * Her gun ready when the squad knows of an enemy, her player aims, or her job is to watch (a hold, a door, a ring, the
     * watch at rest); down otherwise, and always when a friend stands before her (it never sweeps one of them).
     */
    private void gun(Job j, @Nullable SquadBrain.Assignment a, @Nullable SquadBrain brain, @Nullable Leader leader) {
        boolean ready = brain != null && brain.board().anyKnown() || leader != null && leader.aiming()
                || switch (j.kind()) {
                    case HOLD, RETREAT, STACK, DOOR, COVER, ENTER -> true;
                    case FORMATION -> j.halt() == Halt.RING || j.halt() == Halt.REST && a != null && a.rest() == SquadBrain.Rest.WATCH;
                    default -> false;
                };
        if (her.stance() == Doing.Stance.SIT || her.stance() == Doing.Stance.LIE || brain != null && friendBefore(brain)) ready = false;
        her.setGun(ready ? Doing.Gun.HOLD : Doing.Gun.LOWERED);
    }

    /** Whether a squad player stands close before her: within {@link #FRIEND_NEAR} along where she faces, and near that line. */
    private boolean friendBefore(SquadBrain brain) {
        Vec3 facing = Formation.travel(her.yBodyRot);
        for (ServerPlayer p : brain.players()) {
            Vec3 to = p.position().subtract(her.position());
            to = new Vec3(to.x, 0, to.z);
            double along = to.dot(facing);
            if (along > 0 && along < FRIEND_NEAR && to.subtract(facing.scale(along)).length() < FRIEND_WIDE) return true;
        }
        return false;
    }

    /** Turns her, body and head, toward {@code yaw}. */
    private void face(float yaw) {
        float body = Mth.approachDegrees(her.getYRot(), yaw, 12);
        her.setYRot(body);
        her.yBodyRot = body;
        look(yaw, 0);
    }

    private void look(float yaw, float pitch) {
        Vec3 eye = her.getEyePosition(), way = Formation.travel(yaw);
        her.getLookControl().setLookAt(eye.x + way.x * 8, eye.y + pitch, eye.z + way.z * 8, 20, 30);
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** Whom she is putting medicine on now (herself, perhaps); null for no one. For tests. */
    public @Nullable LivingEntity treating() {
        return care.treating();
    }

    /** Where she means to stand; null before she has picked. For tests and her screen. */
    public @Nullable BlockPos spot() {
        return spot;
    }

    /** Where she is going now: out of a line of fire, else her spot. For tests' traces. */
    public @Nullable BlockPos target() {
        return escape != null ? escape : spot;
    }

    /** Why she last picked where to go, in a few words. For tests' traces. */
    public String why() {
        return why;
    }

    /** What her body is about, in a line, for tests' messages. */
    public String describe() {
        Job j = job();
        return j.kind() + " " + j.key() + " halt " + j.halt() + " at " + her.blockPosition() + " spot " + spot + " there since " + arrivedAt + " stance "
                + her.stance() + " escape " + escape + " fails " + fails + " retry " + retryAt + " nav done " + her.getNavigation().isDone();
    }
}
