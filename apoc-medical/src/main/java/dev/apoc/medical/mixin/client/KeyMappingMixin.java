package dev.apoc.medical.mixin.client;

import dev.apoc.medical.client.DownedKeys;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While downed, a key outside the whitelist reads as not held and its presses are dropped (see {@link DownedKeys}). */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow
    private int clickCount;

    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$downedIsDown(CallbackInfoReturnable<Boolean> cir) {
        if (DownedKeys.holdsBack((KeyMapping) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$downedClick(CallbackInfoReturnable<Boolean> cir) {
        if (DownedKeys.holdsBack((KeyMapping) (Object) this)) {
            // Dropped, not kept for later: they would all go off the moment the player is up.
            clickCount = 0;
            cir.setReturnValue(false);
        }
    }
}
