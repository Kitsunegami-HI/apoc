package dev.apoc.trade.shelf;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

/**
 * Buying from a shelf, atomically: the price is paid and the goods are given, or neither happens. Several of one offer
 * are bought as one purchase: all of them or none, the whole price paid before any goods are given. An offer whose price
 * or goods a {@link Transaction} cannot undo is bought one at a time.
 *
 * <ol>
 *   <li>{@link PlayerActionEvent} {@code apoc_trade:buy}: another mod may refuse (a downed player, say).</li>
 *   <li>The offer must be stocked in this restock ({@link Shelf#stocked}), unlocked for the player, the count within its
 *   limit for this restock, every cost available
 *   here and payable once.</li>
 *   <li>Then, inside a {@link Transaction}: each cost is paid once per item bought, then the reward is given once per
 *   item. If a cost refuses (the player could pay for some but not all), or anything throws, the transaction puts the
 *   inventory, experience and account back and removes the items that were dropped meanwhile.</li>
 *   <li>Only a purchase that went through counts toward the limit.</li>
 * </ol>
 */
public final class ShelfTrade {
    private static final Logger LOG = LogUtils.getLogger();
    /** The action posted as a {@link PlayerActionEvent} before each purchase. */
    public static final ResourceLocation ACTION = ApocTrade.id("buy");
    /** The most bought in one purchase. */
    public static final int MAX_COUNT = 64;

    private ShelfTrade() {}

    public enum Outcome {
        BOUGHT,
        /** Another mod refused the action; nothing happened. */
        REFUSED,
        /** The offer's condition fails and it has no locked text: it is not offered to this player. */
        HIDDEN,
        /** The offer's condition fails; its locked text says why. */
        LOCKED,
        /** The player reached the offer's limit for this restock, or asked for more than is left. */
        SOLD_OUT,
        /** A cost cannot be paid here at all (money without a wallet, or the account is not usable here). */
        UNAVAILABLE,
        /** The player cannot pay the price (for that many). */
        CANT_AFFORD,
        /** Paying or giving failed part way; everything was put back. */
        FAILED,
        /** The shelf has no such offer (it changed since the screen was drawn), or the count is not 1 to 64. */
        NO_SUCH_OFFER,
        /** More than one of an offer that is bought one at a time ({@link Shelf.Offer#oneAtATime()}). */
        ONE_AT_A_TIME
    }

    public record Result(Outcome outcome, int count, Optional<Component> reason) {
        static Result of(Outcome outcome) {
            return new Result(outcome, 0, Optional.empty());
        }
    }

    /** How many more times {@code player} may buy offer {@code index} before the shelf restocks by the clock; empty if unlimited. */
    public static Optional<Integer> left(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index) {
        return left(player, shelfId, shelf, index, Restock.CLOCK);
    }

    /** How many more times {@code player} may buy offer {@code index} before the shelf restocks as {@code restock} says; empty if unlimited. */
    public static Optional<Integer> left(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index, Restock restock) {
        if (index < 0 || index >= shelf.offers().size()) return Optional.empty();
        Shelf.Offer offer = shelf.offers().get(index);
        if (offer.limit().isEmpty()) return Optional.empty();
        int bought = ShelfLedger.get(player.server).bought(shelfId, restock.period(shelf), shelf.key(index), player.getUUID());
        return Optional.of(Math.max(0, offer.limit().get() - bought));
    }

    public static Result buy(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index) {
        return buy(player, shelfId, shelf, index, 1);
    }

    /** Buys {@code count} of offer {@code index} from a shelf that restocks by the clock. */
    public static Result buy(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index, int count) {
        return buy(player, shelfId, shelf, index, count, Restock.CLOCK);
    }

    /** Buys {@code count} of offer {@code index}, counted against its limit until the shelf restocks as {@code restock} says. */
    public static Result buy(ServerPlayer player, ResourceLocation shelfId, Shelf shelf, int index, int count, Restock restock) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return new Result(Outcome.REFUSED, 0, Optional.ofNullable(check.reason()));
        if (index < 0 || index >= shelf.offers().size() || count < 1 || count > MAX_COUNT) return Result.of(Outcome.NO_SUCH_OFFER);
        long period = restock.period(shelf);
        // Not stocked this time (its chance did not come up): the shelf has no such offer until it restocks.
        if (!shelf.stocked(shelfId, index, period)) return Result.of(Outcome.NO_SUCH_OFFER);
        Shelf.Offer offer = shelf.offers().get(index);
        // The condition first: a hidden offer answers HIDDEN to anything, so a made-up request learns nothing about it.
        if (!offer.unlockedFor(player)) {
            return offer.lockedReason().isPresent() ? new Result(Outcome.LOCKED, 0, offer.lockedReason()) : Result.of(Outcome.HIDDEN);
        }
        if (count > 1 && offer.oneAtATime()) return Result.of(Outcome.ONE_AT_A_TIME);
        if (left(player, shelfId, shelf, index, restock).map(n -> n < count).orElse(false)) return Result.of(Outcome.SOLD_OUT);
        Outcome paid = pay(player, offer.price(), count, () -> {
            for (int n = 0; n < count; n++) offer.reward().grant(player);
        }, count + " of offer " + shelf.key(index) + " of " + shelfId);
        if (paid != Outcome.BOUGHT) return Result.of(paid);
        ShelfLedger.get(player.server).add(shelfId, period, shelf.key(index), player.getUUID(), count);
        return new Result(Outcome.BOUGHT, count, Optional.empty());
    }

    /** Pays {@code price}, all of it, or nothing: and then why not. {@code what} is what it is for, in the log. */
    public static Optional<Component> pay(ServerPlayer player, List<Cost> price, String what) {
        return switch (pay(player, price, 1, () -> {}, what)) {
            case BOUGHT -> Optional.empty();
            case UNAVAILABLE -> Optional.of(Component.translatable("apoc_trade.shelf.outcome.unavailable"));
            case CANT_AFFORD -> Optional.of(Component.translatable("apoc_trade.shelf.outcome.cant_afford"));
            default -> Optional.of(Component.translatable("apoc_trade.shelf.outcome.failed"));
        };
    }

    /** Pays {@code price} {@code count} times, then gives {@code goods}; if any of it fails, none of it happened. */
    private static Outcome pay(ServerPlayer player, List<Cost> price, int count, Runnable goods, String what) {
        for (Cost cost : price) {
            if (!cost.available()) return Outcome.UNAVAILABLE;
        }
        for (Cost cost : price) {
            if (!cost.canPay(player)) return Outcome.CANT_AFFORD;
        }
        try (Transaction tx = Transaction.begin(player)) {
            try {
                // Every item's price first, then every item's goods: nothing is given until all is paid.
                for (int n = 0; n < count; n++) {
                    for (Cost cost : price) {
                        if (cost.pay(player)) continue;
                        // Enough for some of them, not for all: nothing bought.
                        boolean shortOf = n > 0 && !cost.canPay(player);
                        tx.rollback();
                        if (shortOf) return Outcome.CANT_AFFORD;
                        LOG.warn("{} could pay {} for {} but paying it failed; put back", player.getGameProfile().getName(),
                                cost.describe().getString(), what);
                        return Outcome.FAILED;
                    }
                }
                goods.run();
            } catch (RuntimeException e) {
                tx.rollback();
                LOG.error("Buying {} failed for {}; put back", what, player.getGameProfile().getName(), e);
                return Outcome.FAILED;
            }
        }
        return Outcome.BOUGHT;
    }
}
