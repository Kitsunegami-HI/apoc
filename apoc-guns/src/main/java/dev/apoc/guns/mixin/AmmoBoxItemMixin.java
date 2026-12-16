package dev.apoc.guns.mixin;

import com.tacz.guns.item.AmmoBoxItem;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Intrinsic;
import org.spongepowered.asm.mixin.Mixin;

/**
 * An ammo box is read or copied: one of ammunition folded into a calibre becomes one of the calibre's. TaCZ's box has no
 * such method of its own to go round, so this one is added to it; were a TaCZ to have one, this is left out
 * ({@link Intrinsic}) and {@link Tacz} finds it is not ours.
 */
@Mixin(value = AmmoBoxItem.class, remap = false)
abstract class AmmoBoxItemMixin extends Item {
    private AmmoBoxItemMixin(Properties properties) {
        super(properties);
    }

    @Intrinsic
    @Override
    public void verifyComponentsAfterLoad(ItemStack box) {
        super.verifyComponentsAfterLoad(box);
        if (Tacz.known()) Calibres.box(box);
    }
}
