package dev.apoc.raid.loot;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/** What a gun mod that is installed knows of its things among the loot ({@code dev.apoc.raid.compat}). */
public interface GunLoot {
    /** Whether {@code stack} may be had: not if it is a thing of the mod's that none of the gun packs there has. */
    boolean known(ItemStack stack);

    /** {@code stack} has been found. If it is a gun of the mod's, some of the magazine is gone. */
    void found(ItemStack stack, RandomSource random);

    /** One ordinary round of what {@code gun} fires; empty if it is no gun of the mod's. */
    default ItemStack round(ItemStack gun) {
        return ItemStack.EMPTY;
    }

    /** A magazine {@code gun} takes, the standard one, full of {@code round}; empty if it takes none, or the mod knows of none. */
    default ItemStack magazine(ItemStack gun, ItemStack round) {
        return ItemStack.EMPTY;
    }

    /** How many rounds are in {@code magazine}; 0 if it is none of the mod's. */
    default int holds(ItemStack magazine) {
        return 0;
    }
}
