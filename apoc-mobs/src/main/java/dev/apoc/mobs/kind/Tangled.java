package dev.apoc.mobs.kind;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Weed round arms and legs, from the claws of a weeded one ({@link Strain}): slow on land and in the water. The game's slowness does nothing to a swimmer. */
public final class Tangled extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, ApocMobs.MODID);
    public static final DeferredHolder<MobEffect, Tangled> EFFECT = EFFECTS.register("tangled", Tangled::new);
    /** What it takes off one's pace, of all of it. */
    private static final double ON_LAND = 0.3, IN_WATER = 0.5;

    private Tangled() {
        super(MobEffectCategory.HARMFUL, 0x475222);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, ApocMobs.id("tangled"), -ON_LAND, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(NeoForgeMod.SWIM_SPEED, ApocMobs.id("tangled"), -IN_WATER, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
    }
}
