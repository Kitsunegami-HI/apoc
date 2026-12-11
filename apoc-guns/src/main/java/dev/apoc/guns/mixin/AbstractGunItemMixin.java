package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** What goes into a gun; what comes out when its magazine is changed for another; and what is no use to one that takes ours. */
@Mixin(value = AbstractGunItem.class, remap = false)
abstract class AbstractGunItemMixin {
    @WrapMethod(method = "findAndExtractInventoryAmmo")
    private int apoc_guns$take(IItemHandler from, ItemStack gun, int wanted, Operation<Integer> original) {
        return Tacz.known() ? Loads.take(from, gun, () -> original.call(from, gun, wanted)) : original.call(from, gun, wanted);
    }

    @WrapMethod(method = "canReload")
    private boolean apoc_guns$canReload(LivingEntity shooter, ItemStack gun, Operation<Boolean> original) {
        Magazine.Family family = Tacz.known() ? Magazines.family(gun) : null;
        return family == null ? original.call(shooter, gun) : Magazines.canReload(shooter, gun, family);
    }

    @WrapMethod(method = "allowAttachmentType")
    private boolean apoc_guns$allowType(ItemStack gun, AttachmentType type, Operation<Boolean> original) {
        return original.call(gun, type) && !apoc_guns$instead(gun, type);
    }

    @WrapMethod(method = "allowAttachment")
    private boolean apoc_guns$allow(ItemStack gun, ItemStack attachment, Operation<Boolean> original) {
        IAttachment which = IAttachment.getIAttachmentOrNull(attachment);
        return original.call(gun, attachment) && !(which != null && apoc_guns$instead(gun, which.getType(attachment)));
    }

    /** Whether {@code gun} takes magazines in place of its extended one. */
    @Unique
    private static boolean apoc_guns$instead(ItemStack gun, AttachmentType type) {
        return type == AttachmentType.EXTENDED_MAG && Tacz.known() && Magazines.family(gun) != null;
    }

    @WrapMethod(method = "dropAllAmmo")
    private void apoc_guns$drop(Player player, ItemStack gun, Operation<Void> original) {
        if (!Tacz.known()) {
            original.call(player, gun);
            return;
        }
        Loads.unload(player, gun, false, -1, amount -> {
            original.call(player, gun);
            return 0;
        });
    }
}
