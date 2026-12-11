package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.util.GunAmmoUnloadHelper;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Which rounds come out of a gun that is unloaded. */
@Mixin(value = GunAmmoUnloadHelper.class, remap = false)
abstract class GunAmmoUnloadHelperMixin {
    @WrapMethod(method = "unloadAmmo")
    private static int apoc_guns$unload(LivingEntity shooter, ItemStack gun, AbstractGunItem item, CommonGunIndex index, boolean barrel, int amount, Operation<Integer> original) {
        return Tacz.known() ? Loads.unload(shooter, gun, barrel, amount, others -> original.call(shooter, gun, item, index, barrel, others))
                : original.call(shooter, gun, item, index, barrel, amount);
    }
}
