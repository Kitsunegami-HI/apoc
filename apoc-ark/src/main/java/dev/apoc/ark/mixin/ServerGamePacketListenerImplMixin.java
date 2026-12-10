package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.protect.BlockProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A right click on a block asks {@code mayInteract} before anything else, so ark protection there would keep doors and
 * chests shut. Here it steps aside; the click event then lets a non-builder use what the tag allows and nothing else.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;mayInteract(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean apoc_ark$letClickThrough(ServerLevel level, Player player, BlockPos pos, Operation<Boolean> original) {
        return BlockProtection.asUsePacket(() -> original.call(level, player, pos));
    }

    /**
     * Whoever stays in the air is thrown out as a cheat, and the server counts only blocks as ground. The ferry's floor
     * is too high over the pad for those to be near.
     */
    @ModifyReturnValue(method = "noBlocksAround", at = @At("RETURN"))
    private boolean apoc_ark$ferryIsGround(boolean none, Entity entity) {
        return none && !FerryHull.under(entity);
    }
}
