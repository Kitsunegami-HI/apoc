package dev.apoc.gear;

import dev.apoc.lib.service.Skills;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.tag.ApocTags;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Skill with what one strikes with (lib 1.55.0 {@link Skills}): practised by the damage a player does an enemy with a weapon
 * in his hand; one who has it is ready for the next full blow sooner.
 *
 * <p>And which weapons sweep ({@link #SWEEPING}), against a crowd: not swords alone, as in vanilla, and those beside whom one
 * strikes take a real share of the blow. Crouching, one strikes at one alone, whatever with.
 */
@EventBusSubscriber(modid = ApocGear.MODID)
public final class Melee {
    static final ResourceLocation QUICKER = ApocGear.id("melee_skill");
    /** How often it is looked at how good he is at it, in ticks. */
    private static final int EVERY = 20;
    /** What sweeps: swords, axes, shovels and the like, not what is thrust. Nothing that is not in it does, whatever its own mod says. */
    public static final TagKey<Item> SWEEPING = TagKey.create(Registries.ITEM, ApocGear.id("sweeping"));
    /** What share of the blow those take whom it sweeps along, of a weapon that has no {@code sweeping_damage_ratio} of its own; vanilla adds one to it. */
    private static final double SHARE = 0.5;
    /** The last blow a player struck this tick, and at what: of one that lies, that may be a piece of its body. The server strikes one after the other, all of each at once. */
    private static @Nullable Blow last;

    private record Blow(Player by, Entity at) {}

    private Melee() {}

    @SubscribeEvent
    static void hit(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!source.is(ApocTags.DamageTypes.MELEE) || !(source.getEntity() instanceof Player player) || source.getDirectEntity() != player
                || !(event.getEntity() instanceof Enemy) || !weapon(player.getMainHandItem())) return;
        // No more than all the health it has, however much too hard it was hit.
        Skills.get().did(player, Skills.MELEE, Math.min(event.getNewDamage(), event.getEntity().getMaxHealth()));
    }

    @SubscribeEvent
    static void share(ItemAttributeModifierEvent event) {
        if (!event.getItemStack().is(SWEEPING) || event.getModifiers().stream().anyMatch(e -> e.attribute().is(Attributes.SWEEPING_DAMAGE_RATIO))) return;
        event.addModifier(Attributes.SWEEPING_DAMAGE_RATIO, new AttributeModifier(ApocGear.id("sweeping"), SHARE, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
    }

    /** When vanilla's swords do: with a full blow, on the ground, neither sprinting nor faster than walking. But never crouching. */
    @SubscribeEvent
    static void sweeps(SweepAttackEvent event) {
        Player by = event.getEntity();
        boolean sweeps = by.getWeaponItem().is(SWEEPING) && !by.isShiftKeyDown() && by.getAttackStrengthScale(0.5F) > 0.9F && by.onGround()
                && !by.isSprinting() && by.walkDist - by.walkDistO < by.getSpeed();
        event.setSweeping(sweeps);
        if (!by.level().isClientSide()) last = new Blow(by, event.getTarget());
    }

    /** Of his own squad nobody is hurt by the sweep (the lead, 2026-12-27). That and no more: struck at, they are as anybody is. */
    @SubscribeEvent
    static void spares(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (last != null && source.getDirectEntity() == last.by && source.is(ApocTags.DamageTypes.MELEE) && event.getEntity() != last.at
                && SquadView.get().sameSquad(last.by, event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void done(ServerTickEvent.Post event) {
        last = null;
    }

    /** What the weapon throws whom it strikes back by, vanilla gives him alone, and not if it was a piece of him that was struck: here him too, and those swept along. */
    @SubscribeEvent
    static void shoved(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (last == null || source.getDirectEntity() != last.by || event.getEntity() == last.at || !source.is(ApocTags.DamageTypes.MELEE)) return;
        double by = last.by.getAttributeValue(Attributes.ATTACK_KNOCKBACK) / 2;
        float yaw = last.by.getYRot() * Mth.DEG_TO_RAD;
        if (by > 0) event.getEntity().knockback(by, Mth.sin(yaw), -Mth.cos(yaw));
    }

    /**
     * A quick weapon is charged again before the half-second is over in which vanilla lets a body be hurt no more: a full blow with
     * it would be lost. After one, the body can be hurt again as soon as the next is charged.
     */
    @SubscribeEvent
    static void again(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (!source.is(ApocTags.DamageTypes.MELEE) || !(source.getEntity() instanceof Player player) || source.getDirectEntity() != player || !weapon(player.getMainHandItem())) return;
        int charged = Mth.ceil(0.9F * player.getCurrentItemAttackStrengthDelay() - 0.5F);
        // Vanilla's 20 ticks, of which it is the first 10 that count.
        if (charged < 10) event.setInvulnerabilityTicks(Math.min(event.getContainer().getPostAttackInvulnerabilityTicks(), 10 + charged));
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
