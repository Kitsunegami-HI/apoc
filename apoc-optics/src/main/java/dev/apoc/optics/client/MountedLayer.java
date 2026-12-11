package dev.apoc.optics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.optics.ApocOptics;
import dev.apoc.optics.device.Mounted;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;

/** The device mounted on one's helmet, drawn over it as vanilla's {@link CustomHeadLayer} draws one worn without a helmet. */
final class MountedLayer<T extends LivingEntity, M extends EntityModel<T> & HeadedModel> extends RenderLayer<T, M> {
    private final ItemInHandRenderer items;

    MountedLayer(RenderLayerParent<T, M> parent, ItemInHandRenderer items) {
        super(parent);
        this.items = items;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T wearer, float limbSwing, float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
        Mounted mounted = wearer.getItemBySlot(EquipmentSlot.HEAD).get(ApocOptics.MOUNTED);
        if (mounted == null) return;
        pose.pushPose();
        if (wearer.isBaby()) { // a small armour stand
            pose.translate(0, 0.03125F, 0);
            pose.scale(0.7F, 0.7F, 0.7F);
            pose.translate(0, 1, 0);
        }
        getParentModel().getHead().translateAndRotate(pose);
        CustomHeadLayer.translateToHead(pose, false);
        items.renderItem(wearer, mounted.device(), ItemDisplayContext.HEAD, false, pose, buffers, light);
        pose.popPose();
    }
}
