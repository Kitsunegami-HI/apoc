package dev.apoc.mobs.npc;

import dev.apoc.fx.Smokes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Smoke hides what is in it and behind it (design doc, mobs: smoke): apoc-fx's synced clouds ({@link Smokes#clearance}),
 * worked out as they are drawn, so a mob sees through what a player would and no further. A smoke grenade, a CS gas
 * cloud through its thick middle; not their thin edges.
 */
public final class Smoke {
    /** Less of the light through than this, and what is beyond is not seen. */
    public static final float SEE_THROUGH = 0.3F;

    private Smoke() {}

    /** Whether one looking from {@code from} sees {@code to} through any smoke between (blocks are not looked at). */
    public static boolean through(ServerLevel level, Vec3 from, Vec3 to) {
        return Smokes.clearance(level, from, to) >= SEE_THROUGH;
    }

    /** Whether {@code mob} sees {@code e}: not blinded, nothing solid between (vanilla's sight), and no thick smoke. */
    public static boolean sees(Mob mob, LivingEntity e) {
        return !mob.hasEffect(MobEffects.BLINDNESS) && mob.getSensing().hasLineOfSight(e)
                && (!(mob.level() instanceof ServerLevel level) || through(level, mob.getEyePosition(), e.getEyePosition()));
    }
}
