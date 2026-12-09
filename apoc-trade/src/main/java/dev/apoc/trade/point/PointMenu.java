package dev.apoc.trade.point;

import dev.apoc.trade.TradeClock;
import dev.apoc.trade.net.TradePayloads;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;

/**
 * A trade point's menu: open while the player stays by the point, carrying a view of what the point offers ({@code V},
 * worked out on the server) to the client's screen, which draws it with apoc-ui. The player's 36 inventory slots are
 * the menu's slots 0–35 (the same numbers as in {@code Inventory}), so the server keeps the client's copy of the
 * inventory up to date while the menu is open; nothing can be clicked or moved through the menu. The player acts through
 * the trade payloads, which name an offer or inventory slots, and the server checks them against what it sent.
 *
 * <p>The view goes with the menu when it opens and again whenever it changes: after an action, and when a periodic
 * check (every {@link #REFRESH_TICKS}) finds it different (a restock, money paid in, the inventory changed).
 */
public abstract class PointMenu<V> extends AbstractContainerMenu {
    /** Ticks between checks whether the view changed. */
    public static final int REFRESH_TICKS = 10;
    public static final int INVENTORY_SLOTS = 36;

    /** The player using it; null on the client. */
    @Nullable
    protected final ServerPlayer viewer;
    @Nullable
    protected final GlobalPos at;
    @Nullable
    protected final TradePoints.Point point;
    private final StreamCodec<RegistryFriendlyByteBuf, V> codec;
    private V view;
    private byte[] sent = new byte[0];
    private int ticks;
    private boolean dirty;
    /** Client: bumped each time a new view arrives, so the screen knows to look again. */
    private int version;
    /** Client: the server's clock ({@code TradeClock.millis()}) less this one, when the last view came. */
    private long clockOffset;

    /** On the server; the first view is worked out by {@link #firstView()} when the menu opens. */
    protected PointMenu(MenuType<?> type, int containerId, ServerPlayer viewer, GlobalPos at, TradePoints.Point point,
                        StreamCodec<RegistryFriendlyByteBuf, V> codec) {
        super(type, containerId);
        this.viewer = viewer;
        this.at = at;
        this.point = point;
        this.codec = codec;
        addInventory(viewer.getInventory());
    }

    /** On the client, with the view the server sent along and the server's clock when it did. */
    protected PointMenu(MenuType<?> type, int containerId, Inventory inventory, StreamCodec<RegistryFriendlyByteBuf, V> codec, V view,
                        long serverTime) {
        super(type, containerId);
        this.viewer = null;
        this.at = null;
        this.point = null;
        this.codec = codec;
        this.view = view;
        this.clockOffset = serverTime - System.currentTimeMillis();
        addInventory(inventory);
    }

    private void addInventory(Inventory inventory) {
        for (int i = 0; i < INVENTORY_SLOTS; i++) addSlot(new Slot(inventory, i, 0, 0));
    }

    /** What the screen shows now. */
    public V view() {
        return view;
    }

    /** Client: how many views have arrived (the screen looks again when it changes). */
    public int version() {
        return version;
    }

    /** Client: a new view from the server, sent at {@code serverTime} on its clock. */
    public void receive(V newView, long serverTime) {
        view = newView;
        clockOffset = serverTime - System.currentTimeMillis();
        version++;
    }

    /** Client: what the server's clock reads now, as near as the last view tells. */
    public long serverNow() {
        return System.currentTimeMillis() + clockOffset;
    }

    /** Server: works out the view now. */
    protected abstract V build();

    /** Server: writes the first view (and the server's clock) into the packet that opens the menu. */
    public void writeFirstView(RegistryFriendlyByteBuf buf) {
        view = build();
        sent = encode(view);
        buf.writeLong(TradeClock.millis());
        codec.encode(buf, view);
    }

    /** Server: works out the first view without sending it. */
    private void primeView() {
        view = build();
        sent = encode(view);
    }

    /** Server: what builds the menu for a container id. */
    @FunctionalInterface
    public interface Factory {
        PointMenu<?> create(int containerId);
    }

    /**
     * Opens a menu for {@code player}, with its first view in the packet. A connection without NeoForge's channel for
     * that (the GameTests' fake players; a real client always has it, apoc-trade being installed) gets the menu without
     * the view.
     */
    public static void open(ServerPlayer player, Component title, Factory factory) {
        PointMenu<?>[] made = new PointMenu<?>[1];
        SimpleMenuProvider provider = new SimpleMenuProvider((id, inventory, p) -> made[0] = factory.create(id), title);
        if (player.connection != null && player.connection.hasChannel(AdvancedOpenScreenPayload.TYPE)) {
            player.openMenu(provider, buf -> made[0].writeFirstView(buf));
        } else {
            player.openMenu(provider);
            if (made[0] != null) made[0].primeView();
        }
    }

    /** Server: send a new view at the next tick (after an action). */
    public void markDirty() {
        dirty = true;
    }

    /** Server: works out the view and sends it if it changed. */
    public void refresh() {
        if (viewer == null) return;
        V next = build();
        byte[] bytes = encode(next);
        view = next;
        if (Arrays.equals(bytes, sent)) return;
        sent = bytes;
        TradePayloads.sendView(viewer, this, bytes);
    }

    private byte[] encode(V v) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), viewer.registryAccess());
        try {
            codec.encode(buf, v);
            byte[] out = new byte[buf.readableBytes()];
            buf.readBytes(out);
            return out;
        } finally {
            buf.release();
        }
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer == null) return;
        if (dirty || ++ticks >= REFRESH_TICKS) {
            ticks = 0;
            dirty = false;
            refresh();
        }
    }

    /** Nothing moves through a trade point's menu: its screens act through the trade payloads. */
    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {}

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return false;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return false;
    }

    /** Open while the player stays within 8 blocks of the point and the point still opens this. */
    @Override
    public boolean stillValid(Player player) {
        if (viewer == null || at == null || point == null) return true;
        if (!player.level().dimension().equals(at.dimension())) return false;
        if (player.distanceToSqr(Vec3.atCenterOf(at.pos())) > 64) return false;
        return TradePoints.get(viewer.server).at(at).filter(point::equals).isPresent();
    }

    public StreamCodec<RegistryFriendlyByteBuf, V> codec() {
        return codec;
    }
}
