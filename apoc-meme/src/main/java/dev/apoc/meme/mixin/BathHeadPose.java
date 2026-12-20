package dev.apoc.meme.mixin;

import dev.apoc.meme.BathSeat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep the rendered head on its cushion even when the bather looks around in first person. */
@Mixin(HumanoidModel.class)
abstract class BathHeadPose {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void apoc_meme$restHead(LivingEntity entity, float step, float strength, float age, float yaw,
                                    float pitch, CallbackInfo ci) {
        if (!(entity.getVehicle() instanceof BathSeat)) return;
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        model.head.setRotation(.08f + Mth.clamp(pitch * .0008f, -.04f, .04f),
                Mth.clamp(yaw * .0009f, -.08f, .08f), 0);
        model.hat.copyFrom(model.head);
    }
}
