package dev.apoc.mobs.client.crow;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/**
 * A large-billed crow (hashibuto-garasu), the crow of Japan's towns: the heavy bill with its high ridge, the steep
 * forehead over it, a bull neck, wings that lie along the back like a tent. Boxes only.
 *
 * <pre>
 * root ─ body ─ neck ─ head ─ bill ─ bill_tip
 *      │      │             └ jaw
 *      │      ├ rump ─ tail_0 (middle) .. tail_4
 *      │      ├ right_arm ─ right_hand, right_blade      (the two pieces of a wing, and the second one closed)
 *      │      └ left_arm ─ left_hand, left_blade
 *      ├ right_leg ─ right_foot
 *      └ left_leg ─ left_foot
 * </pre>
 *
 * <p>Units are sixteenths of a block as in every model, but the texture has two texels to a unit (32 to a block, as our
 * other things): the layer says 64×32, the file is 128×64. Sizes are therefore in steps of a half. The texture is drawn
 * by {@code tools/art/apoc_art/crow.py}, which keeps the same list of boxes.
 *
 * <p>Everything it does is in {@link #pose}, out of a {@link CrowPose} alone.
 */
public class CrowModel<T extends Entity> extends HierarchicalModel<T> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("crow"), "main");
    public static final ResourceLocation TEXTURE = ApocMobs.id("textures/entity/crow.png");

    /** How far the body is reared when it stands, in degrees above the horizontal. */
    private static final float STANCE = 27;
    /** From the ground to the middle of the body when it stands. */
    private static final float HIPS = 3.6F;

    private final ModelPart root, body, neck, head, bill, jaw, rump, rightArm, rightHand, rightBlade, leftArm, leftHand, leftBlade, rightLeg, leftLeg, rightFoot, leftFoot;
    private final ModelPart[] tail = new ModelPart[5];
    private final Quaternionf turn = new Quaternionf(), folded = new Quaternionf();

    public CrowModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        neck = body.getChild("neck");
        head = neck.getChild("head");
        bill = head.getChild("bill");
        jaw = head.getChild("jaw");
        rump = body.getChild("rump");
        for (int i = 0; i < tail.length; i++) tail[i] = rump.getChild("tail_" + i);
        rightArm = body.getChild("right_arm");
        rightHand = rightArm.getChild("right_hand");
        rightBlade = rightArm.getChild("right_blade");
        leftArm = body.getChild("left_arm");
        leftHand = leftArm.getChild("left_hand");
        leftBlade = leftArm.getChild("left_blade");
        rightLeg = root.getChild("right_leg");
        leftLeg = root.getChild("left_leg");
        rightFoot = rightLeg.getChild("right_foot");
        leftFoot = leftLeg.getChild("left_foot");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -1.5F, -2.5F, 3, 3, 4), PartPose.offset(0, 24 - HIPS, 0.4F));
        PartDefinition neck = body.addOrReplaceChild("neck",
                CubeListBuilder.create().texOffs(0, 7).addBox(-1.25F, -1.25F, -1.2F, 2.5F, 2.5F, 2), PartPose.offset(0, -0.5F, -2.1F));
        PartDefinition head = neck.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(14, 0).addBox(-1, -1.25F, -1.9F, 2, 2, 2.5F), PartPose.offset(0, -0.8F, -0.8F));
        PartDefinition bill = head.addOrReplaceChild("bill",
                CubeListBuilder.create().texOffs(24, 0).addBox(-0.5F, -0.5F, -1.5F, 1, 1, 1.5F), PartPose.offset(0, -0.1F, -1.85F));
        bill.addOrReplaceChild("bill_tip",
                CubeListBuilder.create().texOffs(24, 3).addBox(-0.5F, 0, -1, 1, 1, 1), PartPose.offsetAndRotation(0, -0.5F, -1.15F, 0.45F, 0, 0));
        head.addOrReplaceChild("jaw",
                CubeListBuilder.create().texOffs(24, 5).addBox(-0.5F, 0, -1.5F, 1, 0.5F, 1.5F), PartPose.offset(0, 0.4F, -1.75F));
        PartDefinition rump = body.addOrReplaceChild("rump",
                CubeListBuilder.create().texOffs(10, 7).addBox(-1, -0.8F, -0.4F, 2, 1.5F, 1.5F), PartPose.offset(0, -0.4F, 1.3F));
        // The middle feather lies on top, the others under it, two by two.
        for (int i = 0; i < 5; i++) {
            int side = i == 0 ? 0 : i % 2 == 1 ? -1 : 1, out = (i + 1) / 2;
            rump.addOrReplaceChild("tail_" + i, CubeListBuilder.create().mirror(side > 0).texOffs(30, out == 0 ? 0 : 4)
                    .addBox(-0.75F, 0, 0, 1.5F, 0.25F, 3), PartPose.offset(side * 0.16F * out, -0.6F + 0.13F * out, 0.7F));
        }
        for (int side = -1; side <= 1; side += 2) {
            String name = side < 0 ? "right" : "left";
            PartDefinition arm = body.addOrReplaceChild(name + "_arm", CubeListBuilder.create().mirror(side > 0).texOffs(0, 12)
                    .addBox(side < 0 ? -3 : 0, -0.25F, -1, 3, 0.5F, 4), PartPose.offset(side * 1.35F, -0.9F, -1.6F));
            arm.addOrReplaceChild(name + "_hand", CubeListBuilder.create().mirror(side > 0).texOffs(14, 12)
                    .addBox(side < 0 ? -4.5F : 0, -0.15F, -1, 4.5F, 0.3F, 5), PartPose.offset(side * 2.9F, 0.03F, 0));
            // The hand closed: its feathers one over the other, a blade. It stands in for the hand of a folded wing.
            arm.addOrReplaceChild(name + "_blade", CubeListBuilder.create().mirror(side > 0).texOffs(0, 18)
                    .addBox(side < 0 ? -4.5F : 0, -0.1F, -0.9F, 4.5F, 0.3F, 1.5F), PartPose.offsetAndRotation(side * 1.3F, 0.02F, 0.1F, 0, side * -0.34F, 0));
            PartDefinition leg = root.addOrReplaceChild(name + "_leg", CubeListBuilder.create().mirror(side > 0)
                    .texOffs(34, 12).addBox(-0.5F, -0.6F, -0.75F, 1, 1.5F, 1.5F).texOffs(34, 16).addBox(-0.25F, 0.9F, -0.25F, 0.5F, 1.6F, 0.5F),
                    PartPose.offset(side * 0.8F, 21.5F, 0.6F));
            leg.addOrReplaceChild(name + "_foot", CubeListBuilder.create().mirror(side > 0).texOffs(37, 16)
                    .addBox(-0.75F, 0, -1.25F, 1.5F, 0.25F, 2), PartPose.offset(0, 2.25F, 0));
        }
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(T crow, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        pose(CrowActs.standing(crow.getId(), ageInTicks).withHead(netHeadYaw, headPitch, 0));
    }

    /** Puts every part where {@code p} says. Needs no entity. */
    public void pose(CrowPose p) {
        root.getAllParts().forEach(ModelPart::resetPose);
        float air = 1 - p.fold(), beat = air * (1 - p.glide());
        float brake = air * smooth((p.tail() - 0.6F) / 0.4F);
        float hop = p.walk() < 0 ? Math.abs(Mth.sin(p.walk() / 2)) : 0;
        float step = p.walk() > 0 ? Mth.sin(p.walk()) : 0, nod = p.walk() > 0 ? Mth.sin(p.walk() * 2) : 0;
        // A foot leaves the ground behind the body and comes down as it passes the other.
        float tread = -0.8F * step * (p.walk() > 0 ? Mth.cos(p.walk()) : 0);
        float up = Mth.sin(p.wing());

        // The trunk: reared on the ground, level in the air; bows as it crouches, rears again to brake.
        float pitch = Mth.lerp(air, STANCE - 24 * p.crouch(), 4 + 42 * brake) + 5 * hop;
        float low = (1 - air) * (0.95F * p.crouch() - 2.2F * hop - 0.12F * Math.abs(step));
        body.y += low + beat * 0.55F * Mth.sin(p.wing() + 0.5F);
        body.z -= (1 - air) * 0.8F * p.crouch();
        body.xRot = -pitch * Mth.DEG_TO_RAD;
        body.zRot = 0.06F * step;
        float fluff = 1 + 0.16F * p.puff() + 0.012F * Mth.sin(p.breath());
        body.xScale = fluff;
        body.yScale = 1 + 0.12F * p.puff() + 0.018F * Mth.sin(p.breath());

        // The neck takes a part of what the head does; both are turned against the ground, not against the trunk.
        float reach = p.crouch() * (1 - air), stretch = Math.max(0.6F * air * (1 - brake), reach);
        turned(neck, pitch, p.headYaw() * 0.35F, Mth.lerp(stretch, -24, 6) + p.headPitch() * 0.4F, p.headTilt() * 0.25F, 0);
        neck.z -= 0.9F * stretch + 0.45F * nod;
        neck.y += 0.35F * stretch + 0.2F * p.puff();
        float neckPitch = Mth.lerp(stretch, -24, 6) + p.headPitch() * 0.4F;
        turn.rotationZYX(neck.zRot, neck.yRot, neck.xRot).conjugate().rotateX(pitch * Mth.DEG_TO_RAD)
                .rotateY(p.headYaw() * Mth.DEG_TO_RAD).rotateX(p.headPitch() * Mth.DEG_TO_RAD).rotateZ(p.headTilt() * Mth.DEG_TO_RAD);
        set(head, turn);
        head.z += 0.35F * p.puff() - 0.25F * nod;
        head.y += 0.15F * p.puff();
        bill.xRot = -0.16F * p.beak();
        jaw.xRot = 0.42F * p.beak();

        // The tail: goes on from the back, dips with a bow and with each step, and fans out.
        rump.xRot = -Mth.DEG_TO_RAD * ((1 - air) * (1 + 17 * p.crouch() - 3 * nod) + 16 * brake + 3 * beat * up);
        float fan = Mth.lerp(air, 1.5F, 4) + 17 * p.tail();
        for (int i = 1; i < tail.length; i++) {
            int out = (i % 2 == 1 ? -1 : 1) * ((i + 1) / 2);
            tail[i].yRot = out * fan * Mth.DEG_TO_RAD;
            tail[i].x += out * 0.22F * Math.max(0.3F * air, p.tail());
        }

        wing(rightArm, rightHand, rightBlade, -1, p, up, beat, brake);
        wing(leftArm, leftHand, leftBlade, 1, p, up, beat, brake);

        // The legs: stand under it, step in turn, give as it crouches; drawn up under the tail in the air, out to land.
        leg(rightLeg, rightFoot, step, tread, low, hop, air, brake);
        leg(leftLeg, leftFoot, -step, tread, low, hop, air, brake);
    }

    private void wing(ModelPart arm, ModelPart hand, ModelPart blade, int side, CrowPose p, float up, float beat, float brake) {
        float air = 1 - p.fold();
        // Beating: the hand follows the arm late, and closes on the way up. Gliding: a shallow V, the tips bent up.
        float late = Mth.sin(p.wing() - 0.95F), rising = Math.max(0, Mth.cos(p.wing()));
        float lift = beat * (6 + 40 * up) + air * p.glide() * 11 + 8 * brake;
        float sweep = beat * (-6 * Mth.cos(p.wing()) + 8 * rising) - 8 * air - 8 * brake;
        turn.rotationZ(side * -lift * Mth.DEG_TO_RAD).rotateY(side * -sweep * Mth.DEG_TO_RAD).rotateX(-0.09F * brake);
        // Folded it points back, its upper side out, the front edge down and the feathers over the back.
        folded.rotationX(3 * Mth.DEG_TO_RAD).rotateY(side * -87 * Mth.DEG_TO_RAD).rotateX(84 * Mth.DEG_TO_RAD);
        turn.slerp(folded, p.fold());
        set(arm, turn);
        arm.x += side * p.fold() * 0.33F;
        arm.y += p.fold() * 1.45F;
        arm.z -= p.fold() * 0.3F;

        float bend = beat * (26 * late - 6) + air * p.glide() * 5;
        float close = beat * 22 * rising + 13 * air;
        turn.rotationZ(side * -bend * Mth.DEG_TO_RAD * (1 - p.fold())).rotateY(side * -close * Mth.DEG_TO_RAD * (1 - p.fold()));
        set(hand, turn);
        // The feathers close over each other as it folds: the hand slides in over the arm.
        hand.x -= side * p.fold() * 1.7F;
        arm.zScale = 1 - 0.27F * p.fold();
        hand.zScale = 1 - 0.65F * p.fold();
        blade.visible = p.fold() > 0.6F;
        hand.visible = !blade.visible;
    }

    private static void leg(ModelPart leg, ModelPart foot, float step, float tread, float low, float hop, float air, float brake) {
        float tuck = air * (1 - brake);
        float swing = Mth.lerp(tuck, 34 * step * (1 - air) - 18 * hop - 40 * brake, 78);
        leg.xRot = swing * Mth.DEG_TO_RAD;
        foot.xRot = Mth.DEG_TO_RAD * (tuck > 0.5F ? 60 : -swing * 0.9F);
        leg.y += Math.max(0, low) * 0.75F - 2.2F * hop * (1 - air) - 0.7F * tuck - Math.max(0, step > 0 ? tread : -tread) * (1 - air);
        leg.yScale = 1 - 0.32F * Math.max(0, low);
    }

    /** Turns {@code part}, which sits on a trunk reared by {@code reared} degrees, to look so against the ground. */
    private void turned(ModelPart part, float reared, float yaw, float pitch, float tilt, float roll) {
        turn.rotationX(reared * Mth.DEG_TO_RAD).rotateY(yaw * Mth.DEG_TO_RAD).rotateX(pitch * Mth.DEG_TO_RAD).rotateZ(tilt * Mth.DEG_TO_RAD);
        set(part, turn);
    }

    private static void set(ModelPart part, Quaternionf to) {
        // By hand: the JOML the game ships (1.10.5) has a wrong sign in getEulerAnglesZYX.
        float x = to.x, y = to.y, z = to.z, w = to.w;
        part.setRotation((float) Mth.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y)), (float) Math.asin(Mth.clamp(2 * (w * y - x * z), -1, 1)),
                (float) Mth.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z)));
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
