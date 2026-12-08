package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.fx.client.FxPasses;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    /**
     * Copies the world's depth just before translucent terrain: the one point where the depth holds terrain and every
     * entity alike in vanilla, with Sodium, and with Iris (which holds entities back until here). Iris's shadow pass
     * draws its layers through its own accessor, not these call sites, so it never reaches this.
     */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void apoc_fx$depthBeforeTranslucent(LevelRenderer self, RenderType type, double x, double y, double z,
                                                Matrix4f modelView, Matrix4f projection, Operation<Void> original) {
        if (type == RenderType.translucent()) FxPasses.captureDepth(modelView, projection);
        original.call(self, type, x, y, z, modelView, projection);
    }
}
