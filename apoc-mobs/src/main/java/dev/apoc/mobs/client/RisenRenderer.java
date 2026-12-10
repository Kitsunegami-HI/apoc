package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Risen;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/**
 * Draws one who has risen: vanilla's player model in the dead player's skin, gone gray, with the arms of a zombie, what
 * they wore and held, and the core in the forehead. The default skin stands in until theirs arrives.
 */
public class RisenRenderer extends HumanoidMobRenderer<Risen, PlayerModel<Risen>> {
    public static final ModelLayerLocation CORE = new ModelLayerLocation(ApocMobs.id("risen"), "core");
    /** The size vanilla draws players at. */
    private static final float SCALE = 0.9375F;
    /** What the skin's colours are multiplied by. */
    private static final int GRAY = 0xFF9C9C94;

    private final PlayerModel<Risen> wide, slim;
    private final Map<UUID, CompletableFuture<PlayerSkin>> skins = new HashMap<>();

    public RisenRenderer(EntityRendererProvider.Context context) {
        super(context, new Body(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        wide = model;
        slim = new Body(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new Core(this, context.bakeLayer(CORE)));
    }

    /** The core alone: the infected's ({@link InfectedModel}), standing out far enough for a helmet not to cover it. */
    public static LayerDefinition createCore() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 32).addBox(-2, -7, -5.4F, 4, 3, 1), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    private PlayerSkin skin(Risen risen) {
        UUID owner = risen.owner().orElse(Util.NIL_UUID);
        return skins.computeIfAbsent(owner, id -> SkullBlockEntity.fetchGameProfile(id)
                .thenCompose(profile -> profile.map(p -> Minecraft.getInstance().getSkinManager().getOrLoad(p))
                        .orElseGet(() -> CompletableFuture.completedFuture(DefaultPlayerSkin.get(id)))))
                .getNow(DefaultPlayerSkin.get(owner));
    }

    @Override
    public void render(Risen entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model = skin(entity).model() == PlayerSkin.Model.SLIM ? slim : wide;
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Risen entity) {
        return skin(entity).texture();
    }

    @Override
    protected void scale(Risen entity, PoseStack pose, float partialTick) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    /** Lying and dying as the rest of the infected ({@link InfectedRenderer}). */
    @Override
    protected void setupRotations(Risen entity, PoseStack pose, float bob, float yBodyRot, float partialTick, float scale) {
        super.setupRotations(entity, pose, bob, yBodyRot, partialTick, scale);
        if (entity.isLying()) {
            pose.translate(0, (float) HitLocator.LYING_NECK.y, 1.5F);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
        }
    }

    @Override
    protected float getFlipDegrees(Risen entity) {
        return entity.isShattered() ? 0 : super.getFlipDegrees(entity);
    }

    /** The player's model, gray, its arms held out, without the limbs it has lost. */
    private static final class Body extends PlayerModel<Risen> {
        Body(ModelPart root, boolean slim) {
            super(root, slim);
        }

        @Override
        public void setupAnim(Risen entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
            // The renderer sets it from the pose, which lies flat for a crawler; it is laid down there already.
            swimAmount = 0;
            super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
            AnimationUtils.animateZombieArms(leftArm, rightArm, entity.isAggressive(), attackTime, ageInTicks);
            rightSleeve.copyFrom(rightArm);
            leftSleeve.copyFrom(leftArm);
            show(entity, Limb.RIGHT_ARM, rightArm, rightSleeve);
            show(entity, Limb.LEFT_ARM, leftArm, leftSleeve);
            show(entity, Limb.RIGHT_LEG, rightLeg, rightPants);
            show(entity, Limb.LEFT_LEG, leftLeg, leftPants);
        }

        private static void show(Risen entity, Limb limb, ModelPart part, ModelPart sleeve) {
            part.visible = sleeve.visible = entity.limb(limb) != Limb.State.SEVERED;
        }

        @Override
        public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
            super.renderToBuffer(pose, buffer, light, overlay, FastColor.ARGB32.multiply(color, GRAY));
        }
    }

    /** The core in the forehead, and its glow ({@link CoreGlowLayer}), in the shambler's textures. */
    private static final class Core extends RenderLayer<Risen, PlayerModel<Risen>> {
        private final InfectedRenderer.Textures textures = InfectedRenderer.Textures.of(InfectedTypes.SHAMBLER.getId());
        private final ModelPart core;

        Core(RisenRenderer parent, ModelPart core) {
            super(parent);
            this.core = core;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, Risen entity, float limbSwing, float limbSwingAmount, float partialTick,
                           float ageInTicks, float netHeadYaw, float headPitch) {
            pose.pushPose();
            getParentModel().head.translateAndRotate(pose);
            core.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(textures.skin())), light, OverlayTexture.NO_OVERLAY);
            float brightness = entity.isShattered() ? 1 : CoreGlowLayer.WHOLE + (1 - CoreGlowLayer.WHOLE) * (1 - entity.coreLeft());
            core.render(pose, buffers.getBuffer(RenderType.eyes(textures.glow())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, CoreGlowLayer.grey(brightness));
            float flash = entity.isShattered() ? 1 - (entity.deathTime + partialTick) / CoreGlowLayer.FLASH_TICKS : 0;
            if (flash > 0) {
                core.render(pose, buffers.getBuffer(RenderType.eyes(textures.flash())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, CoreGlowLayer.grey(flash));
            }
            pose.popPose();
        }
    }
}
