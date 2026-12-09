package dev.apoc.medical.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * The drug use motions in third person (#132): the arms of any humanoid model, set after vanilla has posed it
 * ({@code mixin.client.HumanoidModelMixin}, at the end of {@code HumanoidModel#setupAnim}). Angles in radians, written
 * for the arm holding the drug ("item") and the other one ("free"); "in" turns an arm toward the middle of the body,
 * mirrored for the left arm.
 */
public final class DrugPoses {
    private static final float TAU = (float) (Math.PI * 2);

    private DrugPoses() {}

    /** Poses the arms if {@code entity} is using a drug with a motion of apoc-medical's own; otherwise leaves them. */
    public static void apply(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        float partial = Math.max(0, Math.min(1, ageInTicks - entity.tickCount));
        DrugUse use = DrugUse.of(entity, partial);
        if (use == null) return;
        boolean right = use.itemArm() == HumanoidArm.RIGHT;
        ModelPart item = right ? model.rightArm : model.leftArm, free = right ? model.leftArm : model.rightArm;
        switch (use.animation()) {
            case WRAP -> {
                float a = TAU * use.phase();
                set(item, right, -1.05f + 0.22f * (float) Math.sin(a), 0.5f + 0.18f * (float) Math.cos(a), 0);
                set(free, !right, -1.05f - 0.22f * (float) Math.sin(a), 0.5f - 0.18f * (float) Math.cos(a), 0);
            }
            case TIGHTEN -> {
                float pull = use.pulse();
                set(item, right, -0.95f, 0.55f - 0.7f * pull, -0.15f * pull);
                set(free, !right, -0.95f, 0.55f - 0.7f * pull, -0.15f * pull);
            }
            case SPLINT -> {
                float press = use.pulse();
                set(item, right, -0.8f + 0.3f * press, 0.4f, 0);
                set(free, !right, -0.8f + 0.3f * press, 0.4f, 0);
            }
            case PILL -> {
                float r = use.raise();
                set(item, right, -0.3f - 1.55f * r, 0.75f * r, 0);
            }
            case KIT -> {
                float reach = use.pulse();
                set(item, right, -0.75f, 0.35f, 0);
                set(free, !right, -0.7f - 0.35f * reach, 0.4f + 0.2f * reach, 0);
            }
            default -> {}
        }
    }

    /** One arm: forward/up by {@code x} (negative raises it), turned in by {@code in}, tilted in by {@code tilt}. */
    private static void set(ModelPart arm, boolean right, float x, float in, float tilt) {
        arm.xRot = x;
        arm.yRot = right ? -in : in;
        arm.zRot = right ? -tilt : tilt;
    }
}
