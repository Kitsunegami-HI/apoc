package dev.apoc.medical.mixin.client;

import dev.apoc.medical.downed.Downed;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A downed player cannot start sprinting, by the sprint key or by double-tapping forward. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$noSprintWhileDowned(CallbackInfoReturnable<Boolean> cir) {
        if (Downed.is((LocalPlayer) (Object) this)) cir.setReturnValue(false);
    }
}
