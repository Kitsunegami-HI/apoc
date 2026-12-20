package dev.apoc.raid.secure;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CarriedSlots;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A player's own {@link SecureBox} above their inventory, and right of them the rig and the backpack they wear
 * ({@link CarriedSlots}). An ordinary menu over the box itself: nothing is copied into it or put back as it closes. It
 * has a slot for each the box has, on both sides alike; those past {@code secureSlots} are out of use: not shown, and
 * nothing goes in or out. Shift-click moves from the box into the player's slots as a pickup would go, and from those
 * (the inventory, the rig, the backpack) into the box.
 */
public final class SecureBoxMenu extends AbstractContainerMenu {
    /** What other mods may refuse ({@link PlayerActionEvent}): opening the box. */
    public static final ResourceLocation OPEN = ApocRaid.id("open_secure_box");
    public static final Component TITLE = Component.translatable("apoc_raid.secure_box");

    /** Where the slots are, 18 pixels each: the box's row, the line over the inventory, the inventory, the hotbar. */
    public static final int SLOT = 18;
    public static final int LABEL_Y = SLOT + 4;
    private static final int INVENTORY_Y = LABEL_Y + 11;
    private static final int HOTBAR_Y = INVENTORY_Y + 3 * SLOT + 4;
    public static final int WIDTH = 9 * SLOT;
    public static final int HEIGHT = HOTBAR_Y + SLOT;

    private static final int BOX_END = SecureBox.MAX_SLOTS;
    private static final int INVENTORY_END = BOX_END + 36;

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocRaid.MODID);
    public static final Supplier<MenuType<SecureBoxMenu>> TYPE = MENUS.register("secure_box",
            () -> new MenuType<>((id, inventory) -> new SecureBoxMenu(id, inventory, new SecureBox()), FeatureFlags.DEFAULT_FLAGS));

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    private final CarriedSlots carried;

    private SecureBoxMenu(int id, Inventory inventory, SecureBox box) {
        super(TYPE.get(), id);
        for (int i = 0; i < BOX_END; i++) addSlot(new BoxSlot(box, i, i * SLOT + 1, 1));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i + 9, i % 9 * SLOT + 1, INVENTORY_Y + i / 9 * SLOT + 1));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, i * SLOT + 1, HOTBAR_Y + 1));
        carried = CarriedSlots.add(Worn.query(), inventory.player, INVENTORY_END, WIDTH, this::addSlot);
    }

    /** The rig's and the backpack's slots, after the inventory's. */
    public CarriedSlots carried() {
        return carried;
    }

    /** Opens {@code player}'s box for them, if there are boxes ({@code secureSlots}) and no mod refuses it. */
    public static void open(ServerPlayer player) {
        if (RaidConfig.secureSlots() == 0 || !player.isAlive() || player.isSpectator()) return;
        PlayerActionEvent action = PlayerActionEvent.check(player, OPEN);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return;
        }
        // Opened from the inventory screen: what is on the cursor or in its crafting grid goes back first, as when it closes.
        if (player.containerMenu == player.inventoryMenu) player.doCloseContainer();
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new SecureBoxMenu(id, inventory, SecureBox.of(p)), TITLE));
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && RaidConfig.secureSlots() > 0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack was = stack.copy();
        // Out of the box, the inventory's as vanilla does from a chest, the hotbar's last first; then the rig's and the backpack's.
        boolean moved = index < BOX_END
                ? carried.moveIn(stack, slots, IntStream.iterate(INVENTORY_END - 1, i -> i >= BOX_END, i -> i - 1), i -> moveItemStackTo(stack, i, i + 1, false))
                : moveItemStackTo(stack, 0, RaidConfig.secureSlots(), false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return was;
    }

    /** One of the box's slots. */
    private static final class BoxSlot extends SlotItemHandler {
        BoxSlot(SecureBox box, int index, int x, int y) {
            super(box, index, x, y);
        }

        @Override
        public boolean isActive() {
            return index < RaidConfig.secureSlots();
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
