package dev.apoc.trade.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.trade.merchant.Merchant;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** A merchant: vanilla's player model, at a player's size, in the merchant's skin. */
public class MerchantRenderer extends HumanoidMobRenderer<Merchant, PlayerModel<Merchant>> {
    private static final float SCALE = 0.9375F;

    public MerchantRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    protected void scale(Merchant merchant, PoseStack pose, float partialTick) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    @Override
    public ResourceLocation getTextureLocation(Merchant merchant) {
        return merchant.skin();
    }
}
