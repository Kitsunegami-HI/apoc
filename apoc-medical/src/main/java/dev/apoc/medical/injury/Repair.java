package dev.apoc.medical.injury;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.damage.Reconciler;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.Potion;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A removable course of treatment. Wounds themselves remain on the medical body. */
public final class Repair extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, ApocMedical.MODID);
    private static final DeferredRegister<Potion> POTIONS = DeferredRegister.create(Registries.POTION, ApocMedical.MODID);
    public static final DeferredHolder<MobEffect, Repair> EFFECT = EFFECTS.register("repair", Repair::new);
    public static final DeferredHolder<Potion, Potion> POTION = POTIONS.register("repair",
            () -> new Potion("apoc_medical_repair", new MobEffectInstance(EFFECT, 600)));

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        POTIONS.register(bus);
    }

    private Repair() {
        super(MobEffectCategory.BENEFICIAL, 0x49c69b);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int remaining, int amplifier) {
        // End of each two-second interval, including the last tick. No immediate pulse on drinking again.
        return remaining % 40 == 1;
    }

    @Override
    public boolean applyEffectTick(LivingEntity patient, int amplifier) {
        if (patient.level().isClientSide || !patient.isAlive() || !Bodies.has(patient)) return true;
        Body body = Reconciler.settle(patient);
        if (body.dead() || body.downed()) return true;
        body.heal(.75f);
        easeWorst(body);
        Bodies.apply(patient, body);
        return true;
    }

    /** One wound per pulse across the whole body. A floor above zero leaves work for a dressing. */
    private static void easeWorst(Body body) {
        Part target = null;
        ResourceLocation id = null;
        Wound worst = null;
        float floor = 0;
        for (Part part : Part.ALL) {
            if (body.disabled(part) || body.severed(part) || part == Part.CHEST && body.lethal()) continue;
            for (var entry : body.wounds(part).entrySet()) {
                Wound wound = entry.getValue();
                if (wound.treated() || worst != null && wound.severity() <= worst.severity()) continue;
                Injury injury = Injuries.get(entry.getKey());
                if (injury == null || !Injuries.on(entry.getKey()) || wound.severity() <= injury.repairFloor()) continue;
                target = part;
                id = entry.getKey();
                worst = wound;
                floor = injury.repairFloor();
            }
        }
        if (worst == null) return;
        worst.ease(.125f, floor);
        if (worst.severity() == 0) body.removeWound(target, id);
    }
}
