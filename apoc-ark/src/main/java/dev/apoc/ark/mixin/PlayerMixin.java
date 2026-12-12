package dev.apoc.ark.mixin;

import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The other half of spawn protection's check: "may this player use an item at this spot?", the spot next to the block
 * clicked. Buckets, spawn eggs, item frames and paintings ask it; a bucket poured against the outer face of a zone's
 * edge block would otherwise fill the hull block beyond. A non-builder gets no on the ark's hull; in the cabins, anyone
 * gets no but inside their own room.
 */
@Mixin(Player.class)
abstract class PlayerMixin {
    @Inject(method = "mayUseItemAt", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$protect(BlockPos pos, Direction face, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (BlockProtection.refusesUseAt(self, self.level(), pos)) cir.setReturnValue(false);
    }
}
