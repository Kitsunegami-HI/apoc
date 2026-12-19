package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * How worn guns are. Provided by apoc-guns, which wears them and repairs them for their owners; apoc-trade repairs them
 * for money and pays less for worn ones, apoc-raid and apoc-mobs have worn ones found and carried. Without a provider
 * nothing wears. Everything is told as a share of what a new one has: 1 is new, 0 worn out. On either side. Lib 1.12.0.
 * Armour that wears as guns do (apoc-guns' own pieces) is told of here too. Lib 1.34.0: one not a player (a companion)
 * repairs a piece with what a player repairs it with ({@link #planRepair}, {@link #repairWith}). Lib 1.35.0: guns that jam
 * ({@link #jammed}), and one not a player clearing hers ({@link #clearJam}).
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

    /**
     * A repair of a piece by one not a player with something she has (lib 1.34.0), as {@link #planRepair} tells it.
     *
     * @param gives what it gives the piece back, at her loss: no more than the piece has room for
     * @param worth what the use spends, told as what it would give back a piece with room for all of it: as much as
     *              {@code gives} when none of it goes to waste (a kit that spends only what it mends); more, and the rest
     *              is lost
     * @param ticks how long a player's use of it takes; 0 for one that takes no time (pressed on the piece)
     */
    record Repair(double gives, double worth, int ticks) {}

    /**
     * Whether {@code by}, not a player (a companion), would repair {@code piece} with {@code with} now, and how (lib
     * 1.34.0): {@code piece} one that wears (armour as guns do, or a gun) with something to give back at her loss,
     * {@code with} something a player repairs it with. Null for no. On the server.
     */
    default @Nullable Repair planRepair(LivingEntity by, ItemStack with, ItemStack piece) {
        return null;
    }

    /**
     * {@code by}, not a player, repairs {@code piece} with {@code with} as a player's use of it does once done (lib 1.34.0;
     * the caller takes the time {@link #planRepair} gave): gives it back what that said, what it can have again down by her
     * own loss, and spends of {@code with} what the use spends (one of it, or a kit's charges), in place: the caller writes
     * it back where it lies. How much it gave back; 0 for nothing, and nothing spent. On the server.
     */
    default double repairWith(LivingEntity by, ItemStack with, ItemStack piece) {
        return 0;
    }

    /**
     * Whether {@code gun} is jammed (lib 1.35.0): it does not fire until it is cleared. Guns jam as they wear, in the hands
     * of a player or of a companion someone owns. False for anything else, and without a provider. Either side.
     */
    default boolean jammed(ItemStack gun) {
        return false;
    }

    /** How long a player takes to clear a jam, in ticks (lib 1.35.0): one not a player is to take as long. 0 without a provider. */
    default int clearTicks() {
        return 0;
    }

    /**
     * {@code by}, not a player (a companion), clears the jam in {@code gun} as a player's clearing does once done (lib 1.35.0;
     * the caller takes {@link #clearTicks} first): it fires again, and the round that was in the way comes out, into
     * {@code into} (what she carries) where it fits, the rest dropped at her feet, as a player's goes back to him. Whether
     * there was a jam to clear. On the server.
     */
    default boolean clearJam(LivingEntity by, ItemStack gun, IItemHandler into) {
        return false;
    }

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
