package dev.apoc.fx.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.fx.client.view.HeatBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells a thermal imager's buffers what is an item and what is the one who holds it. require = 0: without it both are warm. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void apoc_fx$itemBegins(ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers,
                                    int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (buffers instanceof HeatBuffers heat) heat.item(true);
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void apoc_fx$itemEnds(ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers,
                                  int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (buffers instanceof HeatBuffers heat) heat.item(false);
    }
}
