package dev.apoc.raid.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.raid.skill.Running;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What a jump in a sprint costs in food (the first of the two jumps vanilla takes something for). */
@Mixin(Player.class)
abstract class PlayerMixin {
    @WrapOperation(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;causeFoodExhaustion(F)V", ordinal = 0))
    private void apoc_raid$jumped(Player player, float exhaustion, Operation<Void> original) {
        original.call(player, Running.cost(player, exhaustion));
    }
}
