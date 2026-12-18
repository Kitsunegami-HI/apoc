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
 * threatens or a friend is before her, ready otherwise. She never teleports: with no way there she waits and tries again,
 * and tells the brain if she cannot get there at all. Out of an aiming player's line of fire she moves at once.
 */
public final class Body {
    /** Within this of her spot's middle she is there (blocks); within this, when her way there has ended. */
    static final double ARRIVE = 0.6, NEAR_ENOUGH = 1.25;
    /** Further than this from her spot she runs, whatever else (blocks). */
    static final double CATCH_UP = 12;
    /** Her speeds (times her own). */
    static final double CREEP = 0.8, WALK = 1.1, JOG = 1.5, RUN = 1.9;
    /** Her player's pace (blocks a tick) past which she jogs, and runs. */
    static final double HE_WALKS = 0.13, HE_RUNS = 0.25;
    /** Ticks between new spots and new paths; between tries where there was no way; tries before she gives up on it. */
    static final int REPICK = 10, NO_PATH = 20, TRIES = 3;
    /** How near someone down she must be to help them up (blocks), and how long it may not count before she gives up (ticks). */
    static final double HELP_NEAR = 2.2;
    static final int HELP_STUCK = 40;
    /** A friend this near before her muzzle, and this near its line (blocks), has her lower her gun. */
    static final double FRIEND_NEAR = 4, FRIEND_WIDE = 0.8;

    private final CompanionEntity her;
    private final Fight fight;
    private final Care care;
    private final Breaching breaching;
    private final Slicing slicing;
    private @Nullable Job job;
    private @Nullable BlockPos spot, escape, pathedTo;
    private @Nullable Vec3 pickedFor;
    private long escapeAt = Long.MIN_VALUE / 2;
    private long pickedAt = Long.MIN_VALUE / 2, retryAt, arrivedAt = -1, pathAt = Long.MIN_VALUE / 2;
    private int fails, helpStuck;
    private boolean helping, lying;
    private long nextGear, nextLook, lookBackUntil;
    private float idleYaw;
    private float waterCost;
    private boolean waterFree;

    public Body(CompanionEntity her) {
        this.her = her;
        this.fight = new Fight(her);
        this.care = new Care(her);
        this.breaching = new Breaching(her);
        this.slicing = new Slicing(her);
    }

    /** Her body in a fight: at the fighting jobs ({@link Job.Kind#fighting}). */
    public Fight fight() {
        return fight;
    }

    /** Her job now, as the brain has it (or staying where she is). */
    public Job job() {
        return SquadBrains.job(her);
    }

