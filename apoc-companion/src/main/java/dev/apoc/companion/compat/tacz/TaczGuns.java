package dev.apoc.companion.compat.tacz;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * TaCZ's guns, for her clips, the integrated screen and the squad brain. Only touched with TaCZ there
 * ({@link dev.apoc.companion.GunKinds}, {@link dev.apoc.companion.brain.Weapons}, {@link dev.apoc.companion.brain.Aiming}).
 */
public final class TaczGuns {
    private TaczGuns() {}

    /** The spec's kind of a TaCZ gun ({@link dev.apoc.companion.GunKinds#kindOf}); null for no TaCZ gun. */
    public static @Nullable String kind(ItemStack stack) {
        String type = type(stack);
        return type == null ? null : dev.apoc.companion.GunKinds.kindOf(type);
    }

    /**
     * TaCZ's type of the gun ({@code pistol}, {@code smg}, {@code rifle}, {@code shotgun}, {@code sniper}, {@code dmr},
     * {@code mg}, {@code rpg}, or a gun pack's own); {@code rifle} for a gun TaCZ has no data for; null for no TaCZ gun.
     */
    public static @Nullable String type(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return null;
        return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> index.getType()).orElse("rifle");
    }

    /** The scope on the gun: the one put on it, else the one it is made with; null for none (or no TaCZ gun). */
    public static @Nullable ResourceLocation scope(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return null;
        ResourceLocation id = gun.getAttachmentId(stack, AttachmentType.SCOPE);
        if (id == null || DefaultAssets.isEmptyAttachmentId(id)) id = gun.getBuiltInAttachmentId(stack, AttachmentType.SCOPE);
        return id == null || DefaultAssets.isEmptyAttachmentId(id) ? null : id;
    }

    /** Rounds in a TaCZ gun, the chambered one counted; -1 for no TaCZ gun. */
    public static int loaded(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return -1;
        return gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
    }

    /** Rounds for the TaCZ gun {@code gun} in {@code from}: loose ones of its ammunition, and in its ammunition boxes. */
    public static int carried(ItemStack gun, IItemHandler from) {
        int rounds = 0;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack s = from.getStackInSlot(i);
            if (s.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gun, s)) rounds += s.getCount();
            else if (s.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gun, s) && !box.isCreative(s)) rounds += box.getAmmoCount(s);
        }
        return rounds;
    }

    /** Whether it is worked by hand between rounds (a bolt-action rifle, a pump shotgun). */
    public static boolean manual(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return false;
        return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> index.getGunData().getBolt() == Bolt.MANUAL_ACTION).orElse(false);
    }

    /** Whether {@code shooter} aims down the sights of a TaCZ gun now (TaCZ keeps it on the server too). */
    public static boolean aiming(LivingEntity shooter) {
        return IGun.mainHandHoldGun(shooter) && IGunOperator.fromLivingEntity(shooter).getSynIsAiming();
    }
}
