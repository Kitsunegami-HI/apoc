package dev.apoc.companion.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import dev.apoc.companion.geo.util.RenderUtil;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws her: her outfit's model at half size (her models are made at two units a pixel), posed by her clips, with what
 * she wears fitted to her ({@link ArmourFits}) and what she holds at her hands' locators ({@code RightHandLocator},
 * {@code LeftHandLocator}, as on TLM's maids). Her cubes under what she wears that would poke through are left out.
 */
public final class CompanionRenderer extends EntityRenderer<CompanionEntity> {
    /** Her models are drawn at half size. */
    public static final float SCALE = 0.5F;
    /** What she holds is drawn at this share of a block per player-model unit: a player's items, a little smaller, as she is. */
    private static final float HELD = 0.85F * 0.9375F;
    /** Layers of her clips, lowest first: the whole body, then what she does over it. */
    public static final String BASE = "base", ACTION = "action";

    private final Map<CompanionEntity, Animator> animators = new WeakHashMap<>();
    private final ItemRenderer items;

    public CompanionRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.4F;
        this.items = context.getItemRenderer();
    }

    @Override
    public ResourceLocation getTextureLocation(CompanionEntity companion) {
        return companion.outfit().texture();
    }

    @Override
    public void render(CompanionEntity companion, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        CompanionModels.Loaded loaded = CompanionModels.of(companion.outfit());
        // Invisible, she is not drawn, nor what she wears or holds (her name is, as vanilla's are).
        if (loaded == null || companion.isInvisibleTo(net.minecraft.client.Minecraft.getInstance().player)) {
            super.render(companion, yaw, partialTick, pose, buffers, light);
            return;
        }
        Rig rig = loaded.rig();
        float now = (companion.tickCount + partialTick) / 20F;
        animate(companion, loaded, now, partialTick);

        pose.pushPose();
        float bodyYaw = Mth.rotLerp(partialTick, companion.yBodyRotO, companion.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
        if (companion.deathTime > 0) {
            float fall = Mth.sqrt((companion.deathTime + partialTick - 1) / 20F * 1.6F);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(fall, 1) * 90));
        }
        pose.scale(SCALE, SCALE, SCALE);

        ArmourFits.Worn worn = ArmourFits.worn(companion, rig);
        Map<String, Integer> index = ArmourFits.boneIndex(rig);
        PoseStack.Pose[] poses = new PoseStack.Pose[index == null ? rig.bones().size() : index.size()];
        int overlay = LivingEntityRenderer.getOverlayCoords(companion, 0);
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(companion)));
        for (GeoBone bone : rig.model().topLevelBones()) draw(pose, bone, body, light, overlay, worn.hidden(), index, poses);

        for (ArmourFits.Piece piece : worn.pieces()) {
            for (ArmourFits.Layer layer : piece.layers()) {
                piece.mesh().render(poses, buffers.getBuffer(layer.type()), ArmourFits.light(layer, light), OverlayTexture.NO_OVERLAY, layer.colour());
            }
        }
        held(companion, rig, index, poses, pose, buffers, light);
        pose.popPose();
        super.render(companion, yaw, partialTick, pose, buffers, light);
    }

    /** Her clips: idle under everything; a wave when she has just greeted someone. Her head turns to where she looks. */
    private void animate(CompanionEntity companion, CompanionModels.Loaded loaded, float now, float partialTick) {
        Animator animator = animators.computeIfAbsent(companion, c -> new Animator(BASE, ACTION));
        Clip idle = loaded.clips().get("idle"), welcome = loaded.clips().get("act_welcome");
        if (idle != null) animator.play(BASE, idle, 0.2F, now);
        if (welcome != null && companion.tickCount - companion.greeted < 2 && animator.playing(ACTION) != welcome) animator.play(ACTION, welcome, 0.15F, now);
        animator.apply(loaded.rig(), now);
        GeoBone head = loaded.rig().bone("Head");
        if (head != null) {
            float headYaw = Mth.rotLerp(partialTick, companion.yHeadRotO, companion.yHeadRot) - Mth.rotLerp(partialTick, companion.yBodyRotO, companion.yBodyRot);
            float pitch = Mth.lerp(partialTick, companion.xRotO, companion.getXRot());
            head.updateRotation(head.getRotX() - pitch * Mth.DEG_TO_RAD, head.getRotY() - Mth.wrapDegrees(headYaw) * Mth.DEG_TO_RAD, head.getRotZ());
        }
        if (companion.downed()) {
            GeoBone root = loaded.rig().bone("Root");
            // Until there is a downed clip: she lies on her back.
            if (root != null) root.updateRotation(root.getRotX() + Mth.HALF_PI, root.getRotY(), root.getRotZ());
        }
    }

    private void draw(PoseStack pose, GeoBone bone, VertexConsumer buffer, int light, int overlay, Set<GeoCube> hidden,
                      Map<String, Integer> index, PoseStack.Pose[] poses) {
        pose.pushPose();
        RenderUtil.prepMatrixForBone(pose, bone);
        if (index != null) {
            Integer i = index.get(bone.getName());
            if (i != null) poses[i] = pose.last().copy();
        }
        if (!bone.isHidden()) {
            for (GeoCube cube : bone.getCubes()) {
                if (hidden.contains(cube)) continue;
                pose.pushPose();
                RenderUtil.prepMatrixForCube(pose, cube);
                cube(pose, cube, buffer, light, overlay);
                pose.popPose();
            }
        }
        if (!bone.isHidingChildren()) {
            for (GeoBone child : bone.getChildBones()) draw(pose, child, buffer, light, overlay, hidden, index, poses);
        }
        pose.popPose();
    }

    private static void cube(PoseStack pose, GeoCube cube, VertexConsumer buffer, int light, int overlay) {
        Matrix3f normalPose = pose.last().normal();
        Matrix4f posePose = pose.last().pose();
        Vector3f p = new Vector3f();
        for (GeoQuad quad : cube.quads()) {
            if (quad == null) continue;
            Vector3f n = normalPose.transform(new Vector3f(quad.normal()));
            if (RenderUtil.isFlatQuad(cube, quad) && !RenderUtil.isFacingCamera(n, posePose.transformPosition(new Vector3f(quad.vertices()[0].position())))) n.negate();
            for (GeoVertex v : quad.vertices()) {
                posePose.transformPosition(v.position(), p);
                buffer.addVertex(p.x, p.y, p.z, -1, v.texU(), v.texV(), overlay, light, n.x, n.y, n.z);
            }
        }
    }

    /** What she holds, at her hands' locators, at a player's size (her model is at half size, the items are not). */
    private void held(CompanionEntity companion, Rig rig, Map<String, Integer> index, PoseStack.Pose[] poses, PoseStack pose,
                      MultiBufferSource buffers, int light) {
        if (index == null) return;
        for (HumanoidArm arm : HumanoidArm.values()) {
            boolean right = arm == HumanoidArm.RIGHT;
            ItemStack stack = right == (companion.getMainArm() == HumanoidArm.RIGHT) ? companion.getMainHandItem() : companion.getOffhandItem();
            if (stack.isEmpty()) continue;
            String name = right ? "RightHandLocator" : "LeftHandLocator";
            GeoBone locator = rig.bone(name);
            Integer i = index.get(name);
            if (locator == null || i == null || poses[i] == null) continue;
            pose.pushPose();
            pose.last().pose().set(poses[i].pose());
            pose.last().normal().set(poses[i].normal());
            pose.translate(locator.getPivotX() / 16F, locator.getPivotY() / 16F, locator.getPivotZ() / 16F);
            pose.scale(HELD / SCALE, HELD / SCALE, HELD / SCALE);
            // Her bones are y up; vanilla's arm, which third-person items are made for, is y down and turned round.
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            items.renderStatic(companion, stack, right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                    !right, pose, buffers, companion.level(), light, OverlayTexture.NO_OVERLAY, companion.getId());
            pose.popPose();
        }
    }
}
