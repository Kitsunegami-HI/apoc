package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Which special rounds are in a gun, and which ammunition is of one. Provided by apoc-guns, whose special rounds they are
 * ({@code apoc_guns:armor_piercing} and the like); apoc-mobs has a boss load her gun with them and leave them dead. Without
 * a provider, and for a gun or a round the provider does not know, nothing changes: the rounds are ordinary ones. On the
 * server. Lib 1.22.0.
 */
public interface GunRounds {
    /** Makes every round in {@code gun}, as many as there are now, one of {@code round}. */
    void fill(ItemStack gun, ResourceLocation round);

    /** Makes {@code ammo}, a stack of a gun's ammunition, of {@code round}. */
    void mark(ItemStack ammo, ResourceLocation round);

    GunRounds ABSENT = new GunRounds() {
        @Override
        public void fill(ItemStack gun, ResourceLocation round) {}

        @Override
        public void mark(ItemStack ammo, ResourceLocation round) {}
    };
    ServiceKey<GunRounds> KEY = new ServiceKey<>(ApocLib.id("gun_rounds"), GunRounds.class, ABSENT);

    static GunRounds get() {
        return ApocServices.get(KEY);
    }
}
