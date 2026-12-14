package dev.apoc.gear.loadout;

import com.mojang.datafixers.util.Pair;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.mixin.CraftingMenuAccess;
import dev.apoc.lib.service.SecureStorage;
import dev.apoc.lib.tag.ApocTags;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

/**
 * The inventory screen's menu, in vanilla's inventory's place (design doc: decision 80). Left, the body and around it
 * what is worn: head, eyes, face, chest, legs, feet; rig, backpack, off hand. Then the chest rig's slots, and under them
 * the secure box (apoc-raid's, through the lib). Then the backpack: the inventory's open rows and after them the
 * backpack's own slots, one block. The hotbar under it; a 2x2 crafting grid under the body.
 *
 * <p>Its slots are the same on both sides, as many as there could be; those not in use now (no rig, a smaller backpack,
 * locked rows, the secure box's unused slots) are inactive: not drawn, taking nothing.
 */
public final class LoadoutMenu extends AbstractContainerMenu {
    public static final Component TITLE = Component.translatable("apoc_gear.loadout");

    /** Where things are, in pixels from the top left, a slot's frame 18 square; the item sits one pixel in. */
    public static final int SLOT = 18, TOP = 11;
    public static final int WORN_X = 0, BODY_X = 19, BODY_W = 52, WORN_RIGHT_X = 72;
    public static final int RIG_X = 98, RIG_COLUMNS = 4;
    public static final int SECURE_LABEL_Y = 71, SECURE_Y = 82, SECURE_COLUMNS = 3;
    public static final int PACK_X = 178, PACK_COLUMNS = 9;
    public static final int HOTBAR_Y = 143;
    public static final int CRAFT_X = 19, CRAFT_Y = 125, RESULT_X = 75, RESULT_Y = 134;
    public static final int BUTTONS_X = 98, BUTTONS_Y = 143;
    public static final int WIDTH = PACK_X + PACK_COLUMNS * SLOT, HEIGHT = HOTBAR_Y + SLOT;

