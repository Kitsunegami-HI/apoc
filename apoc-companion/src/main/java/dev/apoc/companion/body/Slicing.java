package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Indoors;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Slicing the pie at a doorway (the squad AI plan, 七: 切角), a {@link Job.Kind#PIE}: from the steps the brain laid out
 * before it on her side ({@link Indoors.Pie}), she works round toward its line, at each crouched, leaning toward it and
 * looking along her own line through its middle, so that what is past it sees only a slice of her at a time and she sees
 * the room a slice at a time; then on through, to her place in the formation (the job's anchor). A step she cannot get
 * to she gives up after a few tries.
 */
final class Slicing {
    /** How long she looks from each step (ticks). */
    static final int LOOK = 10;
    /** Within this of a step she is on it (blocks); her pace between steps (times her own speed), a careful walk. */
    static final double THERE = 0.5, PACE = 1.1;
    /** Tries at a way to a step before she gives it up; ticks between tries; the longest she spends getting to one. */
    static final int TRIES = 3, RETRY = 10, STEP_MOST = 60;

    private final CompanionEntity her;
    private @Nullable String key;
    private int step, fails;
    private long lookSince = Long.MIN_VALUE / 2, pathAt = Long.MIN_VALUE / 2, stepSince = Long.MIN_VALUE / 2;
    private boolean active;

    Slicing(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        active = true;
        SquadBrain brain = SquadBrains.of(her);
        Indoors.Pie pie = brain == null ? null : brain.pie(her);
        if (!j.key().equals(key)) {
            key = j.key();
            step = 0;
            fails = 0;
            lookSince = Long.MIN_VALUE / 2;
            stepSince = now;
        }
        if (pie != null && step < pie.steps().size()) {
            Vec3 at = pie.steps().get(step);
            if (Math.hypot(her.getX() - at.x, her.getZ() - at.z) > THERE) {
                her.setLean(Doing.Lean.NONE);
                her.setStance(Doing.Stance.STAND);
                her.setGun(Doing.Gun.HOLD);
                if (!go(at, now) || now - stepSince > STEP_MOST) next(now);
                return;
            }
            her.getNavigation().stop();
            her.setStance(Doing.Stance.CROUCH);
            // Along her own line through the doorway's middle; leaning toward that line.
            Vec3 through = pie.door().subtract(at).multiply(1, 0, 1);
            Vec3 look = through.lengthSqr() < 1e-6 ? Formation.travel(j.yaw()) : through.normalize();
            // The doorway's own line (through its middle, the way through it) is to one side of her: she leans that way.
            Vec3 off = her.position().subtract(pie.door()).multiply(1, 0, 1);
            Vec3 toLine = pie.way().scale(off.dot(pie.way())).subtract(off);
            her.setLean(Formation.right(look).dot(toLine) >= 0 ? Doing.Lean.RIGHT : Doing.Lean.LEFT);
            her.setGun(Doing.Gun.AIM);
            face(pie.door().add(look.scale(4)).add(0, 1, 0));
            if (lookSince == Long.MIN_VALUE / 2) lookSince = now;
            if (now - lookSince >= LOOK) next(now);
            return;
        }
        // Through, on to her place.
        her.setLean(Doing.Lean.NONE);
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.HOLD);
        go(j.anchor(), now);
    }

    private void next(long now) {
        step++;
        fails = 0;
        lookSince = Long.MIN_VALUE / 2;
        stepSince = now;
    }

    /** No longer slicing: her lean back. */
    void stop() {
        if (!active) return;
        active = false;
        key = null;
        her.setLean(Doing.Lean.NONE);
    }

    /**
     * On her way to {@code to}: a way there now and then; in its block already, the rest of it straight. Whether she may
     * still get there (false after {@link #TRIES} tries with no way, or a way ending short).
     */
    private boolean go(Vec3 to, long now) {
        var nav = her.getNavigation();
        if (her.blockPosition().equals(BlockPos.containing(to))) {
            nav.stop();
            her.getMoveControl().setWantedPosition(to.x, to.y, to.z, PACE);
            return true;
        }
        if (nav.isDone() && now - pathAt >= RETRY) {
            pathAt = now;
            var path = nav.createPath(to.x, to.y, to.z, 0);
            if (path == null || !path.canReach()) fails++;
            if (path != null) nav.moveTo(path, PACE);
        } else if (!nav.isDone()) {
            nav.setSpeedModifier(PACE);
        }
        return fails < TRIES;
    }

    private void face(Vec3 at) {
        float want = (float) (Mth.atan2(-(at.x - her.getX()), at.z - her.getZ()) * Mth.RAD_TO_DEG);
        float body = Mth.approachDegrees(her.getYRot(), want, 20);
        her.setYRot(body);
        her.yBodyRot = body;
        her.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
    }
}
