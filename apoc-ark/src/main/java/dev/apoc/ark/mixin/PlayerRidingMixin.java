package dev.apoc.ark.mixin;

import dev.apoc.ark.ferry.FerrySeat;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Nobody crouches their way out of a ferry's seat: nobody has the controls in it, and vanilla gets a crouching rider off
 * on their next tick, the ferry flying off without them; a crouch held as one sits does it, and one toggled on outlasts
 * the locked controls. Only the server's wish is set aside; the client's own, which keeps a rider from looking crouched,
 * is not. The crouch itself stays as the client says, so the two agree once the rider is off.
 */
@Mixin(Player.class)
abstract class PlayerRidingMixin {
    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void apoc_ark$stayInFerrySeat(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() && self.getVehicle() instanceof FerrySeat) cir.setReturnValue(false);
    }
}
