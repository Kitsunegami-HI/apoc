package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ground.GroundBackpackEntity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The same pack, pattern and cargo pivot that the player sees in the hand, standing on its lowest point. */
public final class GroundBackpackRenderer extends EntityRenderer<GroundBackpackEntity> {
    private final Map<String, CarrierModel> baked = new HashMap<>();

    public GroundBackpackRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = .26F;
    }

    @Override
    public void render(GroundBackpackEntity entity, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        CarrierModel pack = baked.computeIfAbsent(name(entity.getBackpack()), CarrierModel::bake);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - entityYaw));
        pack.position(pose, true);
        pack.mesh().render(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(getTextureLocation(entity))),
                packedLight, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
    }

    private static String name(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals(ApocGear.MODID) && GearModels.PACKS.contains(id.getPath()) ? id.getPath() : "daypack";
    }

    @Override
    public ResourceLocation getTextureLocation(GroundBackpackEntity entity) {
        ItemStack stack = entity.getBackpack();
        return GearItemRenderer.texture(name(stack), stack);
    }
}
