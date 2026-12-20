package dev.apoc.ark.warehouse;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.service.CarriedSlots;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Some slots of its own over the player's inventory, and right of them the rig and the backpack the player wears
 * ({@link CarriedSlots}): the {@link WarehouseMenu} and the {@link DeliveryMenu}. Shift-click moves from its own slots
 * into the player's as a pickup would go (stacks of it topped up first, then the inventory's empty slots, the rig's, the
 * backpack's), and from the player's (the inventory, the rig, the backpack) into its own.
 */
public abstract class StorageMenu extends AbstractContainerMenu {
    /** Slots are 18 pixels each, 9 to a row. */
    public static final int SLOT = 18, WIDTH = 9 * SLOT;
    private static final int INVENTORY = 36;

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocArk.MODID);
    public static final Supplier<MenuType<WarehouseMenu>> WAREHOUSE = MENUS.register("warehouse",
            () -> new MenuType<>((id, inventory) -> new WarehouseMenu(id, inventory, new Warehouse(), ContainerLevelAccess.NULL), FeatureFlags.DEFAULT_FLAGS));
    public static final Supplier<MenuType<DeliveryMenu>> DELIVERY = MENUS.register("delivery",
            () -> new MenuType<>((id, inventory) -> new DeliveryMenu(id, inventory, ContainerLevelAccess.NULL), FeatureFlags.DEFAULT_FLAGS));

    /** How many slots are its own; the inventory's come after them. */
    private final int own;
    private final int labelY;
    private CarriedSlots carried;

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    /** {@code ownHeight}: how much of the top its own part takes up, in pixels. */
    protected StorageMenu(MenuType<?> type, int id, int own, int ownHeight) {
        super(type, id);
        this.own = own;
        this.labelY = ownHeight + 4;
    }

    /** Adds the inventory's slots, then the rig's and the backpack's; its own must have been added. */
    protected final void addInventory(Inventory inventory) {
        int y = labelY + 11;
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i + 9, i % 9 * SLOT + 1, y + i / 9 * SLOT + 1));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, i * SLOT + 1, y + 3 * SLOT + 5));
        carried = CarriedSlots.add(WornGear.query(), inventory.player, own + INVENTORY, WIDTH, this::addSlot);
    }

    /** The rig's and the backpack's slots, after the inventory's. */
    public CarriedSlots carried() {
        return carried;
    }

    /** Where the line over the inventory goes. */
    public int labelY() {
        return labelY;
    }

    public int height() {
        return labelY + 11 + 4 * SLOT + 4;
    }

    /** How many of its own slots things may go into. */
    protected int usable() {
        return own;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack was = stack.copy();
        // Out of its own, the inventory's as vanilla does from a chest, the hotbar's last first; then the rig's and the backpack's.
        boolean moved = index < own
                ? carried.moveIn(stack, slots, IntStream.iterate(own + INVENTORY - 1, i -> i >= own, i -> i - 1), i -> moveItemStackTo(stack, i, i + 1, false))
                : moveItemStackTo(stack, 0, usable(), false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return was;
    }
}
