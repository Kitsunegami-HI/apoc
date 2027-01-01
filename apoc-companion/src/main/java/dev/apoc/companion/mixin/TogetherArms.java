package dev.apoc.companion.mixin;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.client.render.FurReach;
import net.minecraft.client.model.geom.PartPose;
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
    @org.spongepowered.asm.mixin.Unique private PartPose companion$legL, companion$legR, companion$head, companion$body, companion$left, companion$right;
    @org.spongepowered.asm.mixin.Unique private float companion$leftScale, companion$rightScale;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void companion$reset(LivingEntity entity, float stride, float speed, float age, float yaw, float pitch, CallbackInfo ci) {
        if (companion$left == null) return;
        var model = (HumanoidModel<?>) (Object) this;
        model.leftArm.loadPose(companion$left);
        model.rightArm.loadPose(companion$right);
        model.leftArm.yScale = companion$leftScale;
        model.rightArm.yScale = companion$rightScale;
        if (companion$head != null) {
            model.head.loadPose(companion$head);
            model.body.loadPose(companion$body);
            model.hat.copyFrom(model.head);
            companion$head = null;
        }
        if (companion$legL != null) {
            model.leftLeg.loadPose(companion$legL);
            model.rightLeg.loadPose(companion$legR);
            companion$legL = null;
        }
        companion$left = null;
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
        if (player.isPassenger() && dev.apoc.companion.bond.Sofa.rider(player) != null) {
            for (var c : player.level().getEntitiesOfClass(CompanionEntity.class, player.getBoundingBox().inflate(1.8))) {
                if (!dev.apoc.companion.bond.Sofa.neighbours(player,c)) continue;
                companion$left = model.leftArm.storePose();
                companion$right = model.rightArm.storePose();
                companion$leftScale = model.leftArm.yScale;
                companion$rightScale = model.rightArm.yScale;
                companion$head = model.head.storePose();
                companion$body = model.body.storePose();
                companion$legL = model.leftLeg.storePose();
                companion$legR = model.rightLeg.storePose();
                for (var part : new ModelPart[]{model.body,model.head,model.leftArm,model.rightArm,model.leftLeg,model.rightLeg})
                    part.y += 1.85f;
                model.leftLeg.yRot = -.14f;
                model.rightLeg.yRot = .14f;
                model.leftArm.xRot = model.rightArm.xRot = -.73f;
                model.leftArm.yRot = .35f;
                model.rightArm.yRot = -.35f;
                float turn = dev.apoc.companion.bond.Together.opposite(c.reaction()) ? 1 : -1;
                model.head.yRot = net.minecraft.util.Mth.clamp(model.head.yRot,-.58f,.58f) + .18f*turn;
                model.head.xRot = .17f;
                model.hat.copyFrom(model.head);
                break;
            }
            return;
        }
        float recline = dev.apoc.companion.client.render.TenderMotion.reclining(player, age - player.tickCount);
        if (recline > 0) {
            companion$left = model.leftArm.storePose();
            companion$right = model.rightArm.storePose();
            companion$leftScale = model.leftArm.yScale;
            companion$rightScale = model.rightArm.yScale;
            companion$head = model.head.storePose();
            companion$body = model.body.storePose();
            companion$legL = model.leftLeg.storePose();
            companion$legR = model.rightLeg.storePose();
            model.leftLeg.xRot = model.rightLeg.xRot = -.384f * recline;
            model.head.yRot += (.25f - model.head.yRot) * recline;
            model.head.xRot += (-.24f - model.head.xRot) * recline;
            model.hat.copyFrom(model.head);
            arm(model.leftArm, -.19f * recline, 0, -.08f * recline);
            arm(model.rightArm, -.19f * recline, 0, .08f * recline);
            return;
        }
        float sit = dev.apoc.companion.client.render.CompanyMotion.seat(player, age - player.tickCount);
        if (FurReach.active(player) || sit > 0) {
            companion$left = model.leftArm.storePose();
            companion$right = model.rightArm.storePose();
            companion$leftScale = model.leftArm.yScale;
            companion$rightScale = model.rightArm.yScale;
            FurReach.apply(player, model.leftArm, 1);
            FurReach.apply(player, model.rightArm, -1);
            var partner = dev.apoc.companion.client.render.DuetMotion.partner(player);
            if (partner != null) {
                companion$head = model.head.storePose();
                companion$body = model.body.storePose();
                companion$legL = model.leftLeg.storePose();
                companion$legR = model.rightLeg.storePose();
                dev.apoc.companion.client.render.DuetMotion.follow(partner,model,age-player.tickCount);
                return;
            }
            if (sit > 0) {
                companion$head = model.head.storePose();
                companion$body = model.body.storePose();
                companion$legL = model.leftLeg.storePose();
                companion$legR = model.rightLeg.storePose();
                model.leftLeg.xRot = model.rightLeg.xRot = -1.56f * sit;
                model.leftLeg.yRot = .10f * sit;
                model.rightLeg.yRot = -.10f * sit;
                model.head.xRot += (.53f - model.head.xRot) * sit;
                for (var part : new ModelPart[]{model.body, model.head, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg})
                    part.y += 9.7f * sit;
                model.hat.copyFrom(model.head);
                return;
            }
            float w = FurReach.bend(player);
            if (w > 0) {
                companion$head = model.head.storePose();
                companion$body = model.body.storePose();
                model.body.xRot = .33f * w;
                model.head.xRot += (.36f - model.head.xRot) * w;
                model.head.zRot = -.09f * w;
                model.head.yRot *= 1 - w;
                for (var part : new ModelPart[]{model.body, model.head, model.leftArm, model.rightArm}) {
                    part.z -= 3.6f * w;
                    part.y += 3.1f * w;
                }
                model.hat.copyFrom(model.head);
            }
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
