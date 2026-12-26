package dev.apoc.medical.mixin.client;

import dev.apoc.medical.client.DrugPoses;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The drug use motions in third person (#132; {@link DrugPoses}), once vanilla has posed the model. A custom
 * {@code HumanoidModel.ArmPose} would need an enum extension declared in {@code neoforge.mods.toml}, which comes from
 * the template all the mods share; this does the same from inside the mod. Player models copy the sleeves from the arms
 * afterwards, and armour copies the arms, so both follow. Carrying on the shoulder too ({@code CarryPoses}),
 * and the limbs that are off ({@code Stumps}) or prosthetics ({@code MechanicalLimbs}).
 *
 * <p>Its priority puts it after other mods' at the same place: a gun mod's hold on the arms is what a missing one takes over from.
 */
@Mixin(value = HumanoidModel.class, priority = 1100)
public abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void apoc_medical$drugMotion(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
            float headPitch, CallbackInfo ci) {
        DrugPoses.apply((HumanoidModel<?>) (Object) this, entity, ageInTicks);
        dev.apoc.medical.client.CarryPoses.apply((HumanoidModel<?>) (Object) this, entity);
        dev.apoc.medical.client.Stumps.hide((HumanoidModel<?>) (Object) this, entity);
        dev.apoc.medical.client.MechanicalLimbs.hide((HumanoidModel<?>) (Object) this, entity);
    }
}
