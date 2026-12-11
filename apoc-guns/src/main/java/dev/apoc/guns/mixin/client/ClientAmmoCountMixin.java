package dev.apoc.guns.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.ClientAmmoCount;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** What the player has for the gun in hand, which TaCZ shows beside what is in it: magazines, for one that takes them. */
@Mixin(value = ClientAmmoCount.class, remap = false)
abstract class ClientAmmoCountMixin {
    @WrapMethod(method = "get")
    private static int apoc_guns$spare(LocalPlayer player, ItemStack gun, IGun item, Operation<Integer> original) {
        int spare = Tacz.known() && IGunOperator.fromLivingEntity(player).needCheckAmmo() ? Magazines.spare(player.getInventory(), gun) : -1;
        return spare < 0 ? original.call(player, gun, item) : spare;
    }
}
