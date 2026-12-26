package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.anatomy.FallenPart;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Draws what came off an infected ({@link FallenPart}) with the body's own models and textures: the part alone, about
 * its middle, with the crystal of the cut on it ({@link Cuts}).
 */
public class FallenPartRenderer extends EntityRenderer<FallenPart> {
    private final InfectedModel body, outer;
    private final PlayerModel<?> wide, slim;
    private final ModelPart cut, risenCore;
    private final Map<EntityType<?>, InfectedRenderer.Textures> textures = new HashMap<>();
    private final Map<EntityType<?>, Growth> growths = new HashMap<>();

    public FallenPartRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.15F;
        body = new InfectedModel(context.bakeLayer(InfectedModel.LAYER));
        outer = new InfectedModel(context.bakeLayer(InfectedModel.OUTER));
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        cut = context.bakeLayer(Cuts.LAYER);
        risenCore = context.bakeLayer(RisenRenderer.CORE);
        // Each part about its own pivot: none of these models is ever drawn whole or posed.
        for (Limb limb : Limb.ALL) {
            body.part(limb).loadPose(PartPose.ZERO);
            outer.part(limb).loadPose(PartPose.ZERO);
            for (PlayerModel<?> player : List.of(wide, slim)) parts(player, limb).forEach(p -> p.loadPose(PartPose.ZERO));
        }
        for (DeferredHolder<EntityType<?>, EntityType<Infected>> type : InfectedTypes.all()) {
            Growth growth = Growth.of(type.getId(), context::bakeLayer);
            if (growth == null) continue;
            for (Limb limb : Limb.ALL) growth.part(limb).loadPose(PartPose.ZERO);
            growths.put(type.get(), growth);
        }
    }

    @Override
    public void render(FallenPart part, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Limb limb = part.limb();
        pose.pushPose();
        // Its middle over the ground by half its thickness; then as any body is drawn, y down.
        pose.translate(0, limb == Limb.HEAD ? 0.25F : 0.125F, 0);
        pose.mulPose(Axis.YP.rotationDegrees(180 - part.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(-part.tumble(partialTick)));
        pose.scale(-1, -1, 1);
        float x = limb == Limb.RIGHT_ARM ? -1 : limb == Limb.LEFT_ARM ? 1 : 0, y = limb == Limb.HEAD ? -4 : limb.isArm() ? 4 : 6;
        pose.translate(-x / 16, -y / 16, 0);
        if (part.of() == InfectedTypes.RISEN.get()) {
            PlayerSkin skin = RisenRenderer.skin(part.owner());
            RenderType type = RenderType.entityTranslucent(skin.texture());
            for (ModelPart p : parts(skin.model() == PlayerSkin.Model.SLIM ? slim : wide, limb)) {
                p.render(pose, buffers.getBuffer(type), light, OverlayTexture.NO_OVERLAY, RisenRenderer.GRAY);
            }
            if (limb == Limb.HEAD) RisenRenderer.core(risenCore, CoreGlowLayer.WHOLE, pose, buffers, light);
        } else {
            InfectedRenderer.Textures t = textures(part);
            InfectedTypes.Kind kind = InfectedTypes.kindOf(part.of());
            body.showCrystals(kind != null && kind.elite());
            body.part(limb).render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(t.skin())), light, OverlayTexture.NO_OVERLAY);
            outer.part(limb).render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(t.outer())), light, OverlayTexture.NO_OVERLAY);
            body.part(limb).render(pose, buffers.getBuffer(RenderType.eyes(t.glow())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    CoreGlowLayer.grey(CoreGlowLayer.WHOLE));
            Growth growth = growths.get(part.of());
            if (growth != null) growth.render(growth.part(limb), pose, buffers, light, OverlayTexture.NO_OVERLAY, GrowthLayer.REST);
        }
        Cuts.draw(cut, limb, true, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(part, yaw, partialTick, pose, buffers, light);
    }

    private static List<ModelPart> parts(PlayerModel<?> model, Limb limb) {
        return switch (limb) {
            case HEAD -> List.of(model.head, model.hat);
            case RIGHT_ARM -> List.of(model.rightArm, model.rightSleeve);
            case LEFT_ARM -> List.of(model.leftArm, model.leftSleeve);
            case RIGHT_LEG -> List.of(model.rightLeg, model.rightPants);
            case LEFT_LEG -> List.of(model.leftLeg, model.leftPants);
        };
    }

    private InfectedRenderer.Textures textures(FallenPart part) {
        return textures.computeIfAbsent(part.of(), type -> InfectedRenderer.Textures.of(BuiltInRegistries.ENTITY_TYPE.getKey(type)));
    }

    @Override
    public ResourceLocation getTextureLocation(FallenPart part) {
        return textures(part).skin();
    }
}
