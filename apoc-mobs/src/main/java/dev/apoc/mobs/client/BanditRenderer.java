package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import java.util.stream.IntStream;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

/**
 * Draws bandits as players are drawn, with skins laid out as theirs: {@code textures/entity/bandit/<n>.png}, or a boss's own
 * ({@code textures/entity/boss/<name>.png}, as its tier says). How they hold
 * the guns of gun mods is those mods' to say.
 */
public class BanditRenderer extends HumanoidMobRenderer<Bandit, PlayerModel<Bandit>> {
    private static final ResourceLocation[] SKINS = IntStream.range(0, Bandit.SKINS)
            .mapToObj(n -> ApocMobs.id("textures/entity/bandit/" + n + ".png")).toArray(ResourceLocation[]::new);

    public BanditRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    public void render(Bandit bandit, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.rightArmPose = hold(bandit);
        super.render(bandit, yaw, partialTick, pose, buffers, light);
    }

    private static HumanoidModel.ArmPose hold(Bandit bandit) {
        ItemStack held = bandit.getMainHandItem();
        if (held.isEmpty()) return HumanoidModel.ArmPose.EMPTY;
        if (!(held.getItem() instanceof CrossbowItem)) return HumanoidModel.ArmPose.ITEM;
        if (bandit.isUsingItem()) return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
        return bandit.isAiming() ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.ITEM;
    }

    /** As players are. */
    @Override
    protected void scale(Bandit bandit, PoseStack pose, float partialTick) {
        pose.scale(0.9375F, 0.9375F, 0.9375F);
    }

    /** Its own skin if its tier gives it one (a boss's); else one of the bandits'. */
    @Override
    public ResourceLocation getTextureLocation(Bandit bandit) {
        ResourceLocation own = bandit.ownSkin();
        return own != null ? own : SKINS[bandit.skin()];
    }
}
