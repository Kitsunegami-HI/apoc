package dev.apoc.gear;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * What keeps the rules of the slots where clicks do not: once a second, what was changed in place in a rig or backpack
 * is written back, what is in a locked slot is moved out, a full carrier in the inventory is put on (or dropped, if one
 * is worn already), and a mask or goggles a helmet now covers come off; a full carrier on the ground is put on as it is
 * picked up, if nothing refuses the pickup, or left there; death drops what is worn.
 */
@EventBusSubscriber(modid = ApocGear.MODID)
public final class Wearing {
    private Wearing() {}

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0 && !player.isSpectator()) tidy(player);
    }

    /** Puts right what is wrong with {@code player}'s slots. */
    public static void tidy(ServerPlayer player) {
        Gear.of(player).flush();
        Inventory inventory = player.getInventory();
        for (int i = Locks.HOTBAR; i < Locks.MAIN_END; i++) {
            if (!Locks.locked(player, i) || inventory.getItem(i).isEmpty()) continue;
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (Carrier.full(stack)) wear(player, stack);
            else stow(player, stack);
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (Carrier.full(inventory.getItem(i))) wear(player, inventory.removeItemNoUpdate(i));
        }
        Gear gear = Gear.of(player);
        for (GearSlot slot : new GearSlot[] {GearSlot.FACE, GearSlot.EYES}) {
            if (!gear.get(slot).isEmpty() && slot.covered(player)) stow(player, gear.take(slot));
        }
    }

    /** Into the inventory's open slots, else the backpack, else on the ground. */
    public static void stow(Player player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!Carrier.full(stack)) player.getInventory().add(stack);
        CarrierInventory backpack = Gear.of(player).carrier(Carrier.Kind.BACKPACK);
        if (!stack.isEmpty() && backpack != null) stack = ItemHandlerHelper.insertItemStacked(backpack, stack, false);
        if (!stack.isEmpty()) player.drop(stack, false);
    }

    /** A carrier put on if its slot is free, else dropped. */
    private static void wear(Player player, ItemStack carrier) {
        GearSlot slot = GearSlot.of(Carrier.of(carrier).kind());
        Gear gear = Gear.of(player);
        if (gear.get(slot).isEmpty()) gear.set(slot, carrier);
        else player.drop(carrier, false);
    }

    /**
     * Last of the pickup's listeners, so that what refused it (apoc-ark's cabins, say) has: a full carrier is put on in
     * place of going into the inventory, if its slot is free and vanilla would let the player have it; else left lying.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void pickUp(ItemEntityPickupEvent.Pre event) {
        ItemEntity entity = event.getItemEntity();
        ItemStack stack = entity.getItem();
        Player player = event.getPlayer();
        if (!Carrier.full(stack) || player.level().isClientSide || event.canPickup().isFalse()) return;
        boolean theirs = event.canPickup().isTrue() || !entity.hasPickUpDelay() && (entity.getTarget() == null || entity.getTarget().equals(player.getUUID()));
        event.setCanPickup(TriState.FALSE);
        GearSlot slot = GearSlot.of(Carrier.of(stack).kind());
        Gear gear = Gear.of(player);
        if (!theirs || !gear.get(slot).isEmpty()) return;
        player.take(entity, 1);
        gear.set(slot, stack.split(1));
        if (stack.isEmpty()) entity.discard();
    }

    /** What is worn drops with the rest; apoc-raid's corpse takes it up like other mods' drops. */
    @SubscribeEvent
    static void drops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        Gear gear = Gear.of(player);
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.take(slot);
            if (stack.isEmpty()) continue;
            ItemEntity drop = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), stack);
            drop.setDefaultPickUpDelay();
            event.getDrops().add(drop);
        }
    }
}
