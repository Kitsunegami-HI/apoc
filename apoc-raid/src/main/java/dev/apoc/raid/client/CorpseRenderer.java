package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.raid.corpse.CorpseEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/**
 * A corpse: vanilla's player model in the dead player's skin, as big as the player was, in one of the
 * {@link dev.apoc.raid.corpse.CorpsePose}s. The skin is looked up by the owner's UUID; the default skin stands in until
 * it arrives.
 */
public class CorpseRenderer extends EntityRenderer<CorpseEntity> {
    /** The size vanilla draws players at. */
    static final float SCALE = 0.9375f;

    private final PlayerModel<LivingEntity> wide;
    private final PlayerModel<LivingEntity> slim;
    private final Map<UUID, CompletableFuture<PlayerSkin>> skins = new HashMap<>();

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        // Models are made as a baby's is drawn, and these are never told otherwise as a living player's is.
        wide.young = false;
        slim.young = false;
        shadowRadius = 0.5f;
    }

    private PlayerSkin skin(UUID owner) {
        CompletableFuture<PlayerSkin> skin = skins.computeIfAbsent(owner, id -> SkullBlockEntity.fetchGameProfile(id)
                .thenCompose(profile -> profile.map(p -> Minecraft.getInstance().getSkinManager().getOrLoad(p))
                        .orElseGet(() -> CompletableFuture.completedFuture(DefaultPlayerSkin.get(id)))));
        return skin.getNow(DefaultPlayerSkin.get(owner));
    }

    @Override
    public void render(CorpseEntity corpse, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        PlayerSkin skin = corpse.owner().map(this::skin).orElse(DefaultPlayerSkin.get(net.minecraft.Util.NIL_UUID));
        PlayerModel<LivingEntity> model = skin.model() == PlayerSkin.Model.SLIM ? slim : wide;
        pose.pushPose();
        // As a living player is drawn: facing -z, the feet on the ground, at their size.
        pose.mulPose(Axis.YP.rotationDegrees(180 - corpse.getYRot()));
        CorpseBody.pose(corpse.pose(), model, pose);
        pose.scale(-SCALE, -SCALE, SCALE);
        pose.translate(0, -1.501f, 0);
        model.renderToBuffer(pose, buffers.getBuffer(model.renderType(skin.texture())), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(corpse, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity corpse) {
        return corpse.owner().map(this::skin).orElse(DefaultPlayerSkin.get(net.minecraft.Util.NIL_UUID)).texture();
    }
}
