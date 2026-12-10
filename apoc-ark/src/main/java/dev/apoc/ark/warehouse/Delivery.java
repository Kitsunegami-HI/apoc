package dev.apoc.ark.warehouse;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.Wallet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Sending things home from a delivery machine (#184): all that is in it goes into the player's own {@link Warehouse},
 * for a price by the stack ({@code [warehouse] deliveryPrice}, from the lib's {@link Wallet}; free without one). All of
 * it goes, paid for, or nothing happens.
 */
public final class Delivery {
    /** The action posted as a {@link PlayerActionEvent} before a delivery, and the reason the money is taken for. */
    public static final ResourceLocation ACTION = ApocArk.id("deliver");

    public enum Outcome {
        /** Nothing tried yet. */
        NONE,
        SENT,
        /** The warehouse has no room for all of it. */
        NO_ROOM,
        CANNOT_PAY,
        /** Another mod refused it. */
        REFUSED
    }

    private static @Nullable Wallet testWallet;

    private Delivery() {}

    /** For the GameTests (there is no apoc-trade there): the wallet to charge; null for the installed mod's. */
    public static void setTestWallet(@Nullable Wallet wallet) {
        testWallet = wallet;
    }

    private static Optional<Wallet> wallet() {
        if (testWallet != null) return Optional.of(testWallet);
        return Wallet.present() ? Optional.of(Wallet.get()) : Optional.empty();
    }

    /** What sending {@code stacks} stacks costs: nothing without a wallet. */
    public static long price(int stacks) {
        return wallet().isEmpty() ? 0 : (long) stacks * ArkConfig.storage().deliveryPrice();
    }

    /** The stacks in {@code machine}. */
    static List<ItemStack> stacks(Container machine) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < machine.getContainerSize(); i++) {
            if (!machine.getItem(i).isEmpty()) stacks.add(machine.getItem(i));
        }
        return stacks;
    }

    /** Sends what is in {@code machine} to {@code player}'s warehouse. */
    static Outcome send(ServerPlayer player, Container machine) {
        List<ItemStack> stacks = stacks(machine);
        if (stacks.isEmpty()) return Outcome.NONE;
        if (PlayerActionEvent.check(player, ACTION).isCanceled()) return Outcome.REFUSED;
        Warehouse warehouse = Warehouse.of(player);
        Optional<Warehouse> after = warehouse.with(stacks);
        if (after.isEmpty()) return Outcome.NO_ROOM;
        long price = price(stacks.size());
        if (price > 0 && !wallet().orElseThrow().withdraw(player.getUUID(), price, ACTION)) return Outcome.CANNOT_PAY;
        warehouse.become(after.get());
        machine.clearContent();
        Milestones.grant(player, ArkMilestones.DELIVERY);
        return Outcome.SENT;
    }
}
