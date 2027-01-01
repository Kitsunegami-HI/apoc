package dev.apoc.mobs.bandit.gun;

import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

/** Vanilla's crossbow: what bandits shoot with when there are no gun mods. */
final class Crossbow implements Firearm {
    private static final Firearm CROSSBOW = new Crossbow();
    /** As fast as a player's shoots (vanilla, blocks a tick). */
    private static final float SPEED = 3.15F;
    /** How far a bolt at that speed drops, as a share of how far it flies, for each block of that. */
    private static final double DROP = 0.0025;

    private Crossbow() {}

    static @Nullable Firearm of(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem ? CROSSBOW : null;
    }

    @Override
    public boolean loaded(Mob by) {
        return CrossbowItem.isCharged(by.getMainHandItem());
    }

    @Override
    public boolean fire(Mob by, Vec3 aim, double distance) {
        ItemStack crossbow = by.getMainHandItem();
        Arrow bolt = new Arrow(by.level(), by, new ItemStack(Items.ARROW), crossbow);
        bolt.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        bolt.shoot(aim.x, aim.y + distance * DROP, aim.z, SPEED, 0);
        by.level().addFreshEntity(bolt);
        by.level().playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1, 1);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        return true;
    }

    @Override
    public boolean fireInstant(Mob by, Vec3 from, Vec3 targetPoint, LivingEntity foe, float damage, boolean warning) {
        ItemStack crossbow = by.getMainHandItem();
        by.level().playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1, 1);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        if (by.level() instanceof ServerLevel level) {
            Vec3 aimAt = warning ? SniperShots.missPoint(from, targetPoint, foe, by.getRandom()) : targetPoint;
            SniperShots.resolveRay(level, by, from, aimAt, damage, warning);
        }
        return true;
    }

    @Override
    public int reload(Mob by) {
        by.startUsingItem(InteractionHand.MAIN_HAND);
        return CrossbowItem.getChargeDuration(by.getMainHandItem(), by) + 10;
    }

    @Override
    public void load(Mob by) {
        by.stopUsingItem();
        by.getMainHandItem().set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStack(Items.ARROW)));
    }

    @Override
    public void load(Mob by, int rounds) {
        if (rounds > 0) load(by);
        else by.getMainHandItem().set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
    }

    /** An arrow out of {@code from}, if there is one, and it is loaded with it. */
    @Override
    public int load(Mob by, IItemHandler from) {
        by.stopUsingItem();
        for (int i = 0; i < from.getSlots(); i++) {
            if (!from.getStackInSlot(i).is(Items.ARROW) || from.extractItem(i, 1, false).isEmpty()) continue;
            by.getMainHandItem().set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStack(Items.ARROW)));
            return 1;
        }
        return 0;
    }

    /** Arrows (plain ones: a bolt is fired as one). */
    @Override
    public boolean hasRounds(Mob by, IItemHandler from) {
        for (int i = 0; i < from.getSlots(); i++) if (from.getStackInSlot(i).is(Items.ARROW)) return true;
        return false;
    }

    /** Arrows. */
    @Override
    public java.util.List<ItemStack> ammo(Mob by, int rounds) {
        return java.util.List.of(new ItemStack(net.minecraft.world.item.Items.ARROW, Math.min(rounds, 64)));
    }

    /** A bolt at a time: a "magazine" is six. */
    @Override
    public int loadsPerMagazine() {
        return 6;
    }
}
