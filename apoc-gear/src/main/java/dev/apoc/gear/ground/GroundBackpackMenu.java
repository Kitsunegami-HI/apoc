package dev.apoc.gear.ground;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.loadout.CarrierSlot;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Dual-pane container menu for looting or organizing a {@link GroundBackpackEntity} lying on the ground:
 * left shows up to 36 slots of the ground backpack above the player's worn chest rig; right shows the player's open
 * inventory rows, worn backpack, and hotbar so items move cleanly without taking the player's own backpack off.
 */
public final class GroundBackpackMenu extends AbstractContainerMenu {
    public static final int SLOT = 18, TOP = 11;
    public static final int LEFT_X = 0, RIGHT_X = 174;
    public static final int RIG_LABEL_Y = 90, RIG_Y = 101, RIG_COLUMNS = 4;
    public static final int HOTBAR_Y = 143;
    public static final int WIDTH = RIGHT_X + 9 * SLOT, HEIGHT = HOTBAR_Y + SLOT;

    public static final int GROUND = 0;
    public static final int RIG = GROUND + Carrier.MAX_BACKPACK;
    public static final int MAIN = RIG + Carrier.MAX_RIG;
    public static final int PACK = MAIN + 27;
    public static final int HOTBAR = PACK + Carrier.MAX_BACKPACK;
    public static final int END = HOTBAR + 9;

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocGear.MODID);
    public static final Supplier<MenuType<GroundBackpackMenu>> TYPE = MENUS.register("ground_backpack",
            () -> new MenuType<>(GroundBackpackMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private final Player owner;
    @Nullable
    private final GroundBackpackEntity target;
    public final int openRows;
    private final DataSlot groundSize = DataSlot.standalone();

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    public static void open(ServerPlayer player, GroundBackpackEntity target) {
        if (!player.isAlive() || player.isSpectator() || target.isRemoved()) return;
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new GroundBackpackMenu(id, inventory, target),
                target.getDisplayName()));
    }

    /** Client-side constructor (vanilla MenuType with no custom payload so mock GameTest players work too). */
    public GroundBackpackMenu(int id, Inventory inventory) {
        this(id, inventory, null);
    }

    private GroundBackpackMenu(int id, Inventory inventory, @Nullable GroundBackpackEntity target) {
        super(TYPE.get(), id);
        this.owner = inventory.player;
        this.target = target;
        this.openRows = GearConfig.openRows();
        int initialSize = target != null ? target.slots() : Carrier.MAX_BACKPACK;
        groundSize.set(initialSize);
        addDataSlot(groundSize);

        IItemHandler groundHandler = target != null ? target.inventory() : new ItemStackHandler(Carrier.MAX_BACKPACK);
        IItemHandler dummy = new ItemStackHandler(Carrier.MAX_BACKPACK);
        for (int i = 0; i < Carrier.MAX_BACKPACK; i++) {
            IItemHandler handler = i < groundHandler.getSlots() ? groundHandler : dummy;
            addSlot(new GroundSlot(handler, i, at(LEFT_X + i % 9 * SLOT), at(TOP + i / 9 * SLOT)));
        }
        for (int i = 0; i < Carrier.MAX_RIG; i++) {
            addSlot(new CarrierSlot(owner, Carrier.Kind.RIG, i, at(LEFT_X + i % RIG_COLUMNS * SLOT), at(RIG_Y + i / RIG_COLUMNS * SLOT)));
        }
        for (int i = 0; i < 27; i++) {
            addSlot(new Slot(inventory, 9 + i, at(RIGHT_X + i % 9 * SLOT), at(TOP + i / 9 * SLOT)));
        }
        for (int i = 0; i < Carrier.MAX_BACKPACK; i++) {
            addSlot(new CarrierSlot(owner, Carrier.Kind.BACKPACK, i, at(RIGHT_X + i % 9 * SLOT), at(TOP + (openRows + i / 9) * SLOT)));
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inventory, i, at(RIGHT_X + i * SLOT), at(HOTBAR_Y)));
        }
    }

    private static int at(int frame) {
        return frame + 1;
    }

    public Player owner() {
        return owner;
    }

    public @Nullable GroundBackpackEntity target() {
        return target;
    }

    public int groundSize() {
        return groundSize.get();
    }

    @Override
    public boolean stillValid(Player player) {
        if (!player.isAlive() || openRows != GearConfig.openRows()) return false;
        return target == null || (!target.isRemoved() && target.isAlive() && player.distanceToSqr(target) <= 64.0);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (target != null && !player.level().isClientSide) target.flush();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack was = stack.copy();
        boolean moved;
        if (index < RIG) {
            moved = moveItemStackTo(stack, MAIN, END, false);
            if (!stack.isEmpty()) moved |= moveItemStackTo(stack, RIG, MAIN, false);
        } else {
            moved = moveItemStackTo(stack, GROUND, GROUND + groundSize(), false);
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY, was);
        else slot.setChanged();
        if (stack.getCount() == was.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return was;
    }

    private final class GroundSlot extends SlotItemHandler {
        private final int cell;

        GroundSlot(IItemHandler handler, int cell, int x, int y) {
            super(handler, cell, x, y);
            this.cell = cell;
        }

        @Override
        public boolean isActive() {
            return cell < groundSize.get();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isActive() && !CarrierInventory.holdsThings(stack) && super.mayPlace(stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive() && super.mayPickup(player);
        }
    }
}
