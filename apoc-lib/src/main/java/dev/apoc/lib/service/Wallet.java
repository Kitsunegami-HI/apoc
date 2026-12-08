package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/**
 * Players' money, in the currency's smallest unit. Provided by apoc-trade, which keeps balances even while a player is
 * offline. Without it there is no money: balances are 0 and nothing can be paid or credited, so a price written as
 * {@code apoc:fallback} falls back to its item price.
 */
public interface Wallet {
    long balance(UUID player);

    /** Takes {@code amount} if the balance covers it; false and nothing taken otherwise. */
    boolean withdraw(UUID player, long amount, ResourceLocation reason);

    /** Credits {@code amount}; false if there is no wallet to credit. */
    boolean deposit(UUID player, long amount, ResourceLocation reason);

    Wallet ABSENT = new Wallet() {
        @Override
        public long balance(UUID player) {
            return 0;
        }

        @Override
        public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
            return false;
        }

        @Override
        public boolean deposit(UUID player, long amount, ResourceLocation reason) {
            return false;
        }
    };
    ServiceKey<Wallet> KEY = new ServiceKey<>(ApocLib.id("wallet"), Wallet.class, ABSENT);

    static Wallet get() {
        return ApocServices.get(KEY);
    }

    static boolean present() {
        return ApocServices.present(KEY);
    }
}
