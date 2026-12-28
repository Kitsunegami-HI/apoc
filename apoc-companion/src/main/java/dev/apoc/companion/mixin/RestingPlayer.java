package dev.apoc.companion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.companion.client.render.TenderMotion;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
abstract class RestingPlayer {
    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At("TAIL"))
    private void companion$recline(AbstractClientPlayer player, PoseStack stack, float age, float yaw, float pt,
                                   float scale, CallbackInfo ci) {
        float w = TenderMotion.reclining(player, pt);
        if (w <= 0) return;
        // Rotate the whole skin and equipment about the neck, keeping the nape on her knees.
        double angle = Math.toRadians(67 * w);
        double hipHeight = .704 * Math.cos(Math.toRadians(89 * w)) + .157 * Math.sin(angle);
        stack.translate(-.22 * w, hipHeight + .703 * Math.cos(angle), -.035 * w);
        stack.mulPose(Axis.YP.rotationDegrees(90 * w));
        stack.mulPose(Axis.XP.rotationDegrees(67 * w));
        stack.translate(0, -1.407, 0);
    }
}
