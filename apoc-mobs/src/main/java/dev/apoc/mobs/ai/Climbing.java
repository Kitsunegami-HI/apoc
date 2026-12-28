package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** When the infected climb at all ({@link ClimbGoal}, {@link ScaleGoal}), and how often they may look for a way up. */
final class Climbing {
    /** With no player this near they do not climb, as they break nothing then (the lib's {@code HordeService}). */
    private static final double PLAYER_NEAR = 64;
    /** How many of them, on the whole server, may look round for a ladder in one tick. */
    private static final int LOOKS_A_TICK = 4;

    private static long tick = -1;
    private static int looks;

    private Climbing() {}

    /** Whom {@code mob} is after and cannot get at on foot, with a player near; null if there is nobody to climb for. */
    static @Nullable LivingEntity after(Infected mob) {
        LivingEntity target = mob.getTarget();
        if (!mob.canClimb() || target == null || !target.isAlive() || mob.canStrike(target)) return null;
        return playerNear(mob) ? target : null;
    }

    /** Where it would climb to: whom it is {@link #after}; one of the water goes up after what it hears, too. */
    static @Nullable Vec3 towards(Infected mob) {
        LivingEntity target = after(mob);
        if (target != null) return target.position();
        return mob instanceof WaterInfected && mob.getTarget() == null && mob.lead() != null && mob.canClimb() && playerNear(mob) ? mob.lead() : null;
    }

    private static boolean playerNear(Infected mob) {
        return mob.level().getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_NEAR, e -> !e.isSpectator()) != null;
    }

    /** Whether it has a way to its target on foot. */
    static boolean hasWay(Infected mob) {
        Path path = mob.getNavigation().getPath();
        return path != null && !path.isDone() && path.canReach();
    }

    /** Takes one of this tick's looks round, if any is left. */
    static boolean mayLook(ServerLevel level) {
        long now = level.getServer().getTickCount();
        if (now != tick) {
            tick = now;
            looks = 0;
        }
        return looks++ < LOOKS_A_TICK;
    }
}
