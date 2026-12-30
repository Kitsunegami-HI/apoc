package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.Ray;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector3f;

/**
 * The infected's model, built in code from vanilla model parts (design doc, art: no GeckoLib, so ETF and EMF can redraw
 * it). A humanoid whose trunk hinges at the hips, so a lean, a lunge or lying down moves head and arms with it:
 *
 * <pre>
 * root ─ body (hips) ─ head ─ core
 *      │             ├ right_arm ─ crystals ─ crystal_big, crystal_front, crystal_back
 *      │             └ left_arm
 *      ├ right_leg
 *      └ left_leg
 * </pre>
 *
 * The part names are what the keyframe animations ({@link InfectedAnimations}) and resource packs address. The texture
 * is a 64×64 humanoid sheet; the core, a crystal on the forehead, sits at 0,32. An elite (design decision 40) has a
 * cluster of crystals bursting from its right shoulder, drawn only for elites, from the top right of the sheet (48,0 to
 * 64,6), which the body otherwise leaves unused.
 *
 * <p>Clothes that stand off the body (hair, a hood, a coat's hem) are a second model drawn over the first, as the
 * drowned's outer layer is ({@link #OUTER}, #88): the same parts and sheet layout, a little larger (the head by half a
 * pixel, the rest by a quarter) and without the core, posed by the same animations. Its texture leaves the hood clear in
 * front of the core ({@link #CORE_WINDOW}).
 */
