package dev.apoc.mobs.bandit.ai;

import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * About a fixed weapon (design doc, mobs: "六"): it goes to where its gunner stands and mans it. Whether there is a way
 * there (no longer than {@link dev.apoc.mobs.bandit.Gunnery#PATH}) is found out here, once it goes. On it, its
 * {@link dev.apoc.mobs.bandit.Gunnery} fires it; this goal is done.
 */
public class ManGoal extends Goal {
    /** It looks for a way there this often (ticks); within this (blocks) of where the gunner stands, it takes the weapon. */
    private static final int REPATH = 10;
    private static final double THERE = 1.5;
    /** Getting no nearer for this long (ticks), it gives the weapon up. */
    private static final int STUCK = 100;

    private final Bandit bandit;
    private int repath;
    private double nearest;
    private long nearerAt;
    private @Nullable BlockPos going;

    public ManGoal(Bandit bandit) {
        this.bandit = bandit;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return bandit.brain().intent() == Brain.Intent.MAN && bandit.gunnery().manned() == null && bandit.gunnery().post() != null;
    }

    @Override
    public void start() {
        going = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Vec3 post = bandit.gunnery().post();
        BlockPos chosen = bandit.gunnery().chosen();
        if (post == null || chosen == null) return;
        long now = bandit.level().getGameTime();
        if (!chosen.equals(going)) {
            // Another weapon (or the first): its own way, its own reckoning of getting nearer.
            going = chosen;
            nearest = Double.MAX_VALUE;
            nearerAt = now;
            repath = 0;
        }
        double far = bandit.position().distanceTo(post);
        if (far <= THERE) {
            bandit.gunnery().mount();
            return;
        }
        if (far < nearest - 0.25) {
            nearest = far;
            nearerAt = now;
        } else if (now - nearerAt > STUCK) {
            bandit.gunnery().giveUp(chosen);
            return;
        }
        if (--repath > 0) return;
        repath = REPATH;
        Path way = bandit.gunnery().way();
        if (way != null) bandit.getNavigation().moveTo(way, 1.1);
    }

    @Override
    public void stop() {
        bandit.getNavigation().stop();
        going = null;
    }
}
