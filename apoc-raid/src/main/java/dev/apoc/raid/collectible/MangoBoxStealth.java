package dev.apoc.raid.collectible;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.noise.Gunshots;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Full-body stealth behavior for the 2-block-tall Ripe Mango Cardboard Box: while worn on {@link EquipmentSlot#HEAD},
 * treats the wearer like a player under an Invisibility Potion against vanilla mobs, infected, and bandits, and
 * immediately pops the box off if the wearer attacks or fires a weapon.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class MangoBoxStealth {
    private static final int BOX_INVIS_TICKS = 15;
    private static final double INVIS_VISIBILITY = 0.07;

    private MangoBoxStealth() {}

    public static boolean wearing(LivingEntity entity) {
        return entity != null && entity.getItemBySlot(EquipmentSlot.HEAD).is(Collectibles.RIPE_MANGO_BOX_ITEM.get());
    }

    /** Immediately removes the cardboard disguise when the wearer attacks, returning the box to inventory or ground. */
    public static boolean expose(Player player) {
        if (!wearing(player) || !(player.level() instanceof ServerLevel level)) return false;
        ItemStack box = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        MobEffectInstance invis = player.getEffect(MobEffects.INVISIBILITY);
        if (invis != null && invis.getDuration() <= BOX_INVIS_TICKS + 5) {
            player.removeEffect(MobEffects.INVISIBILITY);
        }
        if (!player.getAbilities().instabuild && !player.getInventory().add(box)) {
            player.drop(box, false);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.9f, 1.85f);
        level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8f, 0.9f);
        NoiseEvent.post(level, player.position(), 10.0f, ApocRaid.id("mango_box_exposed"), player);
        if (player instanceof ServerPlayer server) {
            server.displayClientMessage(Component.translatable("apoc_raid.mango_box.exposed"), true);
        }
        return true;
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !player.isAlive()) return;
        if (wearing(player)) {
            MobEffectInstance current = player.getEffect(MobEffects.INVISIBILITY);
            if (current == null || current.getDuration() <= 10) {
                player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, BOX_INVIS_TICKS, 0, true, false, false));
            }
        }
    }

    @SubscribeEvent
    static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (!wearing(event.getEntity())) return;
        double current = event.getVisibilityModifier();
        if (current > 0.001) {
            event.modifyVisibility(INVIS_VISIBILITY / current);
        } else {
            event.modifyVisibility(INVIS_VISIBILITY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onTargetChange(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (!(event.getNewAboutToBeSetTarget() instanceof Player player)) return;
        if (!wearing(player) || mob.getLastHurtByMob() == player) return;
        double follow = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        double allowed = Math.max(2.5, follow * player.getVisibilityPercent(mob));
        if (mob.distanceToSqr(player) > allowed * allowed) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    static void onAttackEntity(AttackEntityEvent event) {
        expose(event.getEntity());
    }

    @SubscribeEvent
    static void onDealDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof Player attacker && attacker != event.getEntity()) {
            expose(attacker);
        }
    }

    @SubscribeEvent
    static void onGunshot(NoiseEvent event) {
        if (event.kind().equals(Gunshots.GUNSHOT) && event.source() instanceof Player shooter) {
            expose(shooter);
        }
    }
}
