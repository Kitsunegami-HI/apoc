package dev.apoc.gear;

import dev.apoc.lib.service.Skills;
import dev.apoc.lib.tag.ApocTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Skill with what one strikes with (lib 1.55.0 {@link Skills}): practised by the damage a player does an enemy with a weapon
 * in his hand; one who has it is ready for the next full blow sooner.
 */
@EventBusSubscriber(modid = ApocGear.MODID)
public final class Melee {
    static final ResourceLocation QUICKER = ApocGear.id("melee_skill");
    /** How often it is looked at how good he is at it, in ticks. */
    private static final int EVERY = 20;

    private Melee() {}

    @SubscribeEvent
    static void hit(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!source.is(ApocTags.DamageTypes.MELEE) || !(source.getEntity() instanceof Player player) || source.getDirectEntity() != player
                || !(event.getEntity() instanceof Enemy) || !weapon(player.getMainHandItem())) return;
        // No more than all the health it has, however much too hard it was hit.
        Skills.get().did(player, Skills.MELEE, Math.min(event.getNewDamage(), event.getEntity().getMaxHealth()));
    }

    /** Whether {@code stack} hits harder than a bare hand. */
    private static boolean weapon(ItemStack stack) {
        double[] more = {0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE)) more[0] += modifier.amount();
        });
        return more[0] > 0;
    }

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide() && event.getEntity().tickCount % EVERY == 0) ready(event.getEntity());
    }

    /** A blow charges in as much less time as {@code player} is good at it. */
    public static void ready(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed == null) return;
        double faster = 1 / Math.max(0.1, Skills.get().times(player, Skills.MELEE, Skills.CHARGE_TIME)) - 1;
        AttributeModifier was = speed.getModifier(QUICKER);
        if (faster == (was == null ? 0 : was.amount())) return;
        if (faster == 0) speed.removeModifier(QUICKER);
        else speed.addOrUpdateTransientModifier(new AttributeModifier(QUICKER, faster, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
