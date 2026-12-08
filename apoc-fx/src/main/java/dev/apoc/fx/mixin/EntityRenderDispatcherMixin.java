package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.fx.client.dissolve.Dissolves;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    /** An entity whose dissolve is over draws nothing (no shadow, no flames) until the server takes it away. */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void apoc_fx$hideDissolved(Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack pose,
                                       MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (Dissolves.hidden(entity)) ci.cancel();
    }

    /**
     * The renderer of a dissolving entity draws into buffers that are cut afterwards: the model, its layers (armour),
     * what it holds. Its shadow and flames are drawn by the dispatcher, outside this call, and stay whole. A shader
     * pack's wrapper around the buffers (Iris tags entities) is already in place here, so the cut faces go through it.
     */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void apoc_fx$dissolve(EntityRenderer<Entity> renderer, Entity entity, float yaw, float partialTick, PoseStack pose,
                                  MultiBufferSource buffers, int light, Operation<Void> original) {
        Dissolves.render(entity, pose, buffers, b -> original.call(renderer, entity, yaw, partialTick, pose, b, light));
    }
}
