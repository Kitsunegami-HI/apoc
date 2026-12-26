package dev.apoc.mobs.ai;

import dev.apoc.mobs.entity.Infected;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Path;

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
        if (mob.level().getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_NEAR, e -> !e.isSpectator()) == null) return null;
        return target;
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
