package dev.apoc.mobs.compat.tacz;

import net.minecraft.world.entity.Mob;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The guns of Timeless and Classics Zero (built against 1.2.0-hotfix2) in bandits' hands. Loaded only when it is
 * installed. They are fired as anyone's are; but reloading is the bandit's own, as TaCZ's would want ammunition of it.
 */
public final class TaczGun implements Firearm {
    private static final Firearm GUN = new TaczGun();
    /** However long a gun takes to reload, a bandit takes no less and no more, in ticks. */
    private static final int QUICKEST = 40, SLOWEST = 100;

    private TaczGun() {}

    public static void register() {
        Firearms.register(TaczGun::of);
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
    public boolean loaded(Mob by) {
        ItemStack stack = by.getMainHandItem();
        IGun gun = IGun.getIGunOrNull(stack);
        return gun.getCurrentAmmoCount(stack) > 0 || gun.hasBulletInBarrel(stack);
    }

    @Override
    public boolean fire(Mob by, Vec3 aim, double distance) {
        float pitch = (float) -Math.toDegrees(Math.asin(aim.y)), yaw = (float) Math.toDegrees(Mth.atan2(-aim.x, aim.z));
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

    /** Rounds of the gun's ammunition, in stacks as large as they go. */
    @Override
    public List<ItemStack> ammo(Mob by, int rounds) {
        return data(by.getMainHandItem()).map(GunData::getAmmoId).map(id -> {
            List<ItemStack> stacks = new java.util.ArrayList<>();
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
