package dev.apoc.fx.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.fx.client.CameraView;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.view.BrightWorld;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /**
     * The one point the full-screen passes run: the main target is bound again right after the world, the hand,
     * vanilla's post effect and (with Iris) the pack's final image, and before the nausea overlay, the HUD and screens.
     * It runs with the HUD hidden (F1) and under an open screen too. No NeoForge event sits here.
     */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V", ordinal = 0, shift = At.Shift.AFTER))
    private void apoc_fx$screenPasses(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
        FxPasses.draw();
    }

    /** The night vision a view has the world drawn with is as strong as the view says. */
    @Inject(method = "getNightVisionScale", at = @At("HEAD"), cancellable = true)
    private static void apoc_fx$nightVision(LivingEntity entity, float partialTick, CallbackInfoReturnable<Float> cir) {
        float strength = BrightWorld.strength();
        if (strength >= 0) cir.setReturnValue(strength);
    }

    /** No walking bob while a shot has the camera away from the player (cancelled at the head: Iris redirects the calls). */
    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void apoc_fx$noBobAway(PoseStack pose, float partialTick, CallbackInfo ci) {
        if (CameraView.away()) ci.cancel();
    }

    /** Nor the hurt tilt. */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void apoc_fx$noHurtTiltAway(PoseStack pose, float partialTick, CallbackInfo ci) {
        if (CameraView.away()) ci.cancel();
    }
}
