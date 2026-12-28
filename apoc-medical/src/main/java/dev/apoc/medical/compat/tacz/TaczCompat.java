package dev.apoc.medical.compat.tacz;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunFireSelectEvent;
import com.tacz.guns.api.event.common.GunMeleeEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import dev.apoc.medical.damage.Gunfire;
import dev.apoc.medical.downed.Carry;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Severed;
import java.util.List;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * TaCZ's guns (design: 第三方兼容表). Loaded only with TaCZ installed. What any gun's shot does, and where it hits, needs
 * none of TaCZ's classes: see {@link Gunfire}.
 *
 * <p>Its events are posted on both sides, so a shot refused here is not shown by the shooter's own client either.
 *
 * <p>Carrying someone on the shoulder ({@link Carry}), a player fires a pistol and nothing longer; with an arm off
 * ({@link Severed}), a pistol or a submachine gun (the lead, 2026-12-26); with no hand left, nothing.
 */
public final class TaczCompat {
    private TaczCompat() {}

    public static void register() {
        NeoForge.EVENT_BUS.register(TaczCompat.class);
    }

    /** A pull of the trigger. */
    @SubscribeEvent
    static void shoot(GunShootEvent event) {
        if (cannotFire(event.getShooter())) event.setCanceled(true);
    }

    /** Each round of it. */
    @SubscribeEvent
    static void fire(GunFireEvent event) {
        if (cannotFire(event.getShooter())) event.setCanceled(true);
    }

    /** Reloading, the gun's melee and switching its fire mode: nobody does these who is down, in the coma or fainted, or has no hand. */
    @SubscribeEvent
    static void reload(GunReloadEvent event) {
        if (down(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void melee(GunMeleeEvent event) {
        if (down(event.getShooter())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void fireSelect(GunFireSelectEvent event) {
        if (down(event.getShooter())) event.setCanceled(true);
    }

    /** A player's head is a part of the body like any other: TaCZ's own headshots would count it twice. */
    @SubscribeEvent
    static void hurt(EntityHurtByGunEvent.Pre event) {
        if (!(event.getHurtEntity() instanceof ServerPlayer)) return;
        event.setHeadshot(false);
        event.setHeadshotMultiplier(1);
    }

    private static boolean cannotFire(LivingEntity shooter) {
        return shooter instanceof Player player && (Gunfire.refused(player) || Severed.noHand(player) || tooLong(player, player.getMainHandItem()));
    }

    /** Whether the gun in {@code stack} takes more hands than {@code player} has: it is neither fired nor aimed. Either side. */
    static boolean tooLong(Player player, ItemStack stack) {
        return Carry.oneHanded(player) && !oneHanded(stack) || Severed.lostArms(player) > 0 && !type(stack, "pistol", "smg");
    }

    /**
     * Whether the gun in {@code stack} is fired with one hand: a pistol (TaCZ's {@code pistol} type). Carrying someone on
     * the shoulder ({@link Carry}), only such a one fires, and no other is aimed ({@link TaczClientCompat}).
     */
    public static boolean oneHanded(ItemStack stack) {
        return type(stack, "pistol");
    }

    /** Whether {@code stack} is one of TaCZ's guns. */
    public static boolean gun(ItemStack stack) {
        return IGun.getIGunOrNull(stack) != null;
    }

    /** Whether the gun in {@code stack} is of one of TaCZ's {@code types}; true of what is no gun. */
    private static boolean type(ItemStack stack, String... types) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return true;
        return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> List.of(types).contains(index.getType())).orElse(false);
    }

    /** Down (the coma is a way of being down) or out cold, or without a hand, either side. */
    private static boolean down(LivingEntity shooter) {
        return shooter instanceof Player player && (Downed.is(player) || Downed.out(player) || Severed.noHand(player));
    }
}
