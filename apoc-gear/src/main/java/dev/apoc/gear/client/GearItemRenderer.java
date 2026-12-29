package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.CarrierItem;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** Use the wearable itself outside inventory slots. These shells never inherit a wearer's pose or fit. */
final class GearItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final Map<String, CarrierModel> carriers = new HashMap<>();
    private final Map<String, ModelPart> shells = new HashMap<>();

    private GearItemRenderer(Minecraft mc) {
        super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
    }

    static void register(RegisterClientExtensionsEvent event) {
        GearItemRenderer renderer = new GearItemRenderer(Minecraft.getInstance());
        IClientItemExtensions extension = new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return renderer;
            }
        };
        ApocGear.CARRIERS.forEach(item -> event.registerItem(extension, item.get()));
        ApocGear.WEARABLES.forEach(item -> event.registerItem(extension, item.get()));
    }

    static ResourceLocation texture(String name, ItemStack stack) {
        String pattern = Patterns.listed(stack);
        return ApocGear.id("textures/models/gear/" + name + (pattern == null ? "" : "__" + pattern) + ".png");
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (stack.getItem() instanceof CarrierItem) {
            CarrierModel model = carriers.computeIfAbsent(name, CarrierModel::bake);
            pose.pushPose();
            pose.translate(.5, .5, .5);
            model.position(pose, false);
            model.mesh().render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture(name, stack))), light, overlay);
            if (GearModels.GLOWS.contains(name)) {
                var stripes = ApocGear.id("textures/models/gear/" + name + "_glow.png");
                model.mesh().render(pose, buffers.getBuffer(RenderType.eyes(stripes)), LightTexture.FULL_BRIGHT, overlay);
            }
            pose.popPose();
            return;
        }
        ModelPart shell = shells.computeIfAbsent(name, key -> GearModels.createLayer(key).bakeRoot()
                .getChild("head").getChild("shell"));
        pose.pushPose();
        pose.translate(.5, .5, .5);
        // Layers are built at two texels per skin pixel, looking north with Y down.
        pose.scale(.5F, -.5F, -.5F);
        float y = switch (name) {
            case "gp5_gas_mask", "gas_mask", "m50_gas_mask", "hockey_mask" -> 5;
            case "face_cloth", "shemagh", "neoprene_mask", "half_respirator", "tactical_respirator" -> 3;
            default -> 8;
        };
        pose.translate(0, y / 16, 0);
        shell.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture(name, stack))), light, overlay);
        pose.popPose();
    }
}
