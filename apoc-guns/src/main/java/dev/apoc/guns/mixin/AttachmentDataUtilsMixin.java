package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** How many rounds a gun holds: as many as the magazine in it. */
@Mixin(value = AttachmentDataUtils.class, remap = false)
abstract class AttachmentDataUtilsMixin {
    @WrapMethod(method = "getAmmoCountWithAttachment")
    private static int apoc_guns$holds(ItemStack gun, GunData data, Operation<Integer> original) {
        int holds = Tacz.known() ? Magazines.holds(gun) : -1;
        return holds < 0 ? original.call(gun, data) : holds;
    }
}
