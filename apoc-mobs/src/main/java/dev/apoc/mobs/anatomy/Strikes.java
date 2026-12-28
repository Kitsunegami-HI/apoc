package dev.apoc.mobs.anatomy;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.PlayerSide;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.entity.Infected;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Blows struck by hand (design doc, mobs: the ambush). One has not noticed the player: a fully charged blow to his head does
 * him the weapon's {@link Weapon#ambush()} times its damage, and an infected's head counts as its core from any side
 * ({@link HitLocator}). It is the blow and no more: struck from a jump it is no harder, and struck at nine tenths of the
 * charge it is whole. Only who is struck at is ever ambushed, not those a sweep catches beside him.
 *
 * <p>And a blow that lands is heard, as far as the weapon says ({@link Weapon#noise()}); one that misses is not.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Strikes {
    /** What a landed blow is called, among the noises. */
    static final ResourceLocation BLOW = ApocMobs.id("blow");
    /** How charged a blow must be, as for the core ({@link Anatomy.Core#meleeCharge}). */
    private static final float CHARGED = 0.9F;

    /** A player's blow, from before its damage to the end of the tick: whom it is struck at, and how many times harder for an ambush (1: none). */
    private record Strike(Player by, Entity at, float ambush) {}

    /** The last struck this tick. The server strikes one after the other, all of each at once. */
    private static @Nullable Strike last;

    private Strikes() {}

    /** Asked of every blow a player strikes, critical or not, before any of its damage. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void struck(CriticalHitEvent event) {
        Player by = event.getEntity();
        if (by.level().isClientSide()) return;
        Entity at = event.getTarget() instanceof PartEntity<?> part ? part.getParent() : event.getTarget();
        last = new Strike(by, at, at instanceof LivingEntity target ? ambush(by, target) : 1);
        if (last.ambush > 1) event.setCriticalHit(false);
    }

    @SubscribeEvent
    static void done(ServerTickEvent.Post event) {
        last = null;
    }

    private static float ambush(Player by, LivingEntity at) {
        Weapon weapon = Weapon.of(by.getWeaponItem());
        return weapon != null && weapon.ambush() > 1 && by.getAttackStrengthScale(0.5F) >= CHARGED && unaware(at, by) && HitLocator.atHead(at, by) ? weapon.ambush() : 1;
    }

    /** Whether {@code target} has not noticed {@code by}: an infected asleep, or after nobody; a bandit who does not know of him. Nobody else is ever caught so. */
    static boolean unaware(LivingEntity target, LivingEntity by) {
        if (target instanceof Infected infected) return infected.isDormant() || infected.getTarget() == null;
        return target instanceof Bandit bandit && bandit.awareness().of(by) == null;
    }

    /** Whether the blow {@code by} is striking now is an ambush, and {@code target} the one struck at. */
    static boolean ambushes(LivingEntity by, LivingEntity target) {
        return last != null && last.ambush > 1 && last.by == by && last.at == target;
    }

    /** Whether {@code target} is only swept along by the blow {@code by} is striking now, at somebody else. */
    static boolean swept(LivingEntity by, LivingEntity target) {
        return last != null && last.by == by && last.at != target;
    }

    /** Before {@link AnatomyEvents}, which doubles it for the core. */
    @SubscribeEvent
    static void incoming(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (!source.is(HitLocator.MELEE) || !(source.getDirectEntity() instanceof Player by) || !ambushes(by, event.getEntity())) return;
        event.setAmount((event.getAmount() + uncharged(by, event.getEntity(), source)) * last.ambush);
    }

    /** What vanilla has taken off the blow for not being charged all the way. */
    private static float uncharged(Player by, LivingEntity at, DamageSource source) {
        float charge = by.getAttackStrengthScale(0.5F), damage = (float) by.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float enchanted = by.level() instanceof ServerLevel level ? EnchantmentHelper.modifyDamage(level, by.getWeaponItem(), at, source, damage) - damage : 0;
        return damage * 0.8F * (1 - charge * charge) + enchanted * (1 - charge);
    }

    /** Of the players' side, whose noises alone are noise ({@link NoiseEvent}); once for a blow, however many it sweeps along. */
    @SubscribeEvent
    static void landed(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        if (!(event.getNewDamage() > 0) || !source.is(HitLocator.MELEE) || !(source.getDirectEntity() instanceof LivingEntity by) || swept(by, target)
                || !PlayerSide.is(by) || !(target.level() instanceof ServerLevel level)) return;
        Weapon weapon = Weapon.of(by.getWeaponItem());
        if (weapon != null && weapon.noise() > 0) NoiseEvent.post(level, target.position(), weapon.noise(), BLOW, by);
    }
}
