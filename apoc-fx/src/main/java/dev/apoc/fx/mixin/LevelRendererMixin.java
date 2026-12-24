package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.fx.client.FxPasses;
import dev.apoc.fx.client.SectionRedraw;
import dev.apoc.fx.client.dissolve.Dissolves;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    /** Dissolving entities are cut only while the world draws (a shader pack's shadow pass included), not in screens. */
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void apoc_fx$levelStart(DeltaTracker delta, boolean outline, Camera camera, GameRenderer gameRenderer, LightTexture light,
                                    Matrix4f frustum, Matrix4f projection, CallbackInfo ci) {
        Dissolves.inLevel(true);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void apoc_fx$levelEnd(DeltaTracker delta, boolean outline, Camera camera, GameRenderer gameRenderer, LightTexture light,
                                  Matrix4f frustum, Matrix4f projection, CallbackInfo ci) {
        Dissolves.inLevel(false);
    }

    /**
     * Copies the world's depth just before translucent terrain: the one point where the depth holds terrain and every
     * entity alike in vanilla, with Sodium, and with Iris (which holds entities back until here). Iris's shadow pass
     * draws its layers through its own accessor, not these call sites, so it never reaches this. And once more right after it.
     */
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void apoc_fx$depthBeforeTranslucent(LevelRenderer self, RenderType type, double x, double y, double z,
                                                Matrix4f modelView, Matrix4f projection, Operation<Void> original) {
        if (type == RenderType.translucent()) FxPasses.captureDepth(modelView, projection);
        original.call(self, type, x, y, z, modelView, projection);
        if (type == RenderType.translucent()) FxPasses.captureFace();
    }

    // For SectionRedraw (#150). require = 0: a renderer that takes these methods over only turns that off. Sodium does not.

    @Inject(method = "setLevel", at = @At("RETURN"), require = 0)
    private void apoc_fx$levelChanged(@Nullable ClientLevel level, CallbackInfo ci) {
        SectionRedraw.levelChanged(level != null);
    }

    @Inject(method = "allChanged", at = @At("RETURN"), require = 0)
    private void apoc_fx$allChanged(CallbackInfo ci) {
        SectionRedraw.allChanged();
    }

    @Inject(method = "blockChanged", at = @At("HEAD"), require = 0)
    private void apoc_fx$blockChanged(BlockGetter level, BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        SectionRedraw.blockChanged(pos);
    }
}
