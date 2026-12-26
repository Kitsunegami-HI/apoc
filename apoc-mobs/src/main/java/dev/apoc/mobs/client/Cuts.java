package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Where a head or a limb came off, the infected are crystal inside (design doc, mobs: splinters at the cut, no flesh): a
 * crust with a few points standing out of it, on the body and on what fell off it, glowing a little.
 */
public final class Cuts {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocMobs.id("infected"), "cut");
    private static final RenderType SKIN = RenderType.entityCutoutNoCull(ApocMobs.id("textures/entity/infected/cut.png"));
    private static final RenderType GLOW = RenderType.eyes(ApocMobs.id("textures/entity/infected/cut.png"));
    private static final float GLOWS = 0.35F;

    private Cuts() {}

    /** A model whose limbs' pivots can be found, as it was last posed. */
    public interface Joints {
        /** Moves {@code pose} from the model's root to {@code limb}'s pivot, turned as the limb is. */
        void toJoint(Limb limb, PoseStack pose);
    }

    /** One cut, four pixels square, its points standing up (model space: towards -y). */
    public static LayerDefinition create() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition crust = mesh.getRoot().addOrReplaceChild("crust",
                CubeListBuilder.create().texOffs(0, 0).addBox(-2, -1, -2, 4, 1, 4), PartPose.ZERO);
        crust.addOrReplaceChild("big",
                CubeListBuilder.create().texOffs(16, 0).addBox(-1, -3, -1, 2, 3, 2), PartPose.offsetAndRotation(-0.5F, -0.4F, 0.4F, 0.15F, 0.3F, -0.3F));
        crust.addOrReplaceChild("front",
                CubeListBuilder.create().texOffs(24, 0).addBox(-0.5F, -2, -0.5F, 1, 2, 1), PartPose.offsetAndRotation(1.1F, -0.6F, -1.1F, 0.35F, 0, 0.4F));
        crust.addOrReplaceChild("back",
                CubeListBuilder.create().texOffs(28, 0).addBox(-0.5F, -2, -0.5F, 1, 2, 1), PartPose.offsetAndRotation(1, -0.5F, 1.3F, -0.45F, 0, 0.2F));
        return LayerDefinition.create(mesh, 32, 16);
    }

    /**
     * Draws the cut where {@code limb} is joined on, {@code pose} being at its pivot: on the body, or on the
     * {@code fallen} limb, facing the other way.
     */
    static void draw(ModelPart cut, Limb limb, boolean fallen, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        // Arms are joined on a pixel inwards of their pivots, by their inner side; head and legs at the pivot, end on.
        float turn = switch (limb) {
            case HEAD -> 0;
            case RIGHT_ARM -> -90;
            case LEFT_ARM -> 90;
            case RIGHT_LEG, LEFT_LEG -> 180;
        };
        if (limb.isArm()) pose.translate(limb == Limb.RIGHT_ARM ? 1 / 16F : -1 / 16F, 0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(fallen ? turn + 180 : turn));
        cut.render(pose, buffers.getBuffer(SKIN), light, overlay);
        cut.render(pose, buffers.getBuffer(GLOW), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, CoreGlowLayer.grey(GLOWS));
        pose.popPose();
    }

    /** The cuts on a body, wherever it has lost something. */
    static final class Layer<T extends Infected, M extends EntityModel<T> & Joints> extends RenderLayer<T, M> {
        private final ModelPart cut;

        Layer(RenderLayerParent<T, M> parent, ModelPart cut) {
            super(parent);
            this.cut = cut;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount, float partialTick,
                           float ageInTicks, float netHeadYaw, float headPitch) {
            if (entity.isInvisible()) return;
            for (Limb limb : Limb.ALL) {
                if (!entity.limb(limb).gone()) continue;
                pose.pushPose();
                getParentModel().toJoint(limb, pose);
                draw(cut, limb, false, pose, buffers, light, LivingEntityRenderer.getOverlayCoords(entity, 0));
                pose.popPose();
            }
        }
    }
}
