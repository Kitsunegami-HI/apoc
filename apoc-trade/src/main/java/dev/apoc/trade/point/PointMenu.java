package dev.apoc.trade.point;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The screen of a trade point: a vanilla chest screen, whose top rows the server fills with goods and with
 * apoc-trade's own {@link TradeIcon} items (so the client needs apoc-trade installed). Slots that hold icons and buttons
 * are locked: a click on one never moves the icon, it presses the button
 * ({@link #onButton}), and whatever the client guessed is put right by the next sync. The player's inventory below works
 * as in any chest.
 */
public abstract class PointMenu extends AbstractContainerMenu {
    protected final ServerPlayer viewer;
    protected final GlobalPos at;
    protected final TradePoints.Point point;
    private final int rows;

    protected PointMenu(int containerId, ServerPlayer viewer, int rows, GlobalPos at, TradePoints.Point point) {
        super(typeFor(rows), containerId);
        this.viewer = viewer;
        this.at = at;
        this.point = point;
        this.rows = rows;
    }

    /** Opens {@code menu} for its viewer, titled {@code title}. */
    public static void open(ServerPlayer player, Component title, MenuFactory factory) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> factory.create(id), title));
    }

    @FunctionalInterface
    public interface MenuFactory {
        PointMenu create(int containerId);
    }

    public int rows() {
        return rows;
    }

    /** Adds the slot of the top area at {@code menuIndex} (row-major), showing {@code container}'s slot {@code index}. */
    protected void addTop(Container container, int index, int menuIndex, boolean locked) {
        int x = 8 + (menuIndex % 9) * 18;
        int y = 18 + (menuIndex / 9) * 18;
        addSlot(locked ? new LockedSlot(container, index, x, y) : new Slot(container, index, x, y));
    }

    /** Adds the player's inventory and hotbar, where a chest screen of {@link #rows()} rows has them. */
    protected void addPlayerInventory(Inventory inventory) {
        int offset = (rows - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, 161 + offset));
        }
    }

    /** The menu index of the first slot of the player's inventory. */
    protected int playerSlotsStart() {
        return rows * 9;
    }

    /**
     * A locked slot was clicked: a button press.
     *
     * @param shift whether it was a shift-click
     */
    protected abstract void onButton(int slot, boolean shift, ServerPlayer player);

    @Override
    public void clicked(int slotId, int button, ClickType type, Player player) {
        if (slotId >= 0 && slotId < slots.size() && slots.get(slotId) instanceof LockedSlot) {
            if ((type == ClickType.PICKUP || type == ClickType.QUICK_MOVE) && player instanceof ServerPlayer sp) {
                onButton(slotId, type == ClickType.QUICK_MOVE, sp);
            }
            return;
        }
        super.clicked(slotId, button, type, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return !(slot instanceof LockedSlot) && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return !(slot instanceof LockedSlot);
    }

    /** Open while the player stays within 8 blocks of the point and the point still opens this. */
    @Override
    public boolean stillValid(Player player) {
        if (!player.level().dimension().equals(at.dimension())) return false;
        if (player.distanceToSqr(Vec3.atCenterOf(at.pos())) > 64) return false;
        return TradePoints.get(viewer.server).at(at).filter(point::equals).isPresent();
    }

    private static MenuType<?> typeFor(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            case 6 -> MenuType.GENERIC_9x6;
            default -> throw new IllegalArgumentException("a chest screen has 1 to 6 rows, not " + rows);
        };
    }

    /** A slot that only shows an icon: nothing is taken from it or put into it. */
    public static final class LockedSlot extends Slot {
        LockedSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
