package dev.apoc.raid.compat.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.apoc.raid.loot.GunLoot;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/** Guns, ammunition and attachments of TaCZ's gun packs among the loot: data need say no more of one than its id. */
public final class TaczLoot implements GunLoot {
    /** What its gun pack says of a gun; nothing if it is none, or of a pack that is not there. */
    public static Optional<GunData> data(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun == null ? Optional.empty() : TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(CommonGunIndex::getGunData);
    }

    /** The calibre and the kind of {@code gun}, as its gun pack says, if it most likely takes magazines: as apoc-guns guesses it. */
    public static Optional<Fed> magazineFed(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun == null ? Optional.empty() : TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> {
            GunData data = index.getGunData();
            int[] extended = data.getExtendedMagAmmoAmount();
            boolean loose = data.getScriptParam() != null && data.getScriptParam().containsKey("loop");
            boolean fed = data.getReloadData().getType() == FeedType.MAGAZINE && !data.getReloadData().isInfinite() && !loose
                    && extended != null && extended.length > 0 && extended[extended.length - 1] > data.getAmmoAmount();
            return new Fed(data.getAmmoId(), index.getType(), fed);
        });
    }

    /** @param magazine whether it most likely takes magazines */
    public record Fed(ResourceLocation ammo, String kind, boolean magazine) {}

    @Override
    public ItemStack round(ItemStack gun) {
        return data(gun).filter(data -> data.getAmmoId() != null && TimelessAPI.getCommonAmmoIndex(data.getAmmoId()).isPresent())
                .map(data -> AmmoItemBuilder.create().setId(data.getAmmoId()).setCount(1).build()).orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean known(ItemStack stack) {
        IAmmo ammo = IAmmo.getIAmmoOrNull(stack);
        IAttachment attachment = IAttachment.getIAttachmentOrNull(stack);
        if (IGun.getIGunOrNull(stack) != null) return data(stack).isPresent();
        if (ammo != null) return TimelessAPI.getCommonAmmoIndex(ammo.getAmmoId(stack)).isPresent();
        return attachment == null || TimelessAPI.getCommonAttachmentIndex(attachment.getAttachmentId(stack)).isPresent();
    }

    /** It does not fire until it has a fire mode, which those it makes itself are given. */
    @Override
    public void found(ItemStack stack, RandomSource random) {
        data(stack).ifPresent(data -> {
            IGun gun = IGun.getIGunOrNull(stack);
            if (!data.getFireModeSet().isEmpty()) gun.setFireMode(stack, data.getFireModeSet().getFirst());
            gun.setCurrentAmmoCount(stack, random.nextInt(Math.max(1, data.getAmmoAmount())));
        });
    }
}
