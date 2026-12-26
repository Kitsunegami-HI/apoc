package dev.apoc.meme;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/** One uninterrupted soak. Never take away a different source of regeneration on exit. */
final class Soak {
    private MobEffectInstance regeneration;
    private long expires;
    private int elapsed;

    boolean tick(LivingEntity rider) {
        // Align healing with world ticks so jumping in and out cannot trigger extra pulses.
        // A mounted rider ticks just after the seat. Refresh at one tick left to avoid a gap.
        MobEffectInstance active = rider.getEffect(MobEffects.REGENERATION);
        if (active == null || active == regeneration && active.getDuration() == 1 && active.getAmplifier() == 0) {
            int duration = 50 + Math.floorMod(-rider.level().getGameTime(), 50);
            expires = rider.level().getGameTime() + duration;
            if (rider.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 0, true, false, true)))
                regeneration = rider.getEffect(MobEffects.REGENERATION);
        }
        return ++elapsed > 60;
    }

    void leave(LivingEntity rider) {
        // A stronger or longer potion can have updated the same instance in place.
        if (regeneration != null && rider.getEffect(MobEffects.REGENERATION) == regeneration
                && regeneration.getAmplifier() == 0 && regeneration.isAmbient() && !regeneration.isVisible()
                && !regeneration.isInfiniteDuration() && rider.level().getGameTime() + regeneration.getDuration() <= expires + 1) {
            rider.removeEffect(MobEffects.REGENERATION);
        }
        regeneration = null;
        elapsed = 0;
    }
}
