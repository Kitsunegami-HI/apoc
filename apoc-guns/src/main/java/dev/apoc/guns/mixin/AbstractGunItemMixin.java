package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;

/** Which rounds go into a gun; and those that come out when its magazine is changed for another. */
@Mixin(value = AbstractGunItem.class, remap = false)
abstract class AbstractGunItemMixin {
    @WrapMethod(method = "findAndExtractInventoryAmmo")
    private int apoc_guns$take(IItemHandler from, ItemStack gun, int wanted, Operation<Integer> original) {
        return Tacz.known() ? Loads.take(from, gun, () -> original.call(from, gun, wanted)) : original.call(from, gun, wanted);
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
