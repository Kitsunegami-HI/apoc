package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.raid.corpse.CorpsePose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * A player's model in a corpse's pose. Distances are in the model's pixels, 16 to a block before it is drawn at the
 * player's size: standing it is 32 high, its hips at 12 and its shoulders at 24, and it faces -z. A part's rotations are in
 * the model's own upside-down terms: an arm or leg swings forward as {@code xRot} falls, a left one out as {@code zRot} falls.
 */
final class CorpseBody {
    private static final float PIXEL = CorpseRenderer.SCALE / 16;
    private static final float RIGHT_ANGLE = (float) Math.PI / 2;

    private CorpseBody() {}

    /** Puts {@code model} in {@code pose}; {@code stack}, at the corpse's middle on the ground and facing -z, is laid with it. */
    static void pose(CorpsePose pose, PlayerModel<?> model, PoseStack stack) {
        ModelPart head = model.head, body = model.body, leftArm = model.leftArm, rightArm = model.rightArm, leftLeg = model.leftLeg, rightLeg = model.rightLeg;
        for (ModelPart part : new ModelPart[] {head, body, leftArm, rightArm, leftLeg, rightLeg}) part.resetPose();
        switch (pose) {
            case BACK -> {
                // The back of the skull level with the back.
                move(stack, 0, 2.5f, 0);
                stack.mulPose(Axis.XP.rotationDegrees(90));
                move(stack, 0, -16, 0);
                turn(head, 0, 0.35f, 0);
                head.z = -3.2f;
                turn(leftArm, 0, 0, -0.14f);
                turn(rightArm, -0.35f, 0, -0.55f);
                turn(leftLeg, 0, 0, -0.12f);
                turn(rightLeg, 0, 0, 0.05f);
            }
            case FRONT -> {
                move(stack, 0, 2.5f, 0);
                stack.mulPose(Axis.XP.rotationDegrees(-90));
                move(stack, 0, -16, 0);
                // The face to one side, an arm up past it.
                turn(head, 0, 1.35f, 0);
                head.z = 2.9f;
                turn(leftArm, (float) Math.PI, 0, 0.1f);
                turn(rightArm, 0, 0, 0.12f);
                turn(leftLeg, 0, 0, -0.05f);
                turn(rightLeg, 0, 0, 0.14f);
            }
            case CURLED -> {
                // On its left side, the arm and the leg under it drawn in to lie level with it.
                move(stack, 0, 4.5f, 0);
                stack.mulPose(Axis.ZP.rotationDegrees(90));
                move(stack, 0, -21, 5);
                turn(head, 1.2f, 0, 0);
                head.z = -1;
                leftArm.x = 1.5f;
                turn(leftArm, -1.05f, 0, 0);
                rightArm.x = -4;
                turn(rightArm, -1.3f, 0, 0);
                leftLeg.y = rightLeg.y = 10;
                turn(leftLeg, -RIGHT_ANGLE, 0, 0);
                turn(rightLeg, -1.85f, 0, 0);
            }
            case SITTING -> {
                // From the wall it leans on, 0.44 blocks behind.
                move(stack, 0, -10, 5);
                turn(head, 0.6f, 0.25f, 0);
                head.z = -1;
                turn(leftArm, -0.2f, 0, -0.1f);
                turn(rightArm, -0.35f, 0, 0.06f);
                turn(leftLeg, -RIGHT_ANGLE, -0.2f, 0);
                turn(rightLeg, -RIGHT_ANGLE, 0.3f, 0);
            }
            case STAIRS -> {
                move(stack, 0, -10, -1);
                turn(head, 0.7f, -0.2f, 0);
                turn(leftArm, -0.75f, 0, 0);
                turn(rightArm, -0.6f, 0, 0);
                turn(leftLeg, -0.8f, -0.15f, 0);
                turn(rightLeg, -0.95f, 0.15f, 0);
            }
        }
        model.hat.copyFrom(head);
        model.jacket.copyFrom(body);
        model.leftSleeve.copyFrom(leftArm);
        model.rightSleeve.copyFrom(rightArm);
        model.leftPants.copyFrom(leftLeg);
        model.rightPants.copyFrom(rightLeg);
    }

    private static void move(PoseStack stack, float x, float y, float z) {
        stack.translate(x * PIXEL, y * PIXEL, z * PIXEL);
    }

    private static void turn(ModelPart part, float x, float y, float z) {
        part.setRotation(x, y, z);
    }
}
