package dev.apoc.guns.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Armours;
import dev.apoc.guns.armour.Pattern;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Detached pieces keep their neutral limb pivots. Never retain a wearer's animation or mounted-device pose. */
final class ArmourItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final Map<String, ArmourModels.WornModel> models = new HashMap<>();

    ArmourItemRenderer(Minecraft client) {
        super(client.getBlockEntityRenderDispatcher(), client.getEntityModels());
    }

    static ArmourModels.WornModel bake(String name) {
        var model = new ArmourModels.WornModel(ArmourModels.createLayer(name).bakeRoot());
        model.young = false;
        if (model.head.hasChild("shell")) {
            var head = model.head.getChild("shell");
            if (head.hasChild("liner")) head.getChild("liner").visible = true;
        }
        return model;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        var model = models.computeIfAbsent(name, ArmourItemRenderer::bake);
        String pattern = Pattern.listed(stack);
        String sheet = pattern == null ? name : name + "__" + pattern;
        var texture = ApocGuns.id("textures/models/armor/" + sheet + ".png");
        float center = switch (Armours.slotOf(stack)) {
            case HEAD -> -5;
            case CHEST -> switch (name) {
                case "jpc_carrier", "module_3m", "slick_carrier" -> 4;
                case "iotv_armor", "heavy_armor" -> 7;
                default -> 5.5F;
            };
            case LEGS -> 17;
            case FEET -> 21.5F;
            default -> 0;
        };
        pose.pushPose();
        pose.translate(.5, .5, .5);
        pose.scale(1, -1, -1);
        pose.translate(0, -center / 16, 0);
        model.renderToBuffer(pose, ItemRenderer.getFoilBufferDirect(buffers, RenderType.entityCutoutNoCull(texture), true, stack.hasFoil()), light, overlay, -1);
        pose.popPose();
    }
}
