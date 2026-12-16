package dev.apoc.guns.tacz;

import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import com.tacz.guns.inventory.AmmoStorageInventory;
import com.tacz.guns.util.AmmoStorageHelper;
import dev.apoc.guns.round.Round;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

/**
 * An ammo box keeps a count of rounds and no more, so only ordinary ones go into it ({@link Round#ORDINARY}: no special
 * round, and pressed by nobody, as in a box they would be). Others put in by hand are kept out ({@link GunEvents}), and
 * TaCZ's ammo storage block, which fills one held against it out of what it stores, fills it with its ordinary rounds of
 * the box's calibre alone.
 */
public final class Boxes {
    /** Whether an ammo storage block on this thread is filling a box. */
    private static final ThreadLocal<Boolean> FILLING = ThreadLocal.withInitial(() -> false);

    private Boxes() {}

    /** An ammo storage block fills a box, as {@code fill} does it. */
    public static InteractionResult fill(Supplier<InteractionResult> fill) {
        FILLING.set(true);
        try {
            return fill.get();
        } finally {
            FILLING.set(false);
        }
    }

    /**
     * What {@code storage} gives of {@code ammo} for {@code most} rounds: to a box it is filling, of its ordinary ones; else
     * as TaCZ has it, {@code taken}, the first it stores of that ammunition.
     */
    public static ItemStack taken(AmmoStorageBlockEntity storage, ResourceLocation ammo, int most, boolean simulate, Supplier<ItemStack> taken) {
        if (!FILLING.get()) return taken.get();
        for (AmmoStorageInventory.Content content : storage.getContents()) {
            if (ammo.equals(AmmoStorageHelper.getAmmoId(content.sample())) && Round.of(content.sample()).equals(Round.ORDINARY)) {
                return storage.extractAmmo(content.sample(), most, simulate);
            }
        }
        return ItemStack.EMPTY;
    }
}
