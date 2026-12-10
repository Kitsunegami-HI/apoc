package dev.apoc.trade.recycler;

import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeMenus;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.wallet.Mailbox;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/**
 * A recycler's menu. The screen lets the player pick inventory slots (dragged or clicked into its bin) and shows what
 * each fetches; selling sends the slots and the total shown ({@link TradePayloads.Recycle}), and {@link #recycle}
 * sells them in one go, if the total is still right.
 */
public final class RecyclerMenu extends PointMenu<RecyclerView> {
    /** Server: the recycler profile's id; null on the client. */
    @Nullable
    private final ResourceLocation profileId;

    private RecyclerMenu(int containerId, ServerPlayer viewer, GlobalPos at, TradePoints.Point point) {
        super(TradeMenus.RECYCLER.get(), containerId, viewer, near(at, point), RecyclerView.STREAM_CODEC);
        this.profileId = point.id();
    }

    /** On the client. */
    public RecyclerMenu(int containerId, Inventory inventory, RecyclerView view, long serverTime) {
        super(TradeMenus.RECYCLER.get(), containerId, inventory, RecyclerView.STREAM_CODEC, view, serverTime);
        this.profileId = null;
    }

    public static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        PointMenu.open(player, Component.translatable("apoc_trade.recycler.title"), id -> new RecyclerMenu(id, player, at, point));
    }

    private Optional<RecyclerProfile> profile() {
        return RecyclerProfile.LOADER.get(profileId);
    }

    @Override
    protected RecyclerView build() {
        return RecyclerView.build(viewer, profileId, profile().orElse(null));
    }

    /** Sells inventory slots {@code slots} if that fetches {@code expected}, and tells the player how it went. */
    public Recycling.Result recycle(List<Integer> slots, long expected) {
        markDirty();
        Optional<RecyclerProfile> profile = profile();
        if (profile.isEmpty()) {
            TradePayloads.notice(viewer, this, false, Component.translatable("apoc_trade.recycler.missing", profileId.toString()));
            return new Recycling.Result(Recycling.Outcome.NOTHING, 0, 0, Optional.empty());
        }
        Recycling.Result r = Recycling.sell(viewer, profile.get(), slots, expected);
        Component text = switch (r.outcome()) {
            case SOLD -> Component.translatable("apoc_trade.recycler.sold", r.taken(), Mailbox.money(r.paid()));
            case REFUSED -> r.reason().orElse(Component.translatable("apoc_trade.refused"));
            case NOTHING -> Component.translatable("apoc_trade.recycler.nothing");
            case CAP_REACHED -> Component.translatable("apoc_trade.recycler.cap_reached");
            case FAILED -> Component.translatable("apoc_trade.recycler.failed");
            case BAD_SLOTS, CHANGED -> Component.translatable("apoc_trade.recycler.changed");
        };
        TradePayloads.notice(viewer, this, r.outcome() == Recycling.Outcome.SOLD, text);
        return r;
    }
}
