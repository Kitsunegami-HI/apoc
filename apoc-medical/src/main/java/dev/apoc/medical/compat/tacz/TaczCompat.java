package dev.apoc.medical.compat.tacz;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunFireSelectEvent;
import com.tacz.guns.api.event.common.GunMeleeEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import dev.apoc.medical.damage.Gunfire;
import dev.apoc.medical.downed.Downed;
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

    /** Reloading, the gun's melee and switching its fire mode: nobody does these who is down, in the coma or fainted. */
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
        return shooter instanceof Player player && Gunfire.refused(player);
    }

    /** Down (the coma is a way of being down) or out cold, either side. */
    private static boolean down(LivingEntity shooter) {
        return shooter instanceof Player player && (Downed.is(player) || Downed.out(player));
    }
}
