package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Injuries, doses and the downed state. Provided by apoc-medical. Without it there are no injuries or doses: a call
 * applies the vanilla effect the caller wrote as its fallback, if any, and nobody is ever downed.
 */
public interface MedicalApi {
    /** Down and waiting for rescue: not dead, no corpse yet. */
    boolean isDowned(LivingEntity entity);

    /**
     * Out cold (lib 1.25.0): in a dying coma (down, the head at zero) or blacked out a while (from pain, say). One out
     * cold neither moves nor acts. False without apoc-medical.
     */
    default boolean isOut(LivingEntity entity) {
        return false;
    }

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

    /**
     * {@code rescuer}, not a player (a companion, say), helps {@code downed} up this tick, as a player holding the use key on
     * them does: call it each tick it keeps at it, near them and seeing them (lib 1.23.0).
     *
     * @return whether it counts: they are down or fainted, and it may help (up itself, near enough, seeing them)
     */
    default boolean help(LivingEntity rescuer, LivingEntity downed) {
        return false;
    }

    /**
     * A medical item's use by a non-player on itself (lib 1.23.0): how long it takes, in ticks, and how it is done
     * ({@code wrap}, {@code tighten}, {@code splint}, {@code pill}, {@code drink}, {@code eat}, {@code kit}, {@code inject}, {@code none}).
     */
    record Use(int ticks, String motion) {}

    /** Whether {@code user}, not a player, would use {@code drug} on itself now (there is something for it to treat), and how; null for no. */
    default @Nullable Use plan(LivingEntity user, ItemStack drug) {
        return null;
    }

    /**
     * {@code user}, not a player, uses {@code drug} on itself, as finishing the item's use does for a player (the caller
     * takes the time {@link #plan} gave). Whether it was used; the stack is not shrunk (the caller does that).
     */
    default boolean use(LivingEntity user, ItemStack drug) {
        return false;
    }

    /**
     * Whether {@code user}, not a player (a companion), would use {@code drug} on {@code patient} now, and how (lib 1.26.0):
     * {@code patient} a player or a non-player with a body, or {@code user} itself (as {@link #plan(LivingEntity, ItemStack)}).
     * Null for no: nothing on them for it to treat.
     */
    default @Nullable Use plan(LivingEntity user, LivingEntity patient, ItemStack drug) {
        return user == patient ? plan(user, drug) : null;
    }

    /**
     * {@code user}, not a player, uses {@code drug} on {@code patient} (lib 1.26.0), as a player using it on them from the
     * medical screen does once the use is done (the caller takes the time {@link #plan(LivingEntity, LivingEntity, ItemStack)}
     * gave): near them and seeing them. Whether it was used; the stack is not shrunk (the caller does that).
     */
    default boolean use(LivingEntity user, LivingEntity patient, ItemStack drug) {
        return user == patient && use(user, drug);
    }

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
