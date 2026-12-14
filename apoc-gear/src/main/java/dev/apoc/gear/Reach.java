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
 * vanilla's (inventory, armour, off hand), then the chest rig's slots. So TaCZ reloads from the rig as from the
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
        CarrierInventory rig = Gear.of(player).carrier(Carrier.Kind.RIG);
        return new CombinedInvWrapper(new Main(player), new PlayerArmorInvWrapper(player.getInventory()),
                new PlayerOffhandInvWrapper(player.getInventory()), rig != null ? rig : (IItemHandlerModifiable) EmptyItemHandler.INSTANCE);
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
