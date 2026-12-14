package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The chest rig worn, drawn over whatever is on the chest: of {@link GearModels}' two fits, the one over body armour when
 * something is worn there. A rig of another mod's, which has no model here, is not drawn.
 */
public final class RigLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private final EntityModelSet models;
    private final Map<String, RigModel> baked = new HashMap<>();

    public RigLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
        super(parent);
        this.models = models;
    }

    public static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ApocGear.id("rig_" + name), "main");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (entity.isInvisible()) return;
        ItemStack rig = Gear.of(entity).get(GearSlot.RIG);
        if (rig.isEmpty()) return;
        ResourceLocation item = BuiltInRegistries.ITEM.getKey(rig.getItem());
        String name = item.getPath() + (entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? "" : "_over");
        if (!item.getNamespace().equals(ApocGear.MODID) || !GearModels.LAYERS.contains(name)) return;
        RigModel model = baked.computeIfAbsent(name, key -> new RigModel(models.bakeLayer(layer(key))));
        copy(getParentModel(), model);
        VertexConsumer buffer = buffers.getBuffer(RenderType.armorCutoutNoCull(ApocGear.id("textures/models/gear/" + name + ".png")));
        model.renderToBuffer(pose, buffer, light, OverlayTexture.NO_OVERLAY, -1);
    }

    @SuppressWarnings("unchecked")
    private static <E extends LivingEntity> void copy(HumanoidModel<E> from, HumanoidModel<?> to) {
        from.copyPropertiesTo((HumanoidModel<E>) to);
        to.setAllVisible(false);
        to.body.visible = true;
    }

    /** A rig: its cubes on the body's {@code shell}, at half scale (they are drawn 2x fine). */
    static final class RigModel extends HumanoidModel<LivingEntity> {
        private final ModelPart shell;

        RigModel(ModelPart root) {
            super(root);
            shell = body.getChild("shell");
        }

        @Override
        public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
            shell.xScale = shell.yScale = shell.zScale = 0.5F;
            super.renderToBuffer(pose, buffer, light, overlay, colour);
        }
    }
}
