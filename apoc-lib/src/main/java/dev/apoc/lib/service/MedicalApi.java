package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * Injuries, doses and the downed state. Provided by apoc-medical. Without it there are no injuries or doses: a call
 * applies the vanilla effect the caller wrote as its fallback, if any, and nobody is ever downed.
 */
public interface MedicalApi {
    /** Down and waiting for rescue: not dead, no corpse yet. */
    boolean isDowned(LivingEntity entity);

    /**
     * Adds an injury.
     *
     * @param injury   which (an id apoc-medical knows, such as a bleed or a fracture)
     * @param severity how bad, 0–1
     * @param fallback what to apply instead when apoc-medical is not installed; null for nothing
     */
    void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback);

    /**
     * Adds to a dose the body keeps count of (miasma, radiation-like exposure, a drug).
     *
     * @param fallback what to apply instead when apoc-medical is not installed; null for nothing
     */
    void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback);

    MedicalApi ABSENT = new MedicalApi() {
        @Override
        public boolean isDowned(LivingEntity entity) {
            return false;
        }

        @Override
        public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {
            if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
        }

        @Override
        public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {
            if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
        }
    };
    ServiceKey<MedicalApi> KEY = new ServiceKey<>(ApocLib.id("medical"), MedicalApi.class, ABSENT);

    static MedicalApi get() {
        return ApocServices.get(KEY);
    }
}
