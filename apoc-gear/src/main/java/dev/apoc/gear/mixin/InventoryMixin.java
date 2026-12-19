package dev.apoc.gear.mixin;

import dev.apoc.gear.Carrying;
import dev.apoc.gear.Locks;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What is picked up or given goes past the locked slots ({@link Locks}), as vanilla's search would but for them; and what
 * no open slot takes goes on into the rig and the backpack worn ({@link Carrying}): what tops up a stack of the same
 * thing there before an empty slot of the inventory is taken, then the inventory's empty slots, then theirs. So too for
 * what is put back as a menu closes (the cursor, a crafting grid) before any of it is dropped. The rig and the backpack
 * only on the server.
 */
@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow
    @Final
    public NonNullList<ItemStack> items;
    @Shadow
    @Final
    public Player player;
    @Shadow
    public int selected;

    @Shadow
    private boolean hasRemainingSpaceForItem(ItemStack in, ItemStack adding) {
        throw new AssertionError();
    }

    @Shadow
    public abstract ItemStack getItem(int slot);

    @Shadow
    public abstract int getFreeSlot();

    @Shadow
    public abstract int getSlotWithRemainingSpace(ItemStack stack);

    @Inject(method = "getFreeSlot", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$free(CallbackInfoReturnable<Integer> cir) {
        if (!Locks.any(player)) return;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isEmpty() && !Locks.locked(player, i)) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }

    @Inject(method = "getSlotWithRemainingSpace", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$space(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (!Locks.any(player)) return;
        if (hasRemainingSpaceForItem(getItem(selected), stack)) {
            cir.setReturnValue(selected);
            return;
        }
        if (hasRemainingSpaceForItem(getItem(Inventory.SLOT_OFFHAND), stack)) {
            cir.setReturnValue(Inventory.SLOT_OFFHAND);
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (!Locks.locked(player, i) && hasRemainingSpaceForItem(items.get(i), stack)) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }

    /**
     * One step of adding {@code stack} anywhere (a pickup, a give): with no stack of it in the inventory's open slots to top
     * up, one in the rig or the backpack is; with none there either, vanilla takes an empty slot of the inventory's; with
     * none of those, an empty one of the rig's or the backpack's. Returns what is left, as vanilla does.
     */
    @Inject(method = "addResource(Lnet/minecraft/world/item/ItemStack;)I", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$carried(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (player.level().isClientSide || getSlotWithRemainingSpace(stack) != -1) return;
        ItemStack left = stack.copy();
        if (Carrying.topUp(player, left) || getFreeSlot() == -1 && Carrying.fill(player, left)) cir.setReturnValue(left.getCount());
    }

    /** What is damaged takes an empty slot whole, vanilla's or, with none of those, the rig's or the backpack's. */
    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$damaged(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (slot != -1 || !stack.isDamaged() || player.level().isClientSide || getFreeSlot() != -1) return;
        if (Carrying.fill(player, stack)) cir.setReturnValue(true);
    }

    /** Put back as a menu closes: what the inventory's own stacks of it have no room for tops up the rig's and backpack's first. */
    @Inject(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V", at = @At("HEAD"))
    private void apoc_gear$backTopUp(ItemStack stack, boolean send, CallbackInfo ci) {
        if (player.level().isClientSide || stack.isEmpty() || !stack.isStackable()) return;
        int room = 0;
        for (int i = 0; i < items.size(); i++) {
            if (!Locks.locked(player, i) && hasRemainingSpaceForItem(items.get(i), stack)) room += stack.getMaxStackSize() - items.get(i).getCount();
        }
        ItemStack offhand = getItem(Inventory.SLOT_OFFHAND);
        if (hasRemainingSpaceForItem(offhand, stack)) room += stack.getMaxStackSize() - offhand.getCount();
        if (stack.getCount() <= room) return;
        ItemStack over = stack.split(stack.getCount() - room);
        Carrying.topUp(player, over);
        stack.grow(over.getCount());
    }

    /** ...and what no slot of the inventory takes, an empty slot of the rig's or backpack's, before what is left is dropped. */
    @Inject(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;Z)V", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private void apoc_gear$backFill(ItemStack stack, boolean send, CallbackInfo ci) {
        if (player.level().isClientSide) return;
        Carrying.fill(player, stack);
        if (stack.isEmpty()) ci.cancel();
    }
}
