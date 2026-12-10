package dev.apoc.ark.warehouse;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * A player's own {@link Warehouse} over their inventory. An ordinary menu over the warehouse itself: nothing is copied
 * into it or put back as it closes. The slots past the config's {@code slots} are out of use: not shown, and nothing
 * goes in or out. It closes by itself where a warehouse no longer opens (the safehouse fell).
 */
public final class WarehouseMenu extends StorageMenu {
    private final ContainerLevelAccess access;

    WarehouseMenu(int id, Inventory inventory, Warehouse warehouse, ContainerLevelAccess access) {
        super(WAREHOUSE.get(), id, Warehouse.MAX_SLOTS, Warehouse.MAX_SLOTS / 9 * SLOT);
        this.access = access;
        for (int i = 0; i < Warehouse.MAX_SLOTS; i++) addSlot(new WarehouseSlot(warehouse, i, i % 9 * SLOT + 1, i / 9 * SLOT + 1));
        addInventory(inventory);
    }

    @Override
    protected int usable() {
        return ArkConfig.storage().slots();
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && stillValid(access, player, ArkBlocks.WAREHOUSE_CABINET.get())
                && access.evaluate((level, pos) -> Warehouse.opensAt((ServerLevel) level, pos), true);
    }

    private static final class WarehouseSlot extends SlotItemHandler {
        WarehouseSlot(Warehouse warehouse, int index, int x, int y) {
            super(warehouse, index, x, y);
        }

        @Override
        public boolean isActive() {
            return index < ArkConfig.storage().slots();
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
