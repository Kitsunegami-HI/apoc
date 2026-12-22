package dev.apoc.ark.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.apoc.ark.ferry.FerrySeat;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A crouch in a ferry's seat. Those it takes along ({@link FerrySeat#bound}) have no controls, but a crouch held as one
 * sits, or one toggled on (that outlasts the locked controls), stays: vanilla would get the rider off on their next tick, the ferry flying off without
 * them, and would have them sit hunched. Neither: only what it does is set aside, not the crouch itself, which stays as
 * the client says, so that the two agree once the rider is off.
 */
@Mixin(Player.class)
abstract class PlayerRidingMixin {
    /** The server's wish to get the rider off. The client's own, which keeps a rider from crouching there, is left alone. */
    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$stayInFerrySeat(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() && self.getVehicle() instanceof FerrySeat seat && seat.bound()) cir.setReturnValue(false);
    }

    /** Their pose, on both sides: the server's goes to everyone else, the client's is their own. */
    @ModifyExpressionValue(method = "updatePlayerPose", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isShiftKeyDown()Z"))
    private boolean apoc_ark$sitUpright(boolean crouches) {
        return crouches && !(((Player) (Object) this).getVehicle() instanceof FerrySeat);
    }
}
