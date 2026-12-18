package dev.apoc.companion.follow;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Duty;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * A companion keeps near her owner (a stand-in until the squad's brain places her): she lets him get {@value #KEEP_UP}
 * blocks off before she goes after him, at his pace, and stops {@value #STOP} blocks from him; past {@value #CATCH_UP}
 * she runs to catch up, whatever else she was doing. She never teleports: where she cannot walk to him she waits and
 * tries again. Not while he is in another world, offline, or a spectator.
 */
public final class FollowOwnerGoal extends Goal {
    /** How far off he may get before she follows (blocks): as one of her goals, keeping up; as another, catching up. */
    public static final double KEEP_UP = 6, CATCH_UP = 12;
    /** How near him she stops (blocks). */
    static final double STOP = 3;
    /** Her speeds (times her own): walking, as fast as he walks, and running (faster than he sprints). */
    static final double WALK = 1.1, JOG = 1.5, RUN = 1.9;
    /** His pace (blocks a tick) past which she jogs, and runs. */
    static final double HE_WALKS = 0.13, HE_RUNS = 0.25;
    /** Ticks between new paths; before trying again where there was none. */
    static final int REPATH = 10, NO_PATH = 20;

    private final CompanionEntity her;
    private final double start;
    private @Nullable LivingEntity owner;
    private int repath;
    private long retryAt;
    private float waterCost;

    /** @param start how far off he may get before this one starts ({@link #KEEP_UP} or {@link #CATCH_UP}) */
    public FollowOwnerGoal(CompanionEntity her, double start) {
        this.her = her;
        this.start = start;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        LivingEntity o = followed();
        if (o == null || her.distanceToSqr(o) <= start * start || her.level().getGameTime() < retryAt) return false;
        owner = o;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return owner != null && owner == followed() && her.distanceToSqr(owner) > STOP * STOP && !her.getNavigation().isDone();
    }

    @Override
    public void start() {
        repath = 0;
        waterCost = her.getPathfindingMalus(PathType.WATER);
        her.setPathfindingMalus(PathType.WATER, 0);
        moveOn();
    }

    @Override
    public void stop() {
        owner = null;
        her.getNavigation().stop();
        her.setPathfindingMalus(PathType.WATER, waterCost);
    }

    @Override
    public void tick() {
        if (--repath <= 0) moveOn();
    }

    private void moveOn() {
        repath = adjustedTickDelay(REPATH);
        if (owner == null) return;
        if (!her.getNavigation().moveTo(owner, speed(owner))) retryAt = her.level().getGameTime() + NO_PATH;
    }

    /** How fast she goes after him: running when far, else at his pace. */
    private double speed(LivingEntity o) {
        if (her.distanceToSqr(o) > CATCH_UP * CATCH_UP) return RUN;
        double pace = Math.hypot(o.getX() - o.xo, o.getZ() - o.zo);
        return pace > HE_RUNS ? RUN : pace > HE_WALKS ? JOG : WALK;
    }

    /** Her owner, if she is to follow him: hers, on duty (off duty she keeps where she is), up, here, in her world. */
    private @Nullable LivingEntity followed() {
        if (her.downed() || her.keepsShop() || !Duty.on(her)) return null;
        LivingEntity o = her.getOwner();
        if (o == null || !o.isAlive() || o.level() != her.level() || o instanceof Player p && p.isSpectator()) return null;
        return o;
    }
}
