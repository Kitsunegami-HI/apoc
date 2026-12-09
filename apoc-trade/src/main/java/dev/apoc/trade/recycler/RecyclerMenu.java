package dev.apoc.trade.recycler;

import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.Icons;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A recycler's screen: two rows to put scrap in, and a bottom row with the recycler's emblem, today's limit, the sell
 * button and the balance. What is left in the rows when the screen closes goes back to the player.
 */
public final class RecyclerMenu extends PointMenu {
    /** Menu slots 0..17 take the scrap. */
    public static final int INPUT_SLOTS = 18;
    public static final int POINT = 18;
    public static final int INFO = 19;
    public static final int SELL = 22;
    public static final int BALANCE = 26;

    private final SimpleContainer input = new SimpleContainer(INPUT_SLOTS);
    private final SimpleContainer controls = new SimpleContainer(9);
    /** The profile and total the sell button was last drawn with: a sale goes through only at that price. */
    private @Nullable RecyclerProfile shownProfile;
    private long shownTotal;

    private RecyclerMenu(int containerId, ServerPlayer viewer, GlobalPos at, TradePoints.Point point) {
        super(containerId, viewer, 3, at, point);
        for (int i = 0; i < INPUT_SLOTS; i++) addTop(input, i, i, false);
        for (int i = 0; i < 9; i++) addTop(controls, i, INPUT_SLOTS + i, true);
        addPlayerInventory(viewer.getInventory());
        input.addListener(c -> refresh());
        refresh();
    }

    public static void open(ServerPlayer player, GlobalPos at, TradePoints.Point point) {
        PointMenu.open(player, Component.translatable("apoc_trade.recycler.title"), id -> new RecyclerMenu(id, player, at, point));
    }

    private Optional<RecyclerProfile> profile() {
        return RecyclerProfile.LOADER.get(point.id());
    }

    /** Redraws the bottom row from what is in the rows above now. */
    private void refresh() {
        for (int i = 0; i < 9; i++) controls.setItem(i, Icons.filler());
        long cap = TradeConfig.rules().recyclerDailyCap();
        long capLeft = Recycling.capLeft(viewer);
        controls.setItem(POINT - INPUT_SLOTS, Icons.named(TradeIcon.POINT, Component.translatable("apoc_trade.recycler.title"), List.of()));
        controls.setItem(INFO - INPUT_SLOTS, Icons.named(TradeIcon.INFO, Component.translatable("apoc_trade.recycler.info"), List.of(
                Icons.line(Component.translatable("apoc_trade.recycler.cap_left", Mailbox.money(capLeft), Mailbox.money(cap)), ChatFormatting.GRAY),
                Icons.line(Component.translatable("apoc_trade.recycler.how"), ChatFormatting.DARK_GRAY))));
        long balance = Accounts.get(viewer.server).total(viewer.getUUID());
        controls.setItem(BALANCE - INPUT_SLOTS, Icons.named(TradeIcon.BALANCE,
                Component.translatable("apoc_trade.balance", Mailbox.money(balance)), List.of()));
        controls.setItem(SELL - INPUT_SLOTS, sellButton(capLeft));
    }

    private ItemStack sellButton(long capLeft) {
        Optional<RecyclerProfile> profile = profile();
        shownProfile = profile.orElse(null);
        shownTotal = 0;
        if (profile.isEmpty()) {
            return Icons.named(TradeIcon.MISSING, Component.translatable("apoc_trade.recycler.missing", point.id().toString()), List.of());
        }
        Recycling.Quote q = quote(profile.get(), capLeft);
        shownTotal = q.total();
        List<Component> lore = new ArrayList<>();
        if (q.taken() > 0) lore.add(Icons.line(Component.translatable("apoc_trade.recycler.sell.items", q.taken()), ChatFormatting.GRAY));
        if (q.left() > 0) lore.add(Icons.line(Component.translatable("apoc_trade.recycler.sell.left", q.left()), ChatFormatting.DARK_GRAY));
        if (q.total() > 0) {
            return Icons.named(TradeIcon.SELL, Component.translatable("apoc_trade.recycler.sell", Mailbox.money(q.total())), lore);
        }
        String key = q.anySellable() ? "apoc_trade.recycler.cap_reached" : "apoc_trade.recycler.nothing";
        return Icons.named(TradeIcon.UNAVAILABLE, Component.translatable(key), lore);
    }

    private Recycling.Quote quote(RecyclerProfile profile, long capLeft) {
        List<ItemStack> stacks = new ArrayList<>(INPUT_SLOTS);
        for (int i = 0; i < INPUT_SLOTS; i++) stacks.add(input.getItem(i));
        return Recycling.quote(profile, stacks, capLeft);
    }

    @Override
    protected void onButton(int slot, boolean shift, ServerPlayer player) {
        if (slot != SELL) return;
        Optional<RecyclerProfile> profile = profile();
        if (profile.isEmpty() && shownProfile == null) return;
        if (profile.isEmpty() || profile.get() != shownProfile
                || quote(profile.get(), Recycling.capLeft(player)).total() != shownTotal) {
            // The prices (a /reload) or today's limit changed since the button was drawn: show the new offer, sell nothing.
            refresh();
            player.sendSystemMessage(Component.translatable("apoc_trade.recycler.changed").withStyle(ChatFormatting.RED));
            return;
        }
        Recycling.Result r = Recycling.sell(player, profile.get(), input);
        switch (r.outcome()) {
            case SOLD -> player.sendSystemMessage(Component.translatable("apoc_trade.recycler.sold", r.taken(), Mailbox.money(r.paid())));
            case REFUSED -> player.sendSystemMessage(r.reason().orElse(Component.translatable("apoc_trade.refused")).copy().withStyle(ChatFormatting.RED));
            case CAP_REACHED -> player.sendSystemMessage(Component.translatable("apoc_trade.recycler.cap_reached").withStyle(ChatFormatting.RED));
            case NOTHING -> player.sendSystemMessage(Component.translatable("apoc_trade.recycler.nothing").withStyle(ChatFormatting.RED));
            case FAILED -> player.sendSystemMessage(Component.translatable("apoc_trade.recycler.failed").withStyle(ChatFormatting.RED));
        }
        refresh();
    }

    /** Shift-click moves between the scrap rows and the player's inventory; the bottom row never moves. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || slot instanceof LockedSlot) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int playerStart = playerSlotsStart();
        if (index < INPUT_SLOTS) {
            if (!moveItemStackTo(stack, playerStart, playerStart + 36, true)) return ItemStack.EMPTY;
        } else if (index >= playerStart) {
            if (!moveItemStackTo(stack, 0, INPUT_SLOTS, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        clearContainer(player, input);
    }

    /** The scrap rows, for GameTests. */
    public SimpleContainer input() {
        return input;
    }
}
