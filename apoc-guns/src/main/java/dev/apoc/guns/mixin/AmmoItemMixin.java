package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.item.AmmoItem;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Ammunition is read or copied: what is folded into a calibre becomes the calibre's, before TaCZ sees to how much makes a
 * stack of it; and if there is more of it than that, it makes a stack of as much as there is ({@link Calibres#room}).
 */
@Mixin(value = AmmoItem.class, remap = false)
abstract class AmmoItemMixin {
    @WrapMethod(method = "verifyComponentsAfterLoad")
    private void apoc_guns$calibre(ItemStack stack, Operation<Void> original) {
        if (!Tacz.known()) {
            original.call(stack);
            return;
        }
        Calibres.ammunition(stack);
        original.call(stack);
        Calibres.room(stack);
    }
}
