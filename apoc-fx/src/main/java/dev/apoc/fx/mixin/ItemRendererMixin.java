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

/**
 * For a thermal imager what someone holds is not drawn: it is not warm, and that it hides its holder the world's depth
 * tells. Nor is an item of another mod's then asked to draw itself where it does not expect to. require = 0: without
 * this items are warm.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void apoc_fx$noItems(ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (buffers instanceof HeatBuffers) ci.cancel();
    }
}
