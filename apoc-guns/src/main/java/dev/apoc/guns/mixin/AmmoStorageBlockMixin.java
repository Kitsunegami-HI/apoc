package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.block.AmmoStorageBlock;
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import dev.apoc.guns.tacz.Boxes;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** The ammo storage block fills an ammo box held against it: with ordinary rounds alone ({@link Boxes}). */
@Mixin(value = AmmoStorageBlock.class, remap = false)
abstract class AmmoStorageBlockMixin {
    @WrapMethod(method = "fillAmmoBox")
    private InteractionResult apoc_guns$fill(AmmoStorageBlockEntity storage, ItemStack box, IAmmoBox type, Player player, Operation<InteractionResult> original) {
        return Tacz.known() ? Boxes.fill(() -> original.call(storage, box, type, player)) : original.call(storage, box, type, player);
    }
}
