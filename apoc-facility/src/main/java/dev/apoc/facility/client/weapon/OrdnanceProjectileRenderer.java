package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.weapon.OrdnanceProjectile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Renders in-flight 40mm grenades, 82mm mortar shells, and recoilless HEAT rounds along their velocity vector. */
public class OrdnanceProjectileRenderer extends EntityRenderer<OrdnanceProjectile> {
    public static final ModelResourceLocation GRENADE = ModelResourceLocation.standalone(ApocFacility.id("block/ordnance_grenade"));
    public static final ModelResourceLocation MORTAR_SHELL = ModelResourceLocation.standalone(ApocFacility.id("block/ordnance_mortar_shell"));
    public static final ModelResourceLocation RECOILLESS_ROUND = ModelResourceLocation.standalone(ApocFacility.id("block/ordnance_recoilless_round"));

    public OrdnanceProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(OrdnanceProjectile entity, float entityYaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - entity.getViewYRot(partialTick)));
        pose.mulPose(Axis.XP.rotationDegrees(-entity.getViewXRot(partialTick)));
        pose.translate(-0.5, -0.5, -0.5);

        ModelResourceLocation id = switch (entity.kind()) {
            case GRENADE_LAUNCHER -> GRENADE;
            case MORTAR -> MORTAR_SHELL;
            case RECOILLESS_RIFLE -> RECOILLESS_ROUND;
        };
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(id);
        mc.getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), Blocks.AIR.defaultBlockState(),
                model, 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
        super.render(entity, entityYaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(OrdnanceProjectile entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
