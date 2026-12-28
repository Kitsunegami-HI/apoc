package dev.apoc.companion.mixin;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the ordinary carry layer, before vanilla copies the sleeves and worn armour. */
@Mixin(value = HumanoidModel.class, priority = 1250)
abstract class TogetherArms {
    @org.spongepowered.asm.mixin.Unique private ModelPart companion$scaled;
    @org.spongepowered.asm.mixin.Unique private float companion$size;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void companion$reset(LivingEntity entity, float stride, float speed, float age, float yaw, float pitch, CallbackInfo ci) {
        if (companion$scaled != null) {
            companion$scaled.yScale = companion$size;
            companion$scaled = null;
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void companion$arms(LivingEntity entity, float stride, float speed, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof Player player) || !player.isAlive() || player.isUsingItem() || player.swinging
                || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) return;
        var model = (HumanoidModel<?>) (Object) this;
        for (var passenger : player.getPassengers()) {
            if (passenger instanceof CompanionEntity c && c.togetherPose() == Pose.CRADLE && !c.downed() && !c.limp()) {
                arm(model.leftArm, -1.14f, .06f, -.05f);
                arm(model.rightArm, -.95f, -.08f, .04f);
                return;
            }
        }
        if (player.isVehicle()) return;
        var hand = dev.apoc.companion.client.render.FurReach.useLeft(player) ? model.leftArm : model.rightArm;
        companion$size = hand.yScale;
        if (dev.apoc.companion.client.render.FurReach.apply(player, hand)) {
            companion$scaled = hand;
            return;
        }
        for (var c : player.level().getEntitiesOfClass(CompanionEntity.class, player.getBoundingBox().inflate(1.7),
                her -> her.togetherPose().paired() && player.getUUID().equals(her.getOwnerUUID()))) {
            Pose pose = c.togetherPose();
            if (c.isPassenger() || c.downed() || c.limp() || c.isInvisible()
                    || pose.spot(player.position(), player.yBodyRot).distanceToSqr(c.position()) > .64) continue;
            switch (pose) {
                case EAR, TAIL -> { return; }
                case PAT -> arm(model.rightArm, -1.876f + .052f * (float) Math.sin(age * .5f), -.40f, .07f);
                case HUG -> {
                    arm(model.leftArm, -.98f, .11f, .05f);
                    arm(model.rightArm, -1.01f, -.13f, -.06f);
                }
                case HAND -> arm(model.leftArm, -.19f, 0, -.09f);
                case LEAN -> arm(model.leftArm, .42f, .35f, -.86f);
                default -> { }
            }
            return;
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static void arm(ModelPart arm, float x, float y, float z) {
        arm.xRot = x;
        arm.yRot = y;
        arm.zRot = z;
    }
}
