package dev.apoc.guns.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import com.tacz.guns.config.sync.SyncConfig;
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
 * the box's calibre alone. Nothing goes into one that holds as many as it can, or more ({@link #full}).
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
     * Whether {@code box} is an ammo box, not a creative one, of {@code ammunition}'s kind, that holds as many rounds as it can
     * or more. It can hold so many stacks of its ammunition ({@code SyncConfig.AMMO_BOX_STACK_SIZE}), twice and three times as
     * many at a higher level, as TaCZ works it out; one that was of ammunition of which more made a stack, folded since into a
     * calibre's ({@code Calibres}), may hold more than that. Right-clicked onto its ammunition, TaCZ takes out of that slot
     * what there is room for in the box, which for one that holds more is less than none: a slot of a NeoForge item handler,
     * as apoc-gear's menus have, then has that many more in it, each click. So nothing goes into it ({@link GunEvents}).
     */
    public static boolean full(ItemStack box, ItemStack ammunition) {
        if (!(box.getItem() instanceof IAmmoBox type) || type.isCreative(box) || type.isAllTypeCreative(box)) return false;
        if (!(ammunition.getItem() instanceof IAmmo kind) || !kind.getAmmoId(ammunition).equals(type.getAmmoId(box))) return false;
        return TimelessAPI.getCommonAmmoIndex(type.getAmmoId(box)).map(index -> {
            int holds = index.getStackSize() * SyncConfig.AMMO_BOX_STACK_SIZE.get() * (type.getAmmoLevel(box) + 1);
            return holds - type.getAmmoCount(box) <= 0;
        }).orElse(false);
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