public class InfectedModel extends HierarchicalModel<Infected> implements Cuts.Joints, ArmedModel {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("infected"), "main");
    public static final ModelLayerLocation OUTER = new ModelLayerLocation(ApocMobs.id("infected"), "outer");
    /**
     * The texels of the outer layer's head front that lie in front of the core ({@code u, v, width, height}): an outer
     * texture leaves them clear, or the hood hides the core and its glow (the core stands only a tenth of a pixel proud of
     * the hood). Checked against the models and the shipped textures by {@code InfectedModelTest}.
     */
    public static final int[] CORE_WINDOW = {10, 9, 4, 3};

    private final ModelPart root;
    private final ModelPart body;
    private final ModelPart head;
    private final Map<Limb, ModelPart> limbs = new EnumMap<>(Limb.class);
    /** An elite's shoulder crystals; null in the outer layer, which has none. */
    private final @Nullable ModelPart crystals;
    private final Vector3f scratch = new Vector3f();

    public InfectedModel(ModelPart root) {
        this.root = root;
        this.body = root.getChild("body");
        this.head = body.getChild("head");
        limbs.put(Limb.RIGHT_ARM, body.getChild("right_arm"));
        limbs.put(Limb.LEFT_ARM, body.getChild("left_arm"));
        limbs.put(Limb.RIGHT_LEG, root.getChild("right_leg"));
        limbs.put(Limb.LEFT_LEG, root.getChild("left_leg"));
        limbs.put(Limb.HEAD, head);
        ModelPart rightArm = limbs.get(Limb.RIGHT_ARM);
        this.crystals = rightArm.hasChild("crystals") ? rightArm.getChild("crystals") : null;
    }

    public static LayerDefinition createBodyLayer() {
        return create(CubeDeformation.NONE, CubeDeformation.NONE, true);
    }

    /** The outer layer: the same body a little larger, without the core. */
    public static LayerDefinition createOuterLayer() {
        return create(new CubeDeformation(0.5F), new CubeDeformation(0.25F), false);
    }

    private static LayerDefinition create(CubeDeformation head, CubeDeformation rest, boolean core) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // Pixel units, y down, the ground at y = 24. The body pivots at the hips (12 px up).
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(16, 16).addBox(-4, -12, -2, 8, 12, 4, rest), PartPose.offset(0, 12, 0));
        PartDefinition skull = body.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8, head), PartPose.offset(0, -12, 0));
        // The core: a crystal set in the forehead, standing a little proud of the face (and of the hood).
        if (core) skull.addOrReplaceChild("core",
                CubeListBuilder.create().texOffs(0, 32).addBox(-2, -7, -4.6F, 4, 3, 1), PartPose.ZERO);
        PartDefinition rightArm = body.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 16).addBox(-3, -2, -2, 4, 12, 4, rest), PartPose.offset(-5, -10, 0));
        if (core) {
            // An elite's crystals (the body only, like the core): a cluster on top of the right shoulder, the big one
            // leaning outwards, two small ones at its front and back.
            PartDefinition crystals = rightArm.addOrReplaceChild("crystals", CubeListBuilder.create(), PartPose.offset(-1.5F, -2, 0));
            crystals.addOrReplaceChild("crystal_big",
                    CubeListBuilder.create().texOffs(48, 0).addBox(-1, -4, -1, 2, 4, 2), PartPose.rotation(0.15F, 0, -0.35F));
            crystals.addOrReplaceChild("crystal_front",
                    CubeListBuilder.create().texOffs(56, 0).addBox(-0.5F, -3, -0.5F, 1, 3, 1), PartPose.offsetAndRotation(1, 0, -1.2F, -0.45F, 0, -0.1F));
            crystals.addOrReplaceChild("crystal_back",
                    CubeListBuilder.create().texOffs(60, 0).addBox(-0.5F, -2, -0.5F, 1, 2, 1), PartPose.offsetAndRotation(-1, 0.5F, 1.2F, 0.5F, 0, -0.7F));
        }
        body.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(32, 48).addBox(-1, -2, -2, 4, 12, 4, rest), PartPose.offset(5, -10, 0));
        root.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(0, 16).addBox(-2, 0, -2, 4, 12, 4, rest), PartPose.offset(-1.9F, 12, 0));
        root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(16, 48).addBox(-2, 0, -2, 4, 12, 4, rest), PartPose.offset(1.9F, 12, 0));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(Infected entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        root.getAllParts().forEach(ModelPart::resetPose);
        // What came off is not drawn.
        limbs.forEach((limb, part) -> part.visible = !entity.limb(limb).gone());
        showCrystals(entity.isElite());
        if (entity.getVehicle() instanceof Ray) {
            float sway = Mth.sin(ageInTicks * 0.15F) * 0.12F;
            limbs.get(Limb.LEFT_ARM).xRot = limbs.get(Limb.RIGHT_ARM).xRot = -2.95F;
            limbs.get(Limb.LEFT_LEG).xRot = 0.18F + sway;
            limbs.get(Limb.RIGHT_LEG).xRot = 0.18F - sway;
            head.xRot = 0.35F;
            return;
        }
        if (entity.justLanded()) {
            body.y += 3;
            body.xRot = 0.7F;
            limbs.get(Limb.LEFT_LEG).y += 3;
            limbs.get(Limb.RIGHT_LEG).y += 3;
            limbs.get(Limb.LEFT_LEG).xRot = -0.72F;
            limbs.get(Limb.RIGHT_LEG).xRot = -0.72F;
            return;
        }
        WaterAnimations.Now own = WaterAnimations.of(entity, ageInTicks);
        if (own != null) {
            play(own.animation(), own.millis(), 1.0F);
        } else if (entity.dormancy() == Infected.LYING) {
            play(InfectedAnimations.PLAY_DEAD, 0, 1.0F);
        } else if (entity.dormancy() == Infected.LEANING) {
            play(InfectedAnimations.SLUMP, 0, 1.0F);
        } else if (entity instanceof Finned && entity.dormancy() == Infected.STANDING) {
            play(InfectedAnimations.HANG, (long) ((ageInTicks + entity.getId() * 37) * 50), 1.0F);
        } else if (entity instanceof Finned && entity.isInWater()) {
            play(InfectedAnimations.LIE, 0, 1.0F);
            animateWalk(InfectedAnimations.SWIM, limbSwing, limbSwingAmount, 1.2F, 1.5F);
        } else if (entity.dormancy() == Infected.STANDING) {
            // Each a little further on in it than the next, or a group of them would sway like one.
            play(InfectedAnimations.STAND_UNDER, (long) ((ageInTicks + entity.getId() * 37) * 50), 1.0F);
        } else if (entity instanceof WaterInfected of && (of.holds() != null || of.clings())) {
            play(InfectedAnimations.CLING, (long) (ageInTicks * 50), 1.0F);
        } else if (entity instanceof WaterInfected of && of.rising()) {
            play(InfectedAnimations.RISE, (long) (ageInTicks * 50), 1.0F);
        } else if (entity.isLying()) {
            // Flat on its belly (the renderer lays it down): head up, pulling itself along with the arms.
            play(InfectedAnimations.LIE, 0, 1.0F);
            animateWalk(InfectedAnimations.CRAWL, limbSwing, limbSwingAmount, 2.0F, 2.5F);
            // Its back faces up now, so looking about is a turn about the body's z.
            head.zRot -= Mth.clamp(netHeadYaw, -50, 50) * Mth.DEG_TO_RAD;
        } else {
            // Always a little sway; walking and running on top, scaled by how fast it goes. A shattered core freezes it
            // where it stood (the sway stops at the moment of death).
            float swayAt = entity.isShattered() ? ageInTicks - entity.deathTime : ageInTicks;
            play(InfectedAnimations.IDLE, (long) (swayAt * 50), 1.0F);
            AnimationDefinition gait = entity.archetype().sprints() && entity.isSprinting()
                    ? InfectedAnimations.RUN : InfectedAnimations.SHAMBLE;
            animateWalk(gait, limbSwing, limbSwingAmount, 2.0F, 2.5F);
            // The head turns as the entity looks, less the lean of the trunk it rides on.
            head.yRot += Mth.clamp(netHeadYaw, -60, 60) * Mth.DEG_TO_RAD;
            head.xRot += Mth.clamp(headPitch, -40, 50) * Mth.DEG_TO_RAD;
        }
        if (entity.isClimbing()) play(InfectedAnimations.CLIMB, (long) (ageInTicks * 50), 1.0F);
        if (entity.act() != 0 && !entity.isDeadOrDying()) act(entity, ageInTicks);
        animate(entity.attackAnimation, entity instanceof Finned ? InfectedAnimations.SLASH : InfectedAnimations.ATTACK, ageInTicks);
        animate(entity.biteAnimation, InfectedAnimations.BITE, ageInTicks);
    }

    /** What it is at: winding up played out over as long as that takes, going at it over and over. */
    private void act(Infected entity, float ageInTicks) {
        long now = (long) (ageInTicks * 50);
        boolean windingUp = entity.act() > 0;
        switch (entity.archetype()) {
            case LUNGER, BLOATER, FESTERER, FLOATER -> play(InfectedAnimations.SWELL, now, 1);
            case SPITTER -> play(InfectedAnimations.RETCH, through(entity, ageInTicks, InfectedAnimations.RETCH), 1);
            case SCORCHER -> {
                if (windingUp) play(InfectedAnimations.INHALE, through(entity, ageInTicks, InfectedAnimations.INHALE), 1);
                else play(InfectedAnimations.BREATHE, now, 1);
            }
            case SCREAMER, RESONATOR, LURER -> {
                if (windingUp) play(InfectedAnimations.DRAW_BREATH, through(entity, ageInTicks, InfectedAnimations.DRAW_BREATH), 1);
                else play(InfectedAnimations.SCREAM, now, 1);
            }
            case GUNNER -> {
                float progress = entity.actProgress(ageInTicks - entity.tickCount);
                float up = windingUp ? progress : 1;
                float kick = entity.act() == -4 ? (1 - progress) * 0.18F : 0;
                float pitch = head.xRot - Mth.HALF_PI - kick;
                ModelPart right = part(Limb.RIGHT_ARM), left = part(Limb.LEFT_ARM);
                right.xRot = Mth.lerp(up, right.xRot, pitch);
                right.yRot = Mth.lerp(up, right.yRot, head.yRot - 0.2F);
                left.xRot = Mth.lerp(up, left.xRot, pitch + 0.12F);
                left.yRot = Mth.lerp(up, left.yRot, head.yRot + 0.6F);
            }
            case BREAKER -> {
                AnimationDefinition swing = windingUp ? InfectedAnimations.HEAVE : InfectedAnimations.SMASH;
                play(swing, through(entity, ageInTicks, swing), 1);
            }
            default -> {}
        }
    }

    /** As far into {@code animation}, in milliseconds, as the entity is through what it is at. */
    private static long through(Infected entity, float ageInTicks, AnimationDefinition animation) {
        return (long) (entity.actProgress(ageInTicks - entity.tickCount) * animation.lengthInSeconds() * 1000);
    }

    /** The head, an arm or a leg, with all that hangs on it. */
    ModelPart part(Limb limb) {
        return limbs.get(limb);
    }

    /** Has {@code growth}'s limbs as this body's are now. */
    void carry(Growth growth) {
        growth.body.copyFrom(body);
        limbs.forEach((limb, part) -> {
            ModelPart over = growth.part(limb);
            over.copyFrom(part);
            over.visible = part.visible;
        });
    }

    /** Whether to draw an elite's shoulder crystals. */
    void showCrystals(boolean show) {
        if (crystals != null) crystals.visible = show;
    }

    @Override
    public void translateToHand(HumanoidArm arm, PoseStack pose) {
        toJoint(arm == HumanoidArm.RIGHT ? Limb.RIGHT_ARM : Limb.LEFT_ARM, pose);
    }

    @Override
    public void toJoint(Limb limb, PoseStack pose) {
        if (!limb.isLeg()) body.translateAndRotate(pose);
        limbs.get(limb).translateAndRotate(pose);
    }

    private void play(AnimationDefinition animation, long millis, float scale) {
        KeyframeAnimations.animate(this, animation, millis, scale, scratch);
    }
}