    /**
     * Whether her job wants her to drop the rest: an order to be somewhere or someone to help up she has not got to, far
     * behind her place, or standing in the line of fire of a squad player who aims.
     */
    public boolean urgent() {
        Job j = job();
        if (j.kind() == Job.Kind.STAY || j.kind().fighting()) return false;
        if (j.kind() == Job.Kind.HELP_UP || j.kind() == Job.Kind.TREAT || j.kind() == Job.Kind.BREACH || j.kind() == Job.Kind.PIE) return true;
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
        her.getNavigation().stop();
        care.cancel();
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
        // Smoke the brain asked her for (to cover a rescue), if she has it and the rule lets her.
        if (brain != null) Throws.askedSmoke(her, brain, now);
        if (j.kind() == Job.Kind.HELP_UP) {
            helpUp(j, now);
            return;
        }
        if (j.kind() == Job.Kind.TREAT) {
            care.tick(j, now);
            return;
        }
        care.cancel();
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
        slicing.stop();
        boolean resting = j.kind() == Job.Kind.FORMATION && j.halt() == Halt.REST && a != null && a.rest() != SquadBrain.Rest.WATCH;
        if (!resting && (lying || her.stance() == Doing.Stance.SIT)) getUp();

        // Out of a player's line of fire first, the nearest way out: at once, running, if he aims.
        ServerPlayer inLine = brain == null ? null : Spots.inLineOfFire(her, brain, false);
        boolean aimedAt = inLine != null && Aiming.aiming(inLine);
        if (inLine != null) {
            if (escape == null || now - escapeAt >= REPICK) {
                escape = Spots.pick(her, brain, her.position(), 3.5, false, j.yaw(), false);
                escapeAt = now;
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
        boolean bad = spot != null && brain != null && !Spots.clear(her, brain, Vec3.atBottomCenterOf(spot), tight(j) ? Spots.TIGHT : Spots.APART);
        boolean moved = pickedFor == null || flat(pickedFor, j.anchor()) > 1.0;
        // In a stack, off her very place (it was taken a moment), she looks again now and then.
        boolean offPlace = tight(j) && spot != null && !spot.equals(BlockPos.containing(j.anchor())) && now - pickedAt >= REPICK * 2;
        if (spot == null || bad || offPlace || aimedAt && arrivedAt >= 0 || moved && now - pickedAt >= REPICK || arrivedAt < 0 && now - pickedAt >= REPICK * 4) pick(j, brain, now);

        Vec3 to = Vec3.atBottomCenterOf(spot);
        double d = flat(her.position(), to);
        // There: close to her spot's middle, or as close as her way there brought her.
        boolean there = Math.abs(her.getY() - to.y) <= 1.2 && (d <= ARRIVE || her.getNavigation().isDone() && spot.equals(pathedTo) && d <= NEAR_ENOUGH);
        if (!there) {
            arrivedAt = -1;
            boolean hurry = aimedAt || j.urgent() || d > CATCH_UP;
            go(to, hurry ? RUN : j.halt() != Halt.MOVING && d > 2 ? JOG : pace(leader, d), now);
            her.setStance(leader != null && leader.sneaking() && !hurry ? Doing.Stance.CROUCH : Doing.Stance.STAND);
            lookOnTheWay(j, now);
        } else {
            her.getNavigation().stop();
            if (arrivedAt < 0) arrivedAt = now;
            stand(j, a, leader, now);
        }
        gun(j, a, brain, leader);
    }

    // --- getting there

    private void pick(Job j, @Nullable SquadBrain brain, long now) {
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
            case STACK -> radius = 0.5;
            case ENTER -> radius = 0.6;
            case DOOR -> {
                radius = 1.5;
                view = true;
            }
            case RETREAT -> radius = 2.5;
            default -> radius = 1.5;
        }
        // Shoulder to shoulder in a stack and going in, and never in a doorway's funnel there.
        boolean tight = tight(j);
        double apart = tight ? Spots.TIGHT : Spots.APART;
        BlockPos found = Spots.pick(her, brain, j.anchor(), radius, high, j.yaw(), view, apart, tight);
        if (found == null) found = Spots.pick(her, brain, j.anchor(), radius + (tight ? 1 : 2), high, j.yaw(), view, apart, tight);
        if (found == null) found = her.blockPosition();
        if (!found.equals(spot)) pathAt = Long.MIN_VALUE / 2;
        spot = found;
        pickedFor = j.anchor();
        pickedAt = now;
        if (brain != null) brain.board().claim(her.getUUID(), Vec3.atBottomCenterOf(found));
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
                retryAt = now + (job != null && job.urgent() ? NO_PATH / 4 : NO_PATH);
                if (++fails >= TRIES && job != null) {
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
    }

    /** Whether her job keeps her shoulder to shoulder with the others and out of doorways' funnels: a stack, going in. */
    private static boolean tight(Job j) {
        return j.kind() == Job.Kind.STACK || j.kind() == Job.Kind.ENTER;
    }

    /** How fast she goes to her spot: at her player's pace (creeping as he sneaks), jogging when well off it. */
    private static double pace(@Nullable Leader leader, double d) {
        if (leader != null) {
            if (leader.sneaking()) return CREEP;
            if (leader.sprinting() || leader.paceNow() > HE_RUNS) return RUN;
            if (leader.paceNow() > HE_WALKS) return JOG;
        }
        return d > 6 ? JOG : WALK;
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

    /** What her body is about, in a line, for tests' messages. */
    public String describe() {
        Job j = job();
        return j.kind() + " " + j.key() + " halt " + j.halt() + " at " + her.blockPosition() + " spot " + spot + " there since " + arrivedAt + " stance "
                + her.stance() + " escape " + escape + " fails " + fails + " retry " + retryAt + " nav done " + her.getNavigation().isDone();
    }
}
