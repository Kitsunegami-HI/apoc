package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Which special rounds are in a gun, and which ammunition is of one. Provided by apoc-guns, whose special rounds they are
 * ({@code apoc_guns:armor_piercing} and the like); apoc-mobs has a boss load her gun with them and leave them dead. Without
 * a provider, and for a gun or a round the provider does not know, nothing changes: the rounds are ordinary ones. On the
 * server. Lib 1.22.0. Lib 1.36.0: one not a player (a companion) loads hers out of what she carries, and the rounds she
 * loads are what they are ({@link #loaded}).
 */
public interface GunRounds {
    /** Makes every round in {@code gun}, as many as there are now, one of {@code round}. */
    void fill(ItemStack gun, ResourceLocation round);

    /** Makes {@code ammo}, a stack of a gun's ammunition, of {@code round}. */
    void mark(ItemStack ammo, ResourceLocation round);

    /**
     * One not a player (a companion, or a mob that carries its own rounds) has just loaded {@code gun} out of what she
     * carries, as a reload is done (lib 1.36.0): its count is up by what went in, and nothing has been chambered since.
     * What went in was taken by TaCZ's own search for a player's reload, which the provider follows as it takes them; or,
     * if there are any, {@code byHand}: stacks of the gun's ammunition as they came out of what she carries, in that order,
     * each put in on top of the last, as she fills its magazine by hand (rounds out of an ammunition box as ordinary ones).
     * From then on what the provider knows of the rounds in it agrees with its count, as it does of a player's gun every
     * tick: they are fired as what they are.
     */
    default void loaded(ItemStack gun, List<ItemStack> byHand) {}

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
