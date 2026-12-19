package dev.apoc.guns.wear;

import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.item.IGun;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.guns.armour.ArmourKitItem;
import dev.apoc.guns.armour.Armours;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.lib.service.GunWear;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;

/**
 * How worn guns (and armour, {@link Armours}) are: {@link ApocGuns#WEAR} on them. It is not vanilla's durability, so that nothing that mends that, or
 * makes one thing of two that are worn, gets at guns. Only players wear theirs, and have the worse of them.
 */
public final class Wears implements GunWear {
    public static Wear of(ItemStack gun) {
        return gun.getOrDefault(ApocGuns.WEAR, Wear.NEW);
    }

    /** Wears {@code stack} down by {@code share} of a new one. */
    public static void wearDown(ItemStack stack, double share) {
        set(stack, of(stack).less(share));
    }

    private static void set(ItemStack gun, Wear wear) {
        if (wear.equals(Wear.NEW)) gun.remove(ApocGuns.WEAR);
        else gun.set(ApocGuns.WEAR, wear);
    }

    /** How many times as wide it shoots for {@code shooter}. */
    public static double spread(ItemStack gun, LivingEntity shooter) {
        return shooter instanceof Player ? 1 + (GunsConfig.worstSpread() - 1) * of(gun).past(GunsConfig.spreadsBelow()) : 1;
    }

    /** How much of its damage it does for {@code shooter}. */
    public static double damage(ItemStack gun, LivingEntity shooter) {
        return shooter instanceof Player ? 1 - (1 - GunsConfig.worstDamage()) * of(gun).past(GunsConfig.spreadsBelow()) : 1;
    }

    /** How likely it is to jam at a shot. */
    public static double jams(ItemStack gun) {
        return GunsConfig.worstJams() * of(gun).past(GunsConfig.jamsBelow());
    }

    public static void listen() {
        Tacz.listen(EventPriority.NORMAL, GunFirePostEvent.class, event -> {
            if (!event.getLogicalSide().isServer() || !(event.getShooter() instanceof Player player) || player.hasInfiniteMaterials()) return;
            ItemStack gun = event.getGunItemStack();
            set(gun, of(gun).less(1.0 / Lasting.of(gun)));
            if (player.getRandom().nextDouble() < jams(gun)) Jams.jam(gun);
        });
        Jams.listen();
    }

    // --- for the other mods

    @Override
    public boolean wears(ItemStack stack) {
        return IGun.getIGunOrNull(stack) != null && Tacz.known() || Armours.wears(stack);
    }

    @Override
    public double left(ItemStack stack) {
        return of(stack).left();
    }

    @Override
    public double most(ItemStack stack) {
        return of(stack).most();
    }

    @Override
    public double repair(ItemStack stack, double amount, double loss) {
        if (!wears(stack)) return 0;
        Wear was = of(stack), is = was.repaired(amount, loss);
        set(stack, is);
        return is.left() - was.left();
    }

    @Override
    public void wearTo(ItemStack stack, double left) {
        if (wears(stack)) set(stack, of(stack).to(left));
    }

    /**
     * One not a player repairing {@code piece} with {@code with} (lib 1.33.0): as a player's use of it, at her own loss
     * ({@link Repairs#loss}). The repair kit held on armour ({@link ArmourKitItem#plan}); else what the data says it gives
     * back, pressed on it at once (none of the time a player takes), one of it spent whatever the piece had room for.
     */
    @Override
    public @Nullable Repair planRepair(LivingEntity by, ItemStack with, ItemStack piece) {
        if (with.isEmpty() || !wears(piece)) return null;
        double room = of(piece).toGive(Repairs.loss(by));
        if (room < 1e-9) return null;
        if (with.getItem() instanceof ArmourKitItem) return Armours.wears(piece) ? ArmourKitItem.plan(with, room) : null;
        double worth = Repairs.gives(with, piece);
        return worth > 0 ? new Repair(Math.min(worth, room), worth, 0) : null;
    }

    @Override
    public double repairWith(LivingEntity by, ItemStack with, ItemStack piece) {
        Repair plan = planRepair(by, with, piece);
        if (plan == null) return 0;
        double given = repair(piece, plan.gives(), Repairs.loss(by));
        if (given <= 0) return 0;
        if (with.getItem() instanceof ArmourKitItem) ArmourKitItem.spend(by, with, given);
        else with.shrink(1);
        return given;
    }
}
