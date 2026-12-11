package dev.apoc.trade.compat.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What TaCZ's guns, ammunition and attachments are called, which on a server their items do not know. Loaded only when it is installed. */
public final class GunNames {
    private GunNames() {}

    public static Optional<Component> of(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun != null) return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(i -> i.getPojo().getName()).map(GunNames::text);
        IAmmo ammo = IAmmo.getIAmmoOrNull(stack);
        if (ammo != null) return TimelessAPI.getCommonAmmoIndex(ammo.getAmmoId(stack)).map(i -> i.getPojo().getName()).map(GunNames::text);
        IAttachment attachment = IAttachment.getIAttachmentOrNull(stack);
        if (attachment != null) return TimelessAPI.getCommonAttachmentIndex(attachment.getAttachmentId(stack)).map(i -> i.getPojo().getName()).map(GunNames::text);
        return Optional.empty();
    }

    private static Component text(String key) {
        return Component.translatable(key);
    }
}
