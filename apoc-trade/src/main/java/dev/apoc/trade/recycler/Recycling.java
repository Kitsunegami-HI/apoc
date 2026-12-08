package dev.apoc.trade.recycler;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** Selling scrap to a recycler: what it would fetch, and the sale itself. */
public final class Recycling {
    /** The action posted as a {@link PlayerActionEvent} before a sale, and the reason the money is paid in for. */
    public static final ResourceLocation ACTION = ApocTrade.id("recycle");

    private Recycling() {}

    /**
     * What selling {@code stacks} would do with {@code capLeft} of today's cap left: how many of each stack are taken
     * (in order, while the cap lasts) and what they fetch.
     */
    public record Quote(long total, int[] take, int taken, int left, boolean anySellable) {}

    public static Quote quote(RecyclerProfile profile, List<ItemStack> stacks, long capLeft) {
        long remaining = Math.max(0, capLeft);
        long total = 0;
        int taken = 0;
        int left = 0;
        boolean anySellable = false;
        int[] take = new int[stacks.size()];
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            if (stack.isEmpty()) continue;
            long unit = profile.unitPrice(stack);
            int n = 0;
            if (unit > 0) {
                anySellable = true;
                n = (int) Math.min(stack.getCount(), remaining / unit);
            }
            take[i] = n;
            total += n * unit;
            remaining -= n * unit;
            taken += n;
            left += stack.getCount() - n;
        }
        return new Quote(total, take, taken, left, anySellable);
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
        /** Nothing in there has a scrap value here. */
        NOTHING,
        /** Something could be sold, but not within what is left of today's cap. */
        CAP_REACHED,
        /** The money could not be paid in (the account would overflow); nothing was taken. */
        FAILED
    }

    public record Result(Outcome outcome, long paid, int taken, Optional<Component> reason) {}

    /**
     * Sells what {@code items} holds, slot by slot, while today's cap lasts. The money is paid in first and the items are
     * taken only once it is: either both happen or neither does. What is not taken stays where it was.
     */
    public static Result sell(ServerPlayer player, RecyclerProfile profile, Container items) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Result(Outcome.REFUSED, 0, 0, Optional.ofNullable(check.reason()));
        long day = TradeClock.day();
        List<ItemStack> stacks = new ArrayList<>(items.getContainerSize());
        for (int i = 0; i < items.getContainerSize(); i++) stacks.add(items.getItem(i));
        Quote q = quote(profile, stacks, capLeft(player, day));
        if (q.total() == 0) {
            return new Result(q.anySellable() ? Outcome.CAP_REACHED : Outcome.NOTHING, 0, 0, Optional.empty());
        }
        if (!TradeWallet.change(player.server, player.getUUID(), q.total(), ACTION)) {
            return new Result(Outcome.FAILED, 0, 0, Optional.empty());
        }
        for (int i = 0; i < q.take().length; i++) {
            if (q.take()[i] > 0) items.removeItem(i, q.take()[i]);
        }
        items.setChanged();
        RecycleLedger.get(player.server).add(player.getUUID(), day, q.total());
        return new Result(Outcome.SOLD, q.total(), q.taken(), Optional.empty());
    }
}
