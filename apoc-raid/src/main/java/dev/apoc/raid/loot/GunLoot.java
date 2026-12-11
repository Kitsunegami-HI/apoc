package dev.apoc.raid.loot;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/** What a gun mod that is installed knows of its things among the loot ({@code dev.apoc.raid.compat}). */
public interface GunLoot {
    /** Whether {@code stack} may be had: not if it is a thing of the mod's that none of the gun packs there has. */
    boolean known(ItemStack stack);

    /** {@code stack} has been found. If it is a gun of the mod's, some of the magazine is gone. */
    void found(ItemStack stack, RandomSource random);
}
