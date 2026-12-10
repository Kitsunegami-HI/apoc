package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.item.ItemStack;

/**
 * What things are worth, in the money of {@link Wallet}: the one scale that loot, shelves and what merchants buy go by.
 * Provided by apoc-trade, from data packs; without it nothing is worth anything. Asked on the server, once a world runs
 * (what things are worth changes with a {@code /reload}). Lib 1.9.0.
 */
public interface ItemValues {
    /**
     * What all of {@code stack} is worth: so much each, less for what is worn by the share of its durability that is
     * gone. 0 if nobody knows.
     */
    double value(ItemStack stack);

    ItemValues ABSENT = stack -> 0;
    ServiceKey<ItemValues> KEY = new ServiceKey<>(ApocLib.id("item_values"), ItemValues.class, ABSENT);

    /** {@link #value}, by whoever provides it. */
    static double of(ItemStack stack) {
        return ApocServices.get(KEY).value(stack);
    }
}
