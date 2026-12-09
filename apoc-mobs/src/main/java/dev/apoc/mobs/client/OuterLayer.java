package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * The outer layer (#88): hair, hoods and hems, drawn as a second body a little larger than the first, as the drowned's
 * outer layer is. It takes the body's pose as the body was just drawn, so it hides the same severed limbs, reddens when
 * hurt, and does not glow.
 */
public class OuterLayer extends RenderLayer<Infected, InfectedModel> {
    /** The parts the outer layer copies from the body: every part the animations and {@code setupAnim} move or hide. */
    static final String[] PARTS = {"body", "head", "right_arm", "left_arm", "right_leg", "left_leg"};

    private final InfectedModel model;
    private final ModelPart[] outer = new ModelPart[PARTS.length], body = new ModelPart[PARTS.length];
    private final RenderType renderType;

    public OuterLayer(RenderLayerParent<Infected, InfectedModel> parent, EntityModelSet models, ResourceLocation texture) {
        super(parent);
        this.model = new InfectedModel(models.bakeLayer(InfectedModel.OUTER));
        for (int i = 0; i < PARTS.length; i++) {
            outer[i] = model.getAnyDescendantWithName(PARTS[i]).orElseThrow();
            body[i] = parent.getModel().getAnyDescendantWithName(PARTS[i]).orElseThrow();
        }
        this.renderType = RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Infected entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible()) return;
        // The body has been posed (and drawn) for this frame already: copy it rather than animate a second time.
        for (int i = 0; i < PARTS.length; i++) {
            outer[i].copyFrom(body[i]);
            outer[i].visible = body[i].visible;
        }
        model.renderToBuffer(pose, buffers.getBuffer(renderType), light, LivingEntityRenderer.getOverlayCoords(entity, 0), -1);
    }
}
