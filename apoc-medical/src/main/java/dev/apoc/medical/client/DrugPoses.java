package dev.apoc.medical.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * The drug use motions in third person (#132): the arms of any humanoid model, set after vanilla has posed it
 * ({@code mixin.client.HumanoidModelMixin}, at the end of {@code HumanoidModel#setupAnim}). Angles in radians, written
 * for the arm holding the drug ("item") and the other one ("free") of someone standing; "in" turns an arm toward the
 * middle of the body, mirrored for the left arm. Crouching, the arms lean with the body as vanilla's do; lying on the
 * front (crawling, downed), the motion is moved from in front of the chest to just above the ground ahead of the head
 * ({@link #set}).
 */
public final class DrugPoses {
    private static final float PI = (float) Math.PI, TAU = PI * 2;
    /** How far vanilla turns the arms back when crouching, with the body leaning forward. */
    private static final float CROUCH = 0.4f;
    /**
     * Lying on the front: how much of an arm's angle below level the motion keeps (so the hands stay off the ground),
     * and how much of its turn in becomes a tilt in (an arm reaching ahead turns about itself rather than in).
     */
    private static final float LIE_DOWN = 0.3f, LIE_IN = 0.5f;

    /**
     * Set while the first-person arm is drawn ({@link DrugHands}): the player model is posed then too, but its arm is
     * placed by the first-person view, and only its forward angle is put back afterwards.
     */
    static boolean firstPerson;

    private DrugPoses() {}

    /** Poses the arms if {@code entity} is using a drug with a motion of apoc-medical's own; otherwise leaves them. */
    public static void apply(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        if (firstPerson) return;
        float partial = Math.max(0, Math.min(1, ageInTicks - entity.tickCount));
        DrugUse use = DrugUse.of(entity, partial);
        if (use == null) use = DrugUse.fromScreen(entity, partial);
        if (use == null) return;
        boolean right = use.itemArm() == HumanoidArm.RIGHT;
        ModelPart item = right ? model.rightArm : model.leftArm, free = right ? model.leftArm : model.rightArm;
        switch (use.animation()) {
            case WRAP -> {
                float a = TAU * use.phase();
                set(model, item, right, -1.05f + 0.22f * (float) Math.sin(a), 0.5f + 0.18f * (float) Math.cos(a), 0);
                set(model, free, !right, -1.05f - 0.22f * (float) Math.sin(a), 0.5f - 0.18f * (float) Math.cos(a), 0);
            }
            case TIGHTEN -> {
                float pull = use.pulse();
                set(model, item, right, -0.95f, 0.55f - 0.7f * pull, -0.15f * pull);
                set(model, free, !right, -0.95f, 0.55f - 0.7f * pull, -0.15f * pull);
            }
            case SPLINT -> {
                float press = use.pulse();
                set(model, item, right, -0.8f + 0.3f * press, 0.4f, 0);
                set(model, free, !right, -0.8f + 0.3f * press, 0.4f, 0);
            }
            case SEAR -> {
                float press = use.pulse();
                set(model, item, right, -0.8f + 0.3f * press, 0.55f, 0);
            }
            case PILL -> {
                float r = use.raise();
                set(model, item, right, -0.3f - 1.55f * r, 0.75f * r, 0);
            }
            case KIT -> {
                float reach = use.pulse();
                set(model, item, right, -0.75f, 0.35f, 0);
                set(model, free, !right, -0.7f - 0.35f * reach, 0.4f + 0.2f * reach, 0);
            }
            case INJECT -> {
                float p = use.pulse();
                set(model, item, right, -0.5f - 0.35f * p, 0.65f, 0.2f * p);
            }
            default -> {}
        }
    }

    /**
     * One arm of someone standing: forward/up by {@code x} (negative raises it; -π/2 is level), turned in by {@code in},
     * tilted in by {@code tilt}. Lying on the front ({@code swimAmount}, which vanilla also tips the whole model by), the
     * angle below level is measured from straight ahead of the head instead, cut down so the hands stay off the ground,
     * and the turn in becomes a tilt in.
     */
    private static void set(HumanoidModel<?> model, ModelPart arm, boolean right, float x, float in, float tilt) {
        if (model.crouching) x += CROUCH;
        float lie = model.swimAmount;
        if (lie > 0) {
            x += lie * (-PI + LIE_DOWN * (x + PI / 2) - x);
            tilt += lie * (-LIE_IN * in - tilt);
        }
        arm.xRot = x;
        arm.yRot = right ? -in : in;
        arm.zRot = right ? -tilt : tilt;
    }
}
