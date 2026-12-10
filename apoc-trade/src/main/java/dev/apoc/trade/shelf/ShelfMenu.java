package dev.apoc.trade.shelf;

import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeMenus;
import dev.apoc.trade.point.TradePoints;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/**
 * A shelf's menu. A purchase names the offer by its key and a count, with the generation of the data the screen was
 * drawn from ({@link TradePayloads.Buy}); after a {@code /reload} that changed the shelf, an old screen's purchase is
 * refused and the screen redrawn, so nobody pays a price they did not see.
 */
public final class ShelfMenu extends PointMenu<ShelfView> {
    /** Server: the shelf's id; null on the client. */
    @Nullable
    private final ResourceLocation shelf;
    /** Server: the shelf data the last view was drawn from, and how many times that has changed. */
    @Nullable
    private Shelf shown;
    private int generation;

    private ShelfMenu(int containerId, ServerPlayer viewer, ResourceLocation shelf, Predicate<ServerPlayer> valid) {
        super(TradeMenus.SHELF.get(), containerId, viewer, valid, ShelfView.STREAM_CODEC);
        this.shelf = shelf;
    }

    /** On the client. */
    public ShelfMenu(int containerId, Inventory inventory, ShelfView view, long serverTime) {
        super(TradeMenus.SHELF.get(), containerId, inventory, ShelfView.STREAM_CODEC, view, serverTime);
        this.shelf = null;
    }

    public static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        open(player, point.id(), near(at, point));
    }

    /** Opens {@code shelf} for {@code player}, until {@code valid} says no. */
    public static void open(ServerPlayer player, ResourceLocation shelf, Predicate<ServerPlayer> valid) {
        Component title = Shelf.LOADER.get(shelf).flatMap(Shelf::title).orElse(Component.translatable("apoc_trade.shelf.title"));
        PointMenu.open(player, title, id -> new ShelfMenu(id, player, shelf, valid));
    }

    @Override
    protected ShelfView build() {
        Shelf current = Shelf.LOADER.get(shelf).orElse(null);
        if (current != shown) {
            shown = current;
            generation++;
        }
        return ShelfView.build(viewer, shelf, current, generation);
    }

    /**
     * Buys {@code count} of the offer under {@code key}, if the screen was drawn from the shelf as it is now, and tells
     * the player how it went.
     */
    public ShelfTrade.Result buy(int drawnFrom, String key, int count) {
        markDirty();
        Shelf current = Shelf.LOADER.get(shelf).orElse(null);
        if (current == null || current != shown || drawnFrom != generation) {
            TradePayloads.notice(viewer, this, false, Component.translatable("apoc_trade.shelf.changed"));
            return new ShelfTrade.Result(ShelfTrade.Outcome.NO_SUCH_OFFER, 0, java.util.Optional.empty());
        }
        int index = current.indexOf(key);
        ShelfTrade.Result r = ShelfTrade.buy(viewer, shelf, current, index, count);
        Component text = switch (r.outcome()) {
            case BOUGHT -> Component.translatable("apoc_trade.shelf.bought", r.count(), current.offers().get(index).iconStack().getHoverName());
            case REFUSED -> r.reason().orElse(Component.translatable("apoc_trade.refused"));
            case LOCKED -> r.reason().orElse(Component.translatable("apoc_trade.shelf.outcome.hidden"));
            case HIDDEN -> Component.translatable("apoc_trade.shelf.outcome.hidden");
            case SOLD_OUT -> Component.translatable("apoc_trade.shelf.outcome.sold_out");
            case UNAVAILABLE -> Component.translatable("apoc_trade.shelf.outcome.unavailable");
            case CANT_AFFORD -> Component.translatable("apoc_trade.shelf.outcome.cant_afford");
            case FAILED -> Component.translatable("apoc_trade.shelf.outcome.failed");
            case NO_SUCH_OFFER -> Component.translatable("apoc_trade.shelf.outcome.no_such_offer");
            case ONE_AT_A_TIME -> Component.translatable("apoc_trade.shelf.outcome.one_at_a_time");
        };
        TradePayloads.notice(viewer, this, r.outcome() == ShelfTrade.Outcome.BOUGHT, text);
        return r;
    }

    /** Server: which load of the shelf data the current view shows. */
    public int generation() {
        return generation;
    }
}
