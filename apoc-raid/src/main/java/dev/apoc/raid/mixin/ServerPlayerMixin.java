package dev.apoc.raid.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.raid.skill.Running;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What sprinting over the ground costs in food (the fourth of the ways of getting about vanilla takes something for). */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @WrapOperation(method = "checkMovementStatistics", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;causeFoodExhaustion(F)V", ordinal = 3))
    private void apoc_raid$ran(ServerPlayer player, float exhaustion, Operation<Void> original) {
        original.call(player, Running.ran(player, exhaustion));
    }
}