    /**
     * The slots, in order: the crafting result (first: vanilla's crafting code sends it as slot 0), the grid, armour (head,
     * chest, legs, feet), gear ({@link GearSlot}), off hand, ...
     */
    public static final int RESULT = 0, CRAFT = 1, ARMOUR = 5, GEAR = 9, OFFHAND = 13;
    /** ...the inventory's 27, the backpack's, the rig's, the secure box's, the hotbar. */
    public static final int MAIN = 14, PACK = MAIN + 27, RIG = PACK + Carrier.MAX_BACKPACK, SECURE = RIG + Carrier.MAX_RIG,
            HOTBAR = SECURE + 9, END = HOTBAR + 9;
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** Rows of the left column, top down: head, eyes, face, chest, legs, feet. */
    private static final int[] WORN_ROW = {0, 3, 4, 5};
    private static final int[] GEAR_ROW = {1, 2, 0, 1};
    private static final ResourceLocation[] WORN_ICON = {InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS};

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocGear.MODID);
    public static final Supplier<MenuType<LoadoutMenu>> TYPE = MENUS.register("loadout",
            () -> new MenuType<>(LoadoutMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private final Player owner;
    /** How many rows of the inventory are open, as it was made: the backpack's slots are drawn after them. */
    public final int openRows;
    /** 1 while the secure box may be used (nothing refused it as the menu opened). */
    private final DataSlot secure = DataSlot.standalone();
    private final CraftingContainer craft = new TransientCraftingContainer(this, 2, 2);
    private final ResultContainer result = new ResultContainer();

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    /** Opens {@code player}'s, in place of the vanilla inventory. */
    public static void open(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu) return;
        // What is on the cursor or in the vanilla inventory's crafting grid goes back first, as when it closes.
        player.doCloseContainer();
        boolean secure = SecureStorage.get().mayOpen(player);
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new LoadoutMenu(id, inventory, secure), TITLE));
    }

    public LoadoutMenu(int id, Inventory inventory) {
        this(id, inventory, false);
    }

    private LoadoutMenu(int id, Inventory inventory, boolean secureOpen) {
        super(TYPE.get(), id);
        owner = inventory.player;
        openRows = GearConfig.openRows();
        secure.set(secureOpen ? 1 : 0);
        addDataSlot(secure);
        Gear gear = Gear.of(owner);
        addSlot(new ResultSlot(owner, craft, result, 0, at(RESULT_X), at(RESULT_Y)));
        for (int i = 0; i < 4; i++) addSlot(new Slot(craft, i, at(CRAFT_X + i % 2 * SLOT), at(CRAFT_Y + i / 2 * SLOT)));
        for (int i = 0; i < WORN.length; i++) addSlot(new WornSlot(inventory, WORN[i], at(WORN_X), at(TOP + WORN_ROW[i] * SLOT), WORN_ICON[i]));
        for (GearSlot slot : GearSlot.values()) {
            int x = slot == GearSlot.RIG || slot == GearSlot.BACKPACK ? WORN_RIGHT_X : WORN_X;
            addSlot(new GearItemSlot(owner, gear, slot, at(x), at(TOP + GEAR_ROW[slot.ordinal()] * SLOT)));
        }
        addSlot(new OffhandSlot(inventory, at(WORN_RIGHT_X), at(TOP + 2 * SLOT)));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, 9 + i, at(PACK_X + i % 9 * SLOT), at(TOP + i / 9 * SLOT)));
        for (int i = 0; i < Carrier.MAX_BACKPACK; i++) {
            addSlot(new CellSlot(owner, Carrier.Kind.BACKPACK, i, at(PACK_X + i % 9 * SLOT), at(TOP + (openRows + i / 9) * SLOT)));
        }
        for (int i = 0; i < Carrier.MAX_RIG; i++) {
            addSlot(new CellSlot(owner, Carrier.Kind.RIG, i, at(RIG_X + i % RIG_COLUMNS * SLOT), at(TOP + i / RIG_COLUMNS * SLOT)));
        }
        IItemHandlerModifiable box = SecureStorage.get().box(owner);
        if (box == null) box = new ItemStackHandler(9);
        for (int i = 0; i < 9; i++) {
            addSlot(new SecureSlot(box, i, at(RIG_X + i % SECURE_COLUMNS * SLOT), at(SECURE_Y + i / SECURE_COLUMNS * SLOT)));
        }
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, at(PACK_X + i * SLOT), at(HOTBAR_Y)));
    }

    /** Where the item of a slot whose frame is at {@code frame} sits. */
    private static int at(int frame) {
        return frame + 1;
    }

    public Player owner() {
        return owner;
    }

    /** Whether the secure box is drawn and used. */
    public boolean secureOpen() {
        return secure.get() == 1 && SecureStorage.get().usable() > 0;
    }

    /** It is laid out for the open rows it was made with: the config changed, it closes, to be opened again. */
    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && openRows == GearConfig.openRows();
    }

    @Override
    public void slotsChanged(Container container) {
        if (container == craft) CraftingMenuAccess.apoc_gear$changed(this, owner.level(), owner, craft, result, null);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        result.clearContent();
        if (!player.level().isClientSide) clearContainer(player, craft);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != result && super.canTakeItemForPickAll(stack, slot);
    }

    /**
     * Shift-click: what is worn, in the rig or the secure box, or crafted, into the backpack, then the hotbar; from the
     * backpack or the hotbar, onto the body if it is worn and that is free, else from one to the other.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack was = stack.copy();
        boolean moved;
        // The backpack worn is not moved into its own slots: it would be gone from them as it went in.
        int packEnd = index == GEAR + GearSlot.BACKPACK.ordinal() ? PACK : RIG;
        if (index == RESULT) {
            moved = then(moveItemStackTo(stack, MAIN, RIG, false), stack, HOTBAR, END, true);
            if (moved) slot.onQuickCraft(stack, was);
        } else if (index >= MAIN && index < RIG) {
            moved = wear(stack) || moveItemStackTo(stack, HOTBAR, END, false);
        } else if (index >= HOTBAR && index < END) {
            moved = wear(stack) || moveItemStackTo(stack, MAIN, RIG, false);
        } else {
            moved = then(moveItemStackTo(stack, MAIN, packEnd, false), stack, HOTBAR, END, false);
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY, was);
        else slot.setChanged();
        if (stack.getCount() == was.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        if (index == RESULT) player.drop(stack, false);
        return was;
    }

    /** Whether anything moved: {@code moved} already, or what is left of {@code stack} now into those slots. */
    private boolean then(boolean moved, ItemStack stack, int from, int to, boolean backwards) {
        return (!stack.isEmpty() && moveItemStackTo(stack, from, to, backwards)) || moved;
    }

    /** Onto the body, if it is something worn and its place is free. */
    private boolean wear(ItemStack stack) {
        EquipmentSlot equipment = owner.getEquipmentSlotForItem(stack);
        for (int i = 0; i < WORN.length; i++) {
            if (WORN[i] == equipment && into(stack, ARMOUR + i)) return true;
        }
        if (equipment == EquipmentSlot.OFFHAND && into(stack, OFFHAND)) return true;
        for (GearSlot gear : GearSlot.values()) {
            if (into(stack, GEAR + gear.ordinal())) return true;
        }
        return false;
    }

    private boolean into(ItemStack stack, int index) {
        Slot slot = slots.get(index);
        return !slot.hasItem() && slot.mayPlace(stack) && moveItemStackTo(stack, index, index + 1, false);
    }

    /** A slot for armour, as vanilla's inventory has them; a helmet over the face not while something is worn on it. */
    private static final class WornSlot extends Slot {
        private final Player owner;
        private final EquipmentSlot equipment;
        private final ResourceLocation icon;

        WornSlot(Inventory inventory, EquipmentSlot equipment, int x, int y, ResourceLocation icon) {
            super(inventory, 36 + equipment.getIndex(), x, y);
            this.owner = inventory.player;
            this.equipment = equipment;
            this.icon = icon;
        }

        @Override
        public void setByPlayer(ItemStack now, ItemStack was) {
            owner.onEquipItem(equipment, was, now);
            super.setByPlayer(now, was);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!stack.canEquip(equipment, owner)) return false;
            if (equipment != EquipmentSlot.HEAD) return true;
            Gear gear = Gear.of(owner);
            return !(stack.is(ApocTags.Items.COVERS_FACE) && under(gear.get(GearSlot.FACE)))
                    && !(stack.is(ApocTags.Items.COVERS_EYES) && under(gear.get(GearSlot.EYES)));
        }

        /** Whether {@code piece} is worn and would not go under a helmet that covers it. */
        private static boolean under(ItemStack piece) {
            return !piece.isEmpty() && !piece.is(ApocTags.Items.FITS_UNDER_VISOR);
        }

        @Override
        public boolean mayPickup(Player player) {
            ItemStack stack = getItem();
            return (stack.isEmpty() || player.isCreative() || !EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE))
                    && super.mayPickup(player);
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return Pair.of(InventoryMenu.BLOCK_ATLAS, icon);
        }
    }

    private static final class OffhandSlot extends Slot {
        private final Player owner;

        OffhandSlot(Inventory inventory, int x, int y) {
            super(inventory, Inventory.SLOT_OFFHAND, x, y);
            this.owner = inventory.player;
        }

        @Override
        public void setByPlayer(ItemStack now, ItemStack was) {
            owner.onEquipItem(EquipmentSlot.OFFHAND, was, now);
            super.setByPlayer(now, was);
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return Pair.of(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
        }
    }

    /** One of {@link GearSlot}'s: takes what it accepts, and not what something else worn covers. */
    private static final class GearItemSlot extends SlotItemHandler {
        private final Player owner;
        private final GearSlot slot;

        GearItemSlot(Player owner, Gear gear, GearSlot slot, int x, int y) {
            super(gear, slot.ordinal(), x, y);
            this.owner = owner;
            this.slot = slot;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (!slot.accepts(stack) || slot.covered(owner, stack)) return false;
            ItemStack eyes = Gear.of(owner).get(GearSlot.EYES);
            return slot != GearSlot.FACE || !stack.is(ApocTags.Items.COVERS_EYES) || eyes.isEmpty() || eyes.is(ApocTags.Items.FITS_UNDER_VISOR);
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return Pair.of(InventoryMenu.BLOCK_ATLAS, slot.emptyIcon());
        }
    }

    /**
     * A slot of the rig or the backpack worn, whichever that is now: none worn, or past its size, it is inactive and
     * empty. What is in it is the carrier's {@link CarrierInventory}, written back to its stack at each change.
     */
    private static final class CellSlot extends Slot {
        private static final Container NONE = new SimpleContainer(0);
        private final Player owner;
        private final Carrier.Kind kind;
        private final int cell;

        CellSlot(Player owner, Carrier.Kind kind, int cell, int x, int y) {
            super(NONE, cell, x, y);
            this.owner = owner;
            this.kind = kind;
            this.cell = cell;
        }

        private @Nullable CarrierInventory inside() {
            CarrierInventory inside = Gear.of(owner).carrier(kind);
            return inside != null && cell < inside.getSlots() ? inside : null;
        }

        @Override
        public boolean isActive() {
            return inside() != null;
        }

        @Override
        public ItemStack getItem() {
            CarrierInventory inside = inside();
            return inside == null ? ItemStack.EMPTY : inside.getStackInSlot(cell);
        }

        @Override
        public boolean hasItem() {
            return !getItem().isEmpty();
        }

        @Override
        public void set(ItemStack stack) {
            CarrierInventory inside = inside();
            if (inside != null) inside.setStackInSlot(cell, stack);
        }

        @Override
        public void setChanged() {
            CarrierInventory inside = inside();
            if (inside != null) inside.save();
        }

        @Override
        public ItemStack remove(int amount) {
            CarrierInventory inside = inside();
            return inside == null ? ItemStack.EMPTY : inside.extractItem(cell, amount, false);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            CarrierInventory inside = inside();
            return inside != null && !stack.isEmpty() && inside.isItemValid(cell, stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive();
        }

        @Override
        public int getMaxStackSize() {
            return Item.ABSOLUTE_MAX_STACK_SIZE;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(stack.getMaxStackSize(), getMaxStackSize());
        }
    }

    /** One of the secure box's, in use while the menu may use it and the box has that many. */
    private final class SecureSlot extends SlotItemHandler {
        SecureSlot(IItemHandlerModifiable box, int index, int x, int y) {
            super(box, index, x, y);
        }

        @Override
        public boolean isActive() {
            return secureOpen() && getSlotIndex() < SecureStorage.get().usable();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && super.mayPlace(stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && super.mayPickup(player);
        }
    }
}
