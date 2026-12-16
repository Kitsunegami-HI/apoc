package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import dev.apoc.guns.tacz.Boxes;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** What the ammo storage block gives of a calibre: to an ammo box it fills, ordinary rounds ({@link Boxes}). */
@Mixin(value = AmmoStorageBlockEntity.class, remap = false)
abstract class AmmoStorageBlockEntityMixin {
    @WrapMethod(method = "extractAmmo(Lnet/minecraft/resources/ResourceLocation;IZ)Lnet/minecraft/world/item/ItemStack;")
    private ItemStack apoc_guns$taken(ResourceLocation ammo, int most, boolean simulate, Operation<ItemStack> original) {
        return Tacz.known() ? Boxes.taken((AmmoStorageBlockEntity) (Object) this, ammo, most, simulate, () -> original.call(ammo, most, simulate))
                : original.call(ammo, most, simulate);
    }
}
