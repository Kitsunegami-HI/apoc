package dev.apoc.ark.mixin;

import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Spawn protection's question, "may this player change blocks here?". Vanilla asks it before breaking, for buckets,
 * bottles, spawn eggs and projectiles, and for armour stands and item frames; Logos asks it before a player's spell
 * edits a block, which has no block event yet. A non-builder gets no on the ark's hull. The use-item-on packet asks it
 * too, before doors and chests: {@link ServerGamePacketListenerImplMixin} lets that one through to the click event.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "mayInteract", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$protect(Player player, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (BlockProtection.refusesInteract(player, (ServerLevel) (Object) this, pos)) cir.setReturnValue(false);
    }
}
