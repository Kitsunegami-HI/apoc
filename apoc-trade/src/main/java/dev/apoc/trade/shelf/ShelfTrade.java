package dev.apoc.trade.shelf;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Buying from a shelf, atomically: the price is paid and the goods are given, or neither happens.
 *
 * <ol>
 *   <li>{@link PlayerActionEvent} {@code apoc_trade:buy}: another mod may refuse (a downed player, say).</li>
 *   <li>The offer must be shown to the player, under its limit for this restock, every cost available here and
 *   payable.</li>
 *   <li>Then, inside a {@link Transaction}: each cost is paid, then the reward is given. If a cost still refuses, or
 *   anything throws, the transaction puts the inventory, experience and account back and removes the items that were
 *   dropped meanwhile.</li>
 *   <li>Only a purchase that went through counts toward the limit.</li>
 * </ol>
 */
public final class ShelfTrade {
    private static final Logger LOG = LogUtils.getLogger();
    /** The action posted as a {@link PlayerActionEvent} before each purchase. */
    public static final ResourceLocation ACTION = ApocTrade.id("buy");

    private ShelfTrade() {}

    public enum Outcome {
        BOUGHT,
        /** Another mod refused the action; nothing happened. */
        REFUSED,
        /** The offer's condition fails for this player: it is not offered to them. */
        HIDDEN,
        /** The player reached the offer's limit for this restock. */
        SOLD_OUT,
        /** A cost cannot be paid here at all (money without a wallet). */
        UNAVAILABLE,
        /** The player cannot pay the price. */
        CANT_AFFORD,
        /** Paying or giving failed part way; everything was put back. */
        FAILED,
        /** The shelf has no such offer (it changed since the screen was drawn). */
        NO_SUCH_OFFER
    }

    public record Result(Outcome outcome, Optional<Component> reason) {
        static Result of(Outcome outcome) {
            return new Result(outcome, Optional.empty());
        }
    }

    /** How many more times {@code player} may buy offer {@code index} before the shelf restocks; empty if unlimited. */
    public static Optional<Integer> left(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index) {
        if (index < 0 || index >= shelf.offers().size()) return Optional.empty();
        Shelf.Offer offer = shelf.offers().get(index);
        if (offer.limit().isEmpty()) return Optional.empty();
        long period = TradeClock.period(shelf.restockMillis());
        int bought = ShelfLedger.get(player.server).bought(shelfId, period, shelf.key(index), player.getUUID());
        return Optional.of(Math.max(0, offer.limit().get() - bought));
    }

    public static Result buy(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Result(Outcome.REFUSED, Optional.ofNullable(check.reason()));
        if (index < 0 || index >= shelf.offers().size()) return Result.of(Outcome.NO_SUCH_OFFER);
        Shelf.Offer offer = shelf.offers().get(index);
        if (!offer.shownTo(player)) return Result.of(Outcome.HIDDEN);
        long period = TradeClock.period(shelf.restockMillis());
        if (left(player, shelfId, shelf, index).map(n -> n <= 0).orElse(false)) return Result.of(Outcome.SOLD_OUT);
        for (Cost cost : offer.price()) {
            if (!cost.available()) return Result.of(Outcome.UNAVAILABLE);
        }
        for (Cost cost : offer.price()) {
            if (!cost.canPay(player)) return Result.of(Outcome.CANT_AFFORD);
        }

        try (Transaction tx = Transaction.begin(player)) {
            try {
                for (Cost cost : offer.price()) {
                    if (!cost.pay(player)) {
                        tx.rollback();
                        LOG.warn("{} could pay {} on {} but paying it failed; put back", player.getGameProfile().getName(),
                                cost.describe().getString(), shelfId);
                        return Result.of(Outcome.FAILED);
                    }
                }
                offer.reward().grant(player);
            } catch (RuntimeException e) {
                tx.rollback();
                LOG.error("Buying offer {} of {} failed for {}; put back", shelf.key(index), shelfId, player.getGameProfile().getName(), e);
                return Result.of(Outcome.FAILED);
            }
        }
        ShelfLedger.get(player.server).add(shelfId, period, shelf.key(index), player.getUUID(), 1);
        return Result.of(Outcome.BOUGHT);
    }
}
