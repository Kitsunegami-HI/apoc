package dev.apoc.mobs.compat.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import dev.apoc.lib.event.NearMissEvent;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.bandit.gun.SniperShots;
import dev.apoc.mobs.entity.Gunner;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The guns of Timeless and Classics Zero (built against 1.2.0-hotfix2) in bandits' hands. Loaded only when it is
 * installed. They are fired as anyone's are; but reloading is the bandit's own, as TaCZ's would want ammunition of it.
 * Who carries their own rounds (a companion) loads from them as TaCZ loads a player's gun ({@link #load(Mob, IItemHandler)}).
 */
public final class TaczGun implements Firearm {
    private static final Firearm GUN = new TaczGun();
    /** However long a gun takes to reload, a bandit takes no less and no more, in ticks. */
    private static final int QUICKEST = 40, SLOWEST = 100;

    private TaczGun() {}

    public static void register() {
        Firearms.register(TaczGun::of);
        // Before TaCZ clears invulnerability or calls hurt on a part directly.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EntityHurtByGunEvent.Pre.class, event -> {
            if (event.getAttacker() instanceof Gunner && Gunner.friendly(event.getHurtEntity())) event.setCanceled(true);
        });
    }

    /** Those fed straight out of what their bearer carries, a bandit cannot feed. */
    private static @Nullable Firearm of(ItemStack stack) {
        return data(stack).isPresent() && !IGun.getIGunOrNull(stack).useInventoryAmmo(stack) ? GUN : null;
    }

    /** What its gun pack says of the gun; nothing if it is none, or of a pack that is gone. */
    private static Optional<GunData> data(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun == null ? Optional.empty() : TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> index.getGunData());
    }

    @Override
    public void taken(Mob by) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        List<FireMode> modes = data(stack).map(GunData::getFireModeSet).orElse(List.of());
        if (!modes.isEmpty() && !modes.contains(gun.getFireMode(stack))) gun.setFireMode(stack, modes.getFirst());
        IGunOperator operator = IGunOperator.fromLivingEntity(by);
        operator.initialData();
        operator.draw(by::getMainHandItem);
    }

    @Override
    public void raise(Mob by, boolean up) {
        IGunOperator.fromLivingEntity(by).aim(up);
    }

    @Override
    public void cycle(Mob by) {
        if (data(by.getMainHandItem()).map(GunData::getBolt).orElse(null) == Bolt.MANUAL_ACTION) {
            IGunOperator.fromLivingEntity(by).bolt();
        }
    }

    @Override
    public boolean shotgun(Mob by) {
        ItemStack stack = by.getMainHandItem();
        return TimelessAPI.getCommonGunIndex(IGun.getIGunOrNull(stack).getGunId(stack))
                .map(index -> "shotgun".equals(index.getType())).orElse(false);
    }

    @Override
    public boolean automatic(Mob by) {
        ItemStack stack = by.getMainHandItem();
        return IGun.getIGunOrNull(stack).getFireMode(stack) == FireMode.AUTO;
    }

    /** One of the few rounds is already in the chamber. The operator fires one at a time, even on automatic. */
    @Override
    public void load(Mob by, int rounds) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        data(stack).ifPresent(data -> {
            int total = Math.clamp(rounds, 0, AttachmentDataUtils.getAmmoCountWithAttachment(stack, data));
            boolean chambered = total > 0 && data.getBolt() != Bolt.OPEN_BOLT;
            gun.setCurrentAmmoCount(stack, chambered ? total - 1 : total);
            gun.setBulletInBarrel(stack, chambered);
            List<FireMode> modes = data.getFireModeSet();
            if (modes.contains(FireMode.AUTO)) gun.setFireMode(stack, FireMode.AUTO);
            else if (modes.contains(FireMode.SEMI)) gun.setFireMode(stack, FireMode.SEMI);
        });
    }

    @Override
    public boolean loaded(Mob by) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        return gun.getCurrentAmmoCount(stack) > 0 || gun.hasBulletInBarrel(stack);
    }

    @Override
    public boolean fire(Mob by, Vec3 aim, double distance) {
        GunData gunData = data(by.getMainHandItem()).orElse(null);
        if (gunData != null && gunData.getBulletData() != null) {
            var bullet = gunData.getBulletData();
            float speed = bullet.getSpeed(), gravity = bullet.getGravity();
            if (gravity > 0.05F && speed > 0 && speed < 150 && distance > 1.0) {
                double v = speed / 20.0;
                double t = distance / Math.max(0.5, v * (1.0 - 0.5 * bullet.getFriction() * (distance / v)));
                double drop = Math.min(distance * 0.75, 0.5 * gravity * t * t);
                aim = aim.scale(distance).add(0, drop, 0).normalize();
            }
            var exp = bullet.getExplosionData();
            if (exp != null && exp.isExplode()) {
                double safeCheck = Math.min(Math.max(1.5, distance * 0.55), Math.max(3.5, exp.getRadius() * 0.7));
                Vec3 eye = by.getEyePosition();
                if (by.level().clip(new ClipContext(eye, eye.add(aim.scale(safeCheck)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by))
                        .getType() != HitResult.Type.MISS) {
                    return false;
                }
            }
        }
        float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(aim.y, -1.0, 1.0))), yaw = (float) Math.toDegrees(Mth.atan2(-aim.x, aim.z));
        IGunOperator operator = IGunOperator.fromLivingEntity(by);
        switch (operator.shoot(() -> pitch, () -> yaw)) {
            case SUCCESS -> {
                return true;
            }
            case NOT_DRAW -> operator.draw(by::getMainHandItem);
            case NEED_BOLT -> operator.bolt();
            default -> {}
        }
        return false;
    }

    @Override
    public boolean fireInstant(Mob by, Vec3 from, Vec3 targetPoint, LivingEntity foe, float damage, boolean warning) {
        Vec3 aimAt = warning ? SniperShots.missPoint(from, targetPoint, foe, by.getRandom()) : targetPoint;
        Vec3 aim = aimAt.subtract(from).normalize();
        if (!fire(by, aim, from.distanceTo(aimAt))) return false;
        if (!(by.level() instanceof ServerLevel level)) return true;
        List<EntityKineticBullet> spawned = level.getEntitiesOfClass(EntityKineticBullet.class, by.getBoundingBox().inflate(3),
                b -> b.tickCount == 0 && b.getOwner() == by);
        if (warning) {
            for (EntityKineticBullet b : spawned) {
                b.setShotDamageMultiplier(0.0F);
                b.discard();
            }
            SniperShots.resolveRay(level, by, from, aimAt, 0, true);
            return true;
        }
        if (spawned.isEmpty()) {
            SniperShots.resolveRay(level, by, from, aimAt, damage, false);
            return true;
        }
        BlockHitResult wall = level.clip(new ClipContext(from, targetPoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, by));
        Vec3 stop = wall.getType() == HitResult.Type.MISS ? targetPoint : wall.getLocation();
        for (EntityKineticBullet b : spawned) {
            b.setPos(from);
            b.setDeltaMovement(targetPoint.subtract(from).scale(1.08));
            b.tick();
            if (b.isAlive()) b.discard();
        }
        NearMissEvent.along(level, from, stop, by, SniperShots.ROUND_ID, 0, e -> e == foe);
        return true;
    }

    @Override
    public int reload(Mob by) {
        float seconds = data(by.getMainHandItem()).map(gun -> gun.getReloadData().getCooldown().getEmptyTime()).orElse(0F);
        return Mth.clamp((int) (seconds * 20), QUICKEST, SLOWEST);
    }

    @Override
    public void load(Mob by) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        data(stack).ifPresent(data -> {
            gun.setCurrentAmmoCount(stack, AttachmentDataUtils.getAmmoCountWithAttachment(stack, data));
            if (data.getBolt() != Bolt.OPEN_BOLT) gun.setBulletInBarrel(stack, true);
        });
    }

    /**
     * As TaCZ reloads a player's: as many rounds as the magazine has room for, out of {@code from}, by TaCZ's own search
     * (rounds and ammunition boxes; with apoc-guns, a fuller magazine of ours for a gun that takes them, the old one put
     * back in its place). If that takes none (apoc-guns' magazine-fed guns refuse loose rounds), loose rounds and boxes
     * by hand: someone who carries their own can fill a magazine. Either way the rounds go in as what they are (lib's
     * {@link GunRounds#loaded}: with apoc-guns, special ones stay special, and the gun knows it at once). A gun with its
     * chamber empty and a bolt to close chambers one of them, as TaCZ does.
     */
    @Override
    public int load(Mob by, IItemHandler from) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        GunData data = data(stack).orElse(null);
        if (gun == null || data == null || !(stack.getItem() instanceof AbstractGunItem item)) return 0;
        int room = AttachmentDataUtils.getAmmoCountWithAttachment(stack, data) - gun.getCurrentAmmoCount(stack);
        if (room <= 0) return 0;
        List<ItemStack> byHand = new ArrayList<>();
        int took = item.findAndExtractInventoryAmmo(from, stack, room);
        if (took <= 0) took = byHand(from, stack, room, byHand);
        gun.setCurrentAmmoCount(stack, gun.getCurrentAmmoCount(stack) + took);
        GunRounds.get().loaded(stack, byHand);
        int rounds = gun.getCurrentAmmoCount(stack);
        if (!gun.hasBulletInBarrel(stack) && data.getBolt() != Bolt.OPEN_BOLT && rounds > 0) {
            gun.setCurrentAmmoCount(stack, rounds - 1);
            gun.setBulletInBarrel(stack, true);
        }
        return took;
    }

    /**
     * Up to {@code wanted} of {@code gun}'s rounds out of {@code from}: loose ones, and out of ammunition boxes. How many;
     * what came out goes into {@code taken}, in that order (a box's as a stack of its ordinary ammunition).
     */
    private static int byHand(IItemHandler from, ItemStack gun, int wanted, List<ItemStack> taken) {
        int left = wanted;
        for (int i = 0; i < from.getSlots() && left > 0; i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gun, s)) {
                ItemStack out = from.extractItem(i, left, false);
                left -= out.getCount();
                if (!out.isEmpty()) taken.add(out);
            } else if (s.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gun, s)) {
                int n = box.isCreative(s) ? left : Math.min(left, box.getAmmoCount(s));
                if (n <= 0) continue;
                if (!box.isCreative(s)) box.setAmmoCount(s, box.getAmmoCount(s) - n);
                left -= n;
                ItemStack out = AmmoItemBuilder.create().setId(box.getAmmoId(s)).setCount(1).build();
                out.setCount(n);
                taken.add(out);
            }
        }
        return wanted - left;
    }

    /**
     * Whether loading it empty would take anything out of {@code from} ({@link #load(Mob, IItemHandler)}): loose rounds or
     * a box with any in; else what TaCZ's search, or a gun mod's in its place, would take, asked of copies.
     */
    @Override
    public boolean hasRounds(Mob by, IItemHandler from) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        GunData data = data(stack).orElse(null);
        if (gun == null || data == null || !(stack.getItem() instanceof AbstractGunItem item)) return false;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(stack, s)) return true;
            if (s.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(stack, s) && (box.getAmmoCount(s) > 0 || box.isCreative(s))) return true;
        }
        ItemStack empty = stack.copy();
        gun.setCurrentAmmoCount(empty, 0);
        gun.setBulletInBarrel(empty, false);
        ItemStackHandler mirror = new ItemStackHandler(from.getSlots());
        for (int i = 0; i < from.getSlots(); i++) mirror.setStackInSlot(i, from.getStackInSlot(i).copy());
        return item.findAndExtractInventoryAmmo(mirror, empty, Math.max(1, AttachmentDataUtils.getAmmoCountWithAttachment(empty, data))) > 0;
    }

    /** Its full load, attachments counted. */
    @Override
    public int magazineRounds(Mob by) {
        ItemStack stack = by.getMainHandItem();
        return data(stack).map(data -> AttachmentDataUtils.getAmmoCountWithAttachment(stack, data)).orElse(0);
    }

    /** Rounds of the gun's ammunition, in stacks as large as they go. */
    @Override
    public List<ItemStack> ammo(Mob by, int rounds) {
        return data(by.getMainHandItem()).map(GunData::getAmmoId).map(id -> {
            List<ItemStack> stacks = new ArrayList<>();
            for (int left = rounds; left > 0; ) {
                ItemStack stack = AmmoItemBuilder.create().setId(id).setCount(1).build();
                int count = Math.min(left, stack.getMaxStackSize());
                stack.setCount(count);
                stacks.add(stack);
                left -= count;
            }
            return stacks;
        }).orElse(List.of());
    }
}
