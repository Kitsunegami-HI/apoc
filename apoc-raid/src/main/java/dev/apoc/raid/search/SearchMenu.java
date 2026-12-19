package dev.apoc.raid.search;

import dev.apoc.lib.service.CarriedSlots;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.Worn;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The screen of a {@link Searchable}: its slots above, in one to six rows, the player's inventory below, and right of
 * them the rig and the backpack the player wears ({@link CarriedSlots}). Things only come out: nothing can be put into its
 * slots, by hand, shift-click, drag or swap; what is taken goes into the player's slots as they choose, or by shift-click
 * as a pickup would go (stacks of it topped up first, then the inventory's, the rig's, the backpack's empty slots). A slot the player cannot see into yet (see
 * {@link SearchState}) reaches the client as hidden, with nothing in it, and cannot be taken; the client learns which
 * slots are hidden, which one is being searched and how far, through data slots. The search moves as the server sends
 * the menu's changes, once each tick while it is open.
 */
public final class SearchMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocRaid.MODID);
    /**
     * One menu type per row count, {@code apoc_raid:search_9x<rows>}, as vanilla has one per chest size: the open-screen
     * packet then carries no extra data (which needs a NeoForge channel that GameTest players do not have).
     */
    public static final List<Supplier<MenuType<SearchMenu>>> TYPES = IntStream.rangeClosed(1, SearchState.MAX_SLOTS / 9)
            .mapToObj(SearchMenu::registerType).toList();

    /** Hidden slots as bits, 16 to a data slot (the protocol sends data slots as shorts). */
    private static final int MASK_WORDS = (SearchState.MAX_SLOTS + 15) / 16;

    /** Where the slots are, 18 pixels each: the container's rows, the line over the inventory, the inventory, the hotbar. */
    private static final int SLOT = 18, LABEL = 11, GAP = 4;
    public static final int WIDTH = 9 * SLOT;

    private final int rows;
    private final CarriedSlots carried;
    private final @Nullable Searchable target;
    private final @Nullable ServerPlayer player;
    private final @Nullable View view;
    private final DataSlot[] hidden = new DataSlot[MASK_WORDS];
    private final DataSlot cursor = DataSlot.standalone();
    private final DataSlot progress = DataSlot.standalone();

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    private static Supplier<MenuType<SearchMenu>> registerType(int rows) {
        // On the client, from the open-screen packet: the type says how many rows.
        return MENUS.register("search_9x" + rows,
                () -> new MenuType<>((id, inventory) -> new SearchMenu(id, inventory, rows, null, null), FeatureFlags.DEFAULT_FLAGS));
    }

    /** On the server, for {@code player} (the two are null only on the client). Open it with {@link #open}. */
    private SearchMenu(int id, Inventory inventory, int rows, @Nullable Searchable target, @Nullable ServerPlayer player) {
        super(TYPES.get(rows - 1).get(), id);
        this.rows = rows;
        this.target = target;
        this.player = player;
        this.view = target == null || player == null ? null : new View(target, player);
        Container container = view == null ? new SimpleContainer(this.rows * 9) : view;
        for (int i = 0; i < rows * 9; i++) addSlot(new SearchSlot(container, i, i % 9 * SLOT + 1, i / 9 * SLOT + 1));
        int inventoryY = labelY(rows) + LABEL, hotbarY = height(rows) - SLOT;
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i + 9, i % 9 * SLOT + 1, inventoryY + i / 9 * SLOT + 1));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, i * SLOT + 1, hotbarY + 1));
        carried = CarriedSlots.add(Worn.query(), inventory.player, slots.size(), WIDTH, this::addSlot);
        for (int i = 0; i < MASK_WORDS; i++) hidden[i] = addDataSlot(DataSlot.standalone());
        addDataSlot(cursor);
        addDataSlot(progress);
        if (target != null) {
            target.search().opened(this);
            updateData();
        }
    }

    /** Opens {@code target} for {@code player}, with as many rows as its slots fill. */
    public static void open(ServerPlayer player, Searchable target, Component title) {
        int rows = Math.clamp((target.search().size() + 8) / 9, 1, SearchState.MAX_SLOTS / 9);
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new SearchMenu(id, inventory, rows, target, player), title));
    }

    /** Where the line over the inventory is, under {@code rows} rows. */
    public static int labelY(int rows) {
        return rows * SLOT + GAP;
    }

    /** How high all the slots are, with {@code rows} rows. */
    public static int height(int rows) {
        return labelY(rows) + LABEL + 3 * SLOT + GAP + SLOT;
    }

    /** What is open; null on the client. */
    public @Nullable Searchable target() {
        return target;
    }

    public int rows() {
        return rows;
    }

    /** The rig's and the backpack's slots, after the inventory's. */
    public CarriedSlots carried() {
        return carried;
    }

    /** Whether slot {@code slot} of the container holds something the player cannot see yet. */
    public boolean isHidden(int slot) {
        if (slot < 0 || slot >= rows * 9) return false;
        return ((hidden[slot / 16].get() & 0xFFFF) >> (slot % 16) & 1) != 0;
    }

    /** The container slot being searched, or -1. */
    public int searchCursor() {
        return cursor.get();
    }

    /** How far the slot being searched is, 0-1. */
    public float searchProgress() {
        return Math.clamp(progress.get() / 1000f, 0, 1);
    }

    /** The player this menu was opened for; server side only. */
    ServerPlayer player() {
        if (player == null) throw new IllegalStateException("client-side search menu");
        return player;
    }

    @Override
    public void broadcastChanges() {
        if (target != null && player != null) {
            SearchState search = target.search();
            if (search.advance(player.serverLevel().getGameTime(), search.searchers())) target.searchChanged();
            updateData();
        }
        super.broadcastChanges();
    }

    private void updateData() {
        SearchState search = target.search();
        int[] words = new int[MASK_WORDS];
        for (int i = 0; i < rows * 9; i++) {
            if (i < search.size() && !search.visibleTo(i, player)) words[i / 16] |= 1 << (i % 16);
        }
        for (int w = 0; w < MASK_WORDS; w++) hidden[w].set((short) words[w]);
        cursor.set(search.cursor());
        progress.set(Math.round(search.progress() * 1000));
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (target != null && this.player != null) {
            target.search().closed(this);
            target.closedBy(this.player);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return target == null || target.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        int containerSlots = rows * 9;
        // Shift-clicking in the player's slots (the inventory, the rig, the backpack) moves nothing: these containers only give.
        if (index >= containerSlots) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack moved = stack.copy();
        // The inventory's as vanilla does from a chest, the hotbar's last first; then the rig's and the backpack's.
        IntStream inventory = IntStream.iterate(containerSlots + 35, i -> i >= containerSlots, i -> i - 1);
        if (!carried.moveIn(stack, slots, inventory, i -> moveItemStackTo(stack, i, i + 1, false))) return ItemStack.EMPTY;
        // The move shrank the stack where it lies, past the view's removeItem: tell the target here.
        if (target != null && this.player != null) target.taken(this.player, moved.copyWithCount(moved.getCount() - stack.getCount()));
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return moved;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return !(slot instanceof SearchSlot);
    }

    /** A container slot: never takes anything in; gives only what the player can see. */
    private final class SearchSlot extends Slot {
        SearchSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return view != null ? view.visible(getContainerSlot()) : !isHidden(getContainerSlot());
        }
    }

    /** The searched thing as one player sees it: hidden slots read as empty and cannot be changed. */
    private static final class View implements Container {
        private final Searchable target;
        private final ServerPlayer player;

        View(Searchable target, ServerPlayer player) {
            this.target = target;
            this.player = player;
        }

        private boolean visible(int slot) {
            SearchState search = target.search();
            return slot < search.size() && search.visibleTo(slot, player);
        }

        @Override
        public int getContainerSize() {
            return SearchState.MAX_SLOTS;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < target.search().size(); i++) {
                if (!getItem(i).isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return visible(slot) ? target.search().item(slot) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            if (!visible(slot) || amount <= 0) return ItemStack.EMPTY;
            ItemStack taken = target.search().item(slot).split(amount);
            if (!taken.isEmpty()) {
                target.searchChanged();
                target.taken(player, taken);
            }
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            if (!visible(slot)) return ItemStack.EMPTY;
            ItemStack taken = target.search().item(slot);
            target.search().setItem(slot, ItemStack.EMPTY);
            if (!taken.isEmpty()) target.taken(player, taken);
            return taken;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (!visible(slot)) return;
            ItemStack was = target.search().item(slot);
            target.search().setItem(slot, stack);
            target.searchChanged();
            if (!was.isEmpty() && stack.getCount() < was.getCount()) target.taken(player, was);
        }

        @Override
        public void setChanged() {
            target.searchChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return target.stillValid(player);
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return false;
        }

        @Override
        public void clearContent() {}
    }
}
