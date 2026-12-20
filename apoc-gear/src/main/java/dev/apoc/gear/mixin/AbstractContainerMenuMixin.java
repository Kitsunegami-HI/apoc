package dev.apoc.gear.mixin;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.loadout.CarrierDump;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows clicking a full carrier held on the cursor directly onto an external storage container slot (warehouse, chest,
 * barrel, ground backpack): if the container can fit both the emptied carrier and all of its contents, everything is
 * dumped atomically; otherwise the click is refused and the carrier stays on the cursor.
 */
@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
    @Shadow
    @Final
    public NonNullList<Slot> slots;

    @Shadow
    public abstract ItemStack getCarried();

    @Shadow
    public abstract void setCarried(ItemStack stack);

    @Shadow
    public abstract void broadcastChanges();

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$dumpCarriedCarrier(int slotId, int button, ClickType clickType, Player player, CallbackInfo ci) {
        if (clickType != ClickType.PICKUP || button != 0 || slotId < 0 || slotId >= slots.size()) return;
        ItemStack carried = getCarried();
        if (!Carrier.full(carried)) return;
        AbstractContainerMenu self = (AbstractContainerMenu) (Object) this;
        List<Slot> targets = CarrierDump.storageSlots(self, player);
        if (targets.isEmpty() || !targets.contains(slots.get(slotId))) return;
        if (PlayerActionEvent.allowed(player, CarrierDump.ACTION) && CarrierDump.tryDump(targets, carried)) {
            setCarried(ItemStack.EMPTY);
            broadcastChanges();
            if (!player.level().isClientSide) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.PLAYERS, 1.0F, 1.0F);
            }
        }
        ci.cancel();
    }
}
