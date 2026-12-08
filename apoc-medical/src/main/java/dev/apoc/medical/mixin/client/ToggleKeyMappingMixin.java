package dev.apoc.medical.mixin.client;

import dev.apoc.medical.client.DownedKeys;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.ToggleKeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The sprint and sneak keys are toggle keys, whose {@code isDown} does not go through {@link KeyMapping#isDown}: the same
 * hold-back as {@link KeyMappingMixin}.
 */
@Mixin(ToggleKeyMapping.class)
public abstract class ToggleKeyMappingMixin {
    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$downedIsDown(CallbackInfoReturnable<Boolean> cir) {
        if (DownedKeys.holdsBack((KeyMapping) (Object) this)) cir.setReturnValue(false);
    }
}
