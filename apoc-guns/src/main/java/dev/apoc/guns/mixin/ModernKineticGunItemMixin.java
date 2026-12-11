package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.item.ModernKineticGunItem;
import dev.apoc.guns.tacz.GunEvents;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** What the round a gun fires makes of it: here TaCZ lets a gun's script have its say on each of its values, as it is fired. */
@Mixin(value = ModernKineticGunItem.class, remap = false)
abstract class ModernKineticGunItemMixin {
    @WrapMethod(method = "modifyProperty")
    private <T> T apoc_guns$change(ShooterDataHolder data, ItemStack gun, LivingEntity shooter, String function, String what, Class<T> type, T was, Operation<T> original) {
        T value = original.call(data, gun, shooter, function, what, type, was);
        return Tacz.known() ? GunEvents.change(value, gun, shooter, function, what) : value;
    }
}
