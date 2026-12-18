package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Terrain;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Slicing the pie at a doorway (the squad AI plan, 七: 切角), a {@link Job.Kind#PIE}: from a few steps back on her side
 * of it, she works round toward its line in steps, at each crouched, leaning toward it and looking through, so that what
 * is past it sees only a slice of her at a time and she sees the room a slice at a time; then through.
 */
final class Slicing {
    /** How far back from the doorway she slices (blocks), at least; the angles off the wall she looks from, in turn (degrees). */
    static final double FAR = 2.5, NEAR = 1.5;
    static final double[] ANGLES = {25, 50, 75};
    /** How long she looks from each step (ticks). */
    static final int LOOK = 10;
    /** Within this of a step she is on it (blocks); her pace between steps (times her own speed), a careful walk. */
    static final double THERE = 0.5, PACE = 1.1;

    private final CompanionEntity her;
    private @Nullable String key;
    private final List<Vec3> steps = new ArrayList<>();
    private int step;
    private long lookSince = Long.MIN_VALUE / 2, pathAt = Long.MIN_VALUE / 2;
    private Doing.Lean lean = Doing.Lean.NONE;

    Slicing(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        Vec3 door = j.anchor(), way = Formation.travel(j.yaw()), across = Formation.right(way);
        if (!j.key().equals(key)) {
            key = j.key();
            step = 0;
            lookSince = Long.MIN_VALUE / 2;
            steps.clear();
            double side = Math.signum(across.dot(her.position().subtract(door)));
            if (side == 0) side = 1;
            lean = side > 0 ? Doing.Lean.LEFT : Doing.Lean.RIGHT;
            for (double angle : ANGLES) {
                double a = Math.toRadians(angle);
                for (double r = FAR; r >= NEAR; r -= 0.5) {
                    Vec3 p = door.subtract(way.scale(r * Math.sin(a))).add(across.scale(side * r * Math.cos(a)));
                    BlockPos cell = BlockPos.containing(p);
                    if (Terrain.standable(her, cell) && !Terrain.doorway(her.level(), cell)) {
                        steps.add(Vec3.atBottomCenterOf(cell));
                        break;
                    }
                }
            }
        }
        Vec3 through = door.add(way.scale(2));
        if (step < steps.size()) {
            Vec3 at = steps.get(step);
            if (Math.hypot(her.getX() - at.x, her.getZ() - at.z) > THERE) {
                her.setLean(Doing.Lean.NONE);
                her.setStance(Doing.Stance.STAND);
                her.setGun(Doing.Gun.HOLD);
                go(at, now);
                return;
            }
            her.getNavigation().stop();
            her.setStance(Doing.Stance.CROUCH);
            her.setLean(lean);
            her.setGun(Doing.Gun.AIM);
            face(door.add(way.scale(4)).add(0, 1, 0));
            if (lookSince == Long.MIN_VALUE / 2) lookSince = now;
            if (now - lookSince >= LOOK) {
                step++;
                lookSince = Long.MIN_VALUE / 2;
            }
            return;
        }
        her.setLean(Doing.Lean.NONE);
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.HOLD);
        go(through, now);
    }

    void stop() {
        key = null;
        her.setLean(Doing.Lean.NONE);
    }

    /** The steps she slices from (for tests). */
    List<Vec3> steps() {
        return List.copyOf(steps);
    }

    private void go(Vec3 to, long now) {
        var nav = her.getNavigation();
        if (nav.isDone() || now - pathAt >= Body.REPICK) {
            pathAt = now;
            nav.moveTo(nav.createPath(to.x, to.y, to.z, 0), PACE);
        }
    }

    private void face(Vec3 at) {
        float want = (float) (Mth.atan2(-(at.x - her.getX()), at.z - her.getZ()) * Mth.RAD_TO_DEG);
        float body = Mth.approachDegrees(her.getYRot(), want, 20);
        her.setYRot(body);
        her.yBodyRot = body;
        her.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
    }
}
