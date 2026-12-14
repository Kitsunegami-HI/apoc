package dev.apoc.gear;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;
import net.neoforged.neoforge.items.wrapper.PlayerArmorInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerOffhandInvWrapper;

/**
 * What a player has to hand, as the item handler other mods ask the player for ({@code Capabilities.ItemHandler.ENTITY}):
 * vanilla's 41 (inventory, armour, off hand), then the chest rig's, twelve always. So TaCZ reloads from the rig as from the
 * inventory, and so does apoc-guns' magazine change; nothing reaches into the backpack. Locked slots take nothing.
 * Registered before NeoForge's own, which it takes the place of.
 */
public final class Reach {
    private Reach() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(EventPriority.HIGH, (RegisterCapabilitiesEvent event) ->
                event.registerEntity(Capabilities.ItemHandler.ENTITY, EntityType.PLAYER, (player, context) -> of(player)));
    }

    public static IItemHandler of(Player player) {
        return new CombinedInvWrapper(new Main(player), new PlayerArmorInvWrapper(player.getInventory()),
                new PlayerOffhandInvWrapper(player.getInventory()), new Rig(player));
    }

    /**
     * The rig worn as it is at each call, not as it was when the handler was asked for (a mod may keep it): always
     * {@link Carrier#MAX_RIG} slots, those past the rig's (or all, with none) empty and taking nothing.
     */
    private record Rig(Player player) implements IItemHandlerModifiable {
        private IItemHandlerModifiable worn(int slot) {
            CarrierInventory rig = Gear.of(player).carrier(Carrier.Kind.RIG);
            return rig != null && slot < rig.getSlots() ? rig : (IItemHandlerModifiable) EmptyItemHandler.INSTANCE;
        }

        @Override
        public int getSlots() {
            return Carrier.MAX_RIG;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            IItemHandlerModifiable rig = worn(slot);
            return rig == EmptyItemHandler.INSTANCE ? ItemStack.EMPTY : rig.getStackInSlot(slot);
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            IItemHandlerModifiable rig = worn(slot);
            if (rig != EmptyItemHandler.INSTANCE) rig.setStackInSlot(slot, stack);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            IItemHandlerModifiable rig = worn(slot);
            return rig == EmptyItemHandler.INSTANCE ? stack : rig.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            IItemHandlerModifiable rig = worn(slot);
            return rig == EmptyItemHandler.INSTANCE ? ItemStack.EMPTY : rig.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            IItemHandlerModifiable rig = worn(slot);
            return rig == EmptyItemHandler.INSTANCE ? 0 : rig.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            IItemHandlerModifiable rig = worn(slot);
            return rig != EmptyItemHandler.INSTANCE && rig.isItemValid(slot, stack);
        }
    }

    /** The inventory and hotbar, but that the locked slots take nothing, nor anything a full carrier. */
    private static final class Main extends PlayerMainInvWrapper {
        private final Player player;

        Main(Player player) {
            super(player.getInventory());
            this.player = player;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return isItemValid(slot, stack) ? super.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !Locks.locked(player, slot) && !Carrier.full(stack) && super.isItemValid(slot, stack);
        }
    }
}
