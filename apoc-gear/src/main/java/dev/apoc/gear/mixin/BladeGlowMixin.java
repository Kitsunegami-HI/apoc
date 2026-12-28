package dev.apoc.gear.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.gear.client.BladeGlow;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Use the final model pose, including the arm, handedness, swing and the chosen pattern's display transform. */
@Mixin(ItemRenderer.class)
abstract class BladeGlowMixin {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void apoc_gear$bladeGlow(ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose,
            MultiBufferSource output, int light, int overlay, BakedModel model, CallbackInfo ci) {
        if (context != ItemDisplayContext.GUI && context != ItemDisplayContext.NONE && context != ItemDisplayContext.HEAD) {
            BladeGlow.draw(stack, context, pose.last().pose(), output);
        }
    }
}
