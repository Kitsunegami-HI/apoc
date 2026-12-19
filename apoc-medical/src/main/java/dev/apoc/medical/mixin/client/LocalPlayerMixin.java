package dev.apoc.medical.mixin.client;

import dev.apoc.medical.net.ClientBody;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sprinting is the client's to start and stop. When the server says the body does not allow it (both legs disabled, out
 * of breath), or he carries someone on his shoulder, the client treats it as it treats an empty stomach: no sprint
 * starts, and one under way stops.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "hasEnoughFoodToStartSprinting", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$bodyAllowsSprint(CallbackInfoReturnable<Boolean> cir) {
        if (!ClientBody.canSprint() || dev.apoc.medical.downed.Carry.carried((LocalPlayer) (Object) this) != null) cir.setReturnValue(false);
    }
}
