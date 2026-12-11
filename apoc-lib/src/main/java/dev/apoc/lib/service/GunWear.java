package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.item.ItemStack;

/**
 * How worn guns are. Provided by apoc-guns, which wears them and repairs them for their owners; apoc-trade repairs them
 * for money and pays less for worn ones, apoc-raid and apoc-mobs have worn ones found and carried. Without a provider
 * nothing wears. Everything is told as a share of what a new one has: 1 is new, 0 worn out. On either side. Lib 1.12.0.
 */
public interface GunWear {
    /** Whether {@code stack} is a gun that wears. Of others {@link #left} and {@link #most} are 1, and nothing else does anything. */
    boolean wears(ItemStack stack);

    /** How much it has left. */
    double left(ItemStack stack);

    /** How much it can have again: each repair takes something off that. */
    double most(ItemStack stack);

    /**
     * Repairs {@code stack}, giving it back {@code amount}, or as much as there is to give it back (all there is, with 1).
     * What it can have again goes down by {@code loss} times that: 0.25 for a hand that gives back 0.4 and costs it 0.1.
     * Returns how much it gave back: 0 if it has all it can have. To tell beforehand what would come of it, repair a copy.
     */
    double repair(ItemStack stack, double amount, double loss);

    /** Wears {@code stack} down to {@code left}; one that has less stays as it is. */
    void wearTo(ItemStack stack, double left);

    GunWear ABSENT = new GunWear() {
        @Override
        public boolean wears(ItemStack stack) {
            return false;
        }

        @Override
        public double left(ItemStack stack) {
            return 1;
        }

        @Override
        public double most(ItemStack stack) {
            return 1;
        }

        @Override
        public double repair(ItemStack stack, double amount, double loss) {
            return 0;
        }

        @Override
        public void wearTo(ItemStack stack, double left) {}
    };
    ServiceKey<GunWear> KEY = new ServiceKey<>(ApocLib.id("gun_wear"), GunWear.class, ABSENT);

    static GunWear get() {
        return ApocServices.get(KEY);
    }
}
