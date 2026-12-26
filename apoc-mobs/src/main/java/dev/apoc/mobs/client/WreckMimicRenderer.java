package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.TendrilPose;
import dev.apoc.mobs.entity.WreckMimic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The wheels never turn. Eight arms lift the wreck and walk it, with six feelers whipping about above them. */
public final class WreckMimicRenderer extends EntityRenderer<WreckMimic> {
    static final ModelResourceLocation SHELL = ModelResourceLocation.standalone(ApocMobs.id("block/wreck_mimic"));
    static final ResourceLocation SKIN = ApocMobs.id("textures/entity/wreck_tendril.png");
    private final TendrilMesh mesh = new TendrilMesh();

    public WreckMimicRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 1;
    }

    @Override
    public void render(WreckMimic car, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        TendrilPose body = TendrilPose.of(car, partial);
        float phase = body.phase(), open = body.open(), lash = body.lash();
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(car.hurtTime > 0));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.pushPose();
        pose.translate(0, body.lift(), 0);
        pose.mulPose(Axis.ZP.rotationDegrees(open * (4 * Mth.sin(phase) + 8 * Mth.sin(body.progress() * Mth.TWO_PI))));
        pose.mulPose(Axis.XP.rotationDegrees(open * (2 * Mth.cos(phase * 2) - 7 * lash)));
        pose.translate(-1, 0, -2);
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                Blocks.AIR.defaultBlockState(), mc.getModelManager().getModel(SHELL), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();

        if (open > 0.01F) {
            VertexConsumer skin = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
            for (int i = 0; i < TendrilPose.COUNT; i++) {
                if (!car.gone(i)) mesh.draw(pose.last(), skin, light, overlay, body.curve(i));
            }
        }
        pose.popPose();
        super.render(car, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(WreckMimic entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
