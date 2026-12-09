package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.entity.Infected;
import java.util.function.Function;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * The outer layer (#88): hair, hoods and hems, drawn as a second body a little larger than the first, as the drowned's
 * outer layer is. It is posed by the same animations, hides the same severed limbs, reddens when hurt, and does not glow.
 */
public class OuterLayer extends RenderLayer<Infected, InfectedModel> {
    private final InfectedModel model;
    private final Function<Infected, ResourceLocation> texture;

    /** {@code texture} gives each entity its outer texture. */
    public OuterLayer(RenderLayerParent<Infected, InfectedModel> parent, EntityModelSet models, Function<Infected, ResourceLocation> texture) {
        super(parent);
        this.model = new InfectedModel(models.bakeLayer(InfectedModel.OUTER));
        this.texture = texture;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, Infected entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        // Skips the invisible; poses the outer model as the body (setupAnim reads the entity, so both come out alike).
        coloredCutoutModelCopyLayerRender(getParentModel(), model, texture.apply(entity), pose, buffers, light, entity,
                limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, partialTick, -1);
    }
}
