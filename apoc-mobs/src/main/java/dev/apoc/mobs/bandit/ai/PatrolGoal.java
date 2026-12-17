package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The lead of a crew, with nothing to do, goes about where it keeps to: to a place somewhere in it, a stretch at a time (a
 * path finder finds no further than its follow range), and there it stops a while before it picks the next. The rest of
 * the crew follow it ({@link FollowGoal}).
 */
public class PatrolGoal extends Goal {
    /** How far a stretch goes; how near the place it is there (blocks); how long it stops there, at least and at most (ticks). */
    private static final int STRETCH = 24, THERE = 6, STOP_LEAST = 400, STOP_MOST = 1200;
    /** How far from where it is, at least, the next place is (blocks): further than it takes to be there. */
    private static final int AWAY = THERE + 2;
    /** How far from the middle of where it keeps to the places are, as shares of how far that reaches. */
    private static final double NEAREST = 0.3, FURTHEST = 0.85;
    /** How often it looks for the way on (ticks); how fast it goes. */
    private static final int REPATH = 40;
    private static final double SPEED = 0.8;

    private final Bandit bandit;
    private @Nullable Vec3 place;
    private long stopUntil;
    private int repath;
    /** Times running it has found no way on to its place: so many, and it gives that place up. */
    private int stuck;
    private static final int GIVE_UP = 5;

    public PatrolGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return bandit.brain().intent() == Brain.Intent.IDLE && bandit.hasRestriction() && bandit.isWithinRestriction() && Squad.crewLead(bandit) == bandit
                && bandit.level().getGameTime() >= stopUntil;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse() && place != null;
    }

    @Override
    public void start() {
        if (place == null) place = next();
        repath = 0;
        stuck = 0;
    }

    @Override
    public void tick() {
        if (place == null) return;
        if (bandit.position().distanceToSqr(place.x, bandit.getY(), place.z) < THERE * THERE) {
            // There: it stops a while, then picks the next.
            place = null;
            stopUntil = bandit.level().getGameTime() + Mth.randomBetweenInclusive(bandit.getRandom(), STOP_LEAST, STOP_MOST);
            bandit.getNavigation().stop();
            return;
        }
        if (--repath > 0 && !bandit.getNavigation().isDone()) return;
        repath = adjustedTickDelay(REPATH);
        // A stretch no longer than the way left (else it would aim past the place, where there may be no way at all).
        double left = Math.sqrt(bandit.position().distanceToSqr(place.x, bandit.getY(), place.z));
        Vec3 on = DefaultRandomPos.getPosTowards(bandit, (int) Math.max(THERE, Math.min(STRETCH, left + 2)), 7, place, Math.PI / 3);
        if (on == null || !bandit.getNavigation().moveTo(on.x, on.y, on.z, SPEED)) {
            if (++stuck >= GIVE_UP) { // no way there (on a roof, over water): somewhere else
                place = next();
                stuck = 0;
            }
            return;
        }
        stuck = 0;
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
    }

    /** A place somewhere in where it keeps to, on the ground, and not where it is (no nearer than {@link #AWAY} across). */
    private @Nullable Vec3 next() {
        BlockPos home = bandit.getRestrictCenter();
        double reach = bandit.getRestrictRadius();
        for (int i = 0; i < 16; i++) {
            double angle = bandit.getRandom().nextDouble() * Math.PI * 2, far = reach * Mth.lerp(bandit.getRandom().nextDouble(), NEAREST, FURTHEST);
            int x = home.getX() + (int) (Math.cos(angle) * far), z = home.getZ() + (int) (Math.sin(angle) * far);
            BlockPos ground = bandit.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, home.getY(), z));
            // Level with it: the ground may be higher there (a roof), and it is there once it is so near across.
            double dx = ground.getX() + 0.5 - bandit.getX(), dz = ground.getZ() + 0.5 - bandit.getZ();
            if (bandit.isWithinRestriction(ground) && dx * dx + dz * dz > AWAY * AWAY) return Vec3.atBottomCenterOf(ground);
        }
        return null;
    }

    /** For tests: where it is going, if anywhere. */
    public @Nullable Vec3 place() {
        return place;
    }
}
