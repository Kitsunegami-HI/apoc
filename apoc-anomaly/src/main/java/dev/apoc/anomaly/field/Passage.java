package dev.apoc.anomaly.field;

import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Somebody, or something thrown, taken from one place to another in the same level by a cloud. */
final class Passage {
    private Passage() {}

    /** Whether {@code e} goes where whoever carries them goes, and is not to be taken by itself: one on a player's shoulder. */
    static boolean carried(Entity e) {
        return e.getVehicle() instanceof Player;
    }

    /**
     * {@code e} is at {@code at} now (its feet), turned round by {@code turn} degrees, its way and its speed with it. It
     * gets off what it rides; whom it carries comes along.
     */
    static void take(ServerLevel level, Entity e, Vec3 at, float turn) {
        e.stopRiding();
        Vec3 from = e.position();
        float yaw = Mth.wrapDegrees(e.getYRot() + turn);
        Vec3 on = e.getDeltaMovement().yRot(-turn * Mth.DEG_TO_RAD);
        if (e instanceof ServerPlayer p) p.teleportTo(level, at.x, at.y, at.z, yaw, p.getXRot());
        else e.teleportTo(level, at.x, at.y, at.z, Set.of(), yaw, e.getXRot());
        e.setYHeadRot(yaw);
        if (e instanceof LivingEntity living) living.setYBodyRot(yaw);
        // A player's client stands still as it is put there, and goes on by its own keys.
        e.setDeltaMovement(on);
        e.resetFallDistance();
        // The way it was on was from where it was.
        if (e instanceof Mob mob) mob.getNavigation().stop();
        Shift.seen(e, at.subtract(from), turn);
    }
}
