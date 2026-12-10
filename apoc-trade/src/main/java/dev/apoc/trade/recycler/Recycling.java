package dev.apoc.trade.recycler;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Selling scrap to a recycler: what it would fetch, and the sale itself. */
public final class Recycling {
    /** The action posted as a {@link PlayerActionEvent} before a sale, and the reason the money is paid in for. */
    public static final ResourceLocation ACTION = ApocTrade.id("recycle");

    private Recycling() {}

    /**
     * How many of each stack a sale takes with {@code capLeft} of today's cap left: in order, as many of each as still
     * fit under the cap. {@code units} are the stacks' prices per item (0: not taken). Plain arithmetic, so the screen
     * shows exactly what the server will do.
     */
    public static int[] allocate(double[] units, int[] counts, long capLeft) {
        double remaining = Math.max(0, capLeft);
        int[] take = new int[units.length];
        for (int i = 0; i < units.length; i++) {
            if (units[i] <= 0 || counts[i] <= 0) continue;
            int n = (int) Math.min(counts[i], remaining / units[i] + 1e-6);
            take[i] = n;
            remaining = Math.max(0, remaining - n * units[i]);
        }
        return take;
    }

    /** The money {@code take} of each stack fetches: rounded down, as a whole. */
    public static long total(double[] units, int[] take) {
        double sum = 0;
        for (int i = 0; i < units.length; i++) sum += units[i] * take[i];
        return (long) (sum + 1e-6);
    }

    /** How much more {@code player} can get from recyclers today. */
    public static long capLeft(ServerPlayer player) {
        return capLeft(player, TradeClock.day());
    }

    private static long capLeft(ServerPlayer player, long day) {
        long cap = TradeConfig.rules().recyclerDailyCap();
        return Math.max(0, cap - RecycleLedger.get(player.server).earned(player.getUUID(), day));
    }

    public enum Outcome {
        /** Money paid in, items taken. */
        SOLD,
        /** Another mod refused the action (the player is downed, say); nothing happened. */
        REFUSED,
        /** Nothing picked has a scrap value here. */
        NOTHING,
        /** Something could be sold, but not within what is left of today's cap. */
        CAP_REACHED,
        /** The money could not be paid in (the account would overflow); nothing was taken. */
        FAILED,
        /** The slots were not 0 to 35, or named one twice. */
        BAD_SLOTS,
        /** The sale would not fetch what the screen showed (the items or prices changed): nothing was sold. */
        CHANGED
    }

    public record Result(Outcome outcome, long paid, int taken, Optional<Component> reason) {
        public static Result of(Outcome outcome) {
            return new Result(outcome, 0, 0, Optional.empty());
        }
    }

    /** Whether {@code slots} are inventory slots, none of them twice. */
    public static boolean validSlots(List<Integer> slots) {
        Set<Integer> seen = new HashSet<>();
        for (int slot : slots) if (slot < 0 || slot >= PointMenu.INVENTORY_SLOTS || !seen.add(slot)) return false;
        return true;
    }

    /**
     * Sells what the player's inventory slots {@code slots} hold (in that order, while today's cap lasts), if that
     * fetches {@code expected} (what the screen showed). The money is paid in first and the items are taken only once it
     * is: both happen or neither does. What is not taken stays where it was.
     */
    public static Result sell(ServerPlayer player, RecyclerProfile profile, List<Integer> slots, long expected) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Result(Outcome.REFUSED, 0, 0, Optional.ofNullable(check.reason()));
        if (!validSlots(slots)) return Result.of(Outcome.BAD_SLOTS);
        Inventory inv = player.getInventory();
        long day = TradeClock.day();
        double[] units = new double[slots.size()];
        int[] counts = new int[slots.size()];
        boolean anySellable = false;
        for (int i = 0; i < slots.size(); i++) {
            ItemStack stack = inv.getItem(slots.get(i));
            units[i] = profile.appraise(stack).unit();
            counts[i] = stack.getCount();
            anySellable |= units[i] > 0;
        }
        int[] take = allocate(units, counts, capLeft(player, day));
        long total = total(units, take);
        if (total != expected) return Result.of(Outcome.CHANGED);
        if (total == 0) return Result.of(anySellable ? Outcome.CAP_REACHED : Outcome.NOTHING);
        if (!TradeWallet.change(player.server, player.getUUID(), total, ACTION)) return Result.of(Outcome.FAILED);
        int taken = 0;
        for (int i = 0; i < take.length; i++) {
            if (take[i] == 0) continue;
            inv.removeItem(slots.get(i), take[i]);
            taken += take[i];
        }
        inv.setChanged();
        RecycleLedger.get(player.server).add(player.getUUID(), day, total);
        return new Result(Outcome.SOLD, total, taken, Optional.empty());
    }
}
