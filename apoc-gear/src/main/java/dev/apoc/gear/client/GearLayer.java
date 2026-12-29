package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.MountQuery;
import dev.apoc.lib.tag.ApocTags;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What is worn in apoc-gear's slots, drawn on the wearer ({@link GearModels}): eye and face pieces on the head; the rig
 * and the backpack on the body, in one of four snug fits selected via {@link ApocGear#rigFit}. A piece's pattern is
 * another sheet on the same model, and emissive masks ({@link GearModels#GLOWS}) render full-bright. Other mods'
 * pieces, which have no model here, are not drawn.
 */
public final class GearLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final TagKey<Item> BACK_FRAME = TagKey.create(Registries.ITEM, ApocGear.id("back_frame"));
    private final EntityModelSet models;
    private final Map<String, PieceModel> baked = new HashMap<>();

    public GearLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
        super(parent);
        this.models = models;
    }

    public static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ApocGear.id("gear_" + name), "main");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        // Not one that has never worn anything: asking would give every zombie a gear of its own.
        if (entity.isInvisible() || !entity.hasData(Gear.TYPE)) return;
        Gear gear = Gear.of(entity);
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        String bodyFit = ApocGear.rigFit(chest);
        HeadFit fit = null;
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.get(slot);
            if (stack.isEmpty()) continue;
            ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
            boolean onBody = slot == GearSlot.RIG || slot == GearSlot.BACKPACK;
            String name = item.getPath() + (onBody ? bodyFit : "");
            if (!item.getNamespace().equals(ApocGear.MODID) || !GearModels.LAYERS.contains(name)) continue;
            PieceModel model = baked.computeIfAbsent(name, key -> new PieceModel(models.bakeLayer(layer(key))));
            copy(getParentModel(), model, onBody);
            if (onBody) {
                fitCarrier(model.body.getChild("shell"), !gear.get(GearSlot.BACKPACK).isEmpty(), framed(chest));
            } else {
                ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
                if (fit == null) fit = HeadFit.of(head, entity);
                boolean underVisor = slot == GearSlot.EYES && (head.is(ApocTags.Items.COVERS_EYES)
                        || gear.get(GearSlot.FACE).is(ApocTags.Items.COVERS_EYES));
                fit.apply(model.head.getChild("shell"), underVisor);
            }
            String pattern = Patterns.listed(stack);
            String sheet = pattern == null ? name : name + "__" + pattern;
            ResourceLocation texture = ApocGear.id("textures/models/gear/" + sheet + ".png");
            model.renderToBuffer(pose, buffers.getBuffer(type(sheet, texture)), light, OverlayTexture.NO_OVERLAY, -1);
            if (GearModels.GLOWS.contains(sheet)) {
                VertexConsumer glow = buffers.getBuffer(RenderType.eyes(ApocGear.id("textures/models/gear/" + sheet + "_glow.png")));
                model.renderToBuffer(pose, glow, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            }
        }
    }

    /** The armour pass offsets depth towards the viewer, hiding the coincident reflective strips: a vest
     * with those is kept on the same depth plane as its eyes pass, as for the item in hand. */
    public static RenderType type(String sheet, ResourceLocation texture) {
        return GearModels.GLOWS.contains(sheet) ? RenderType.entityCutoutNoCull(texture) : RenderType.armorCutoutNoCull(texture);
    }

    /** Whether a raised frame stands out of the back of {@code chest}. */
    public static boolean framed(ItemStack chest) {
        return chest.is(BACK_FRAME);
    }

    /** The rear utility pouch clips onto the same loops as a backpack. The pack replaces it.
     * A raised exoskeleton frame is 13.3 half pixels deep. Extend only the rear of the
     * harness, leaving the front buckles against the armour. Reset on every draw. */
    public static void fitCarrier(ModelPart shell, boolean hasPack, boolean frame) {
        if (shell.hasChild("lumbar")) shell.getChild("lumbar").visible = !hasPack;
        if (!shell.hasChild("cargo")) return;
        ModelPart cargo = shell.getChild("cargo");
        ModelPart straps = shell.getChild("suspension");
        float rest = cargo.getInitialPose().z;
        cargo.z = frame ? Math.max(13.52F, rest) : rest;
        float front = 9.88F; // front of the heavy fit
        straps.zScale = (cargo.z + front) / (rest + front);
        straps.z = front * (straps.zScale - 1);
    }

    /** Read the model predicate used by optics itself, for a device worn directly or on a helmet.
     * No dependency on the device component or on the presence of the optics mod. */
    enum HeadFit {
        BARE, HELMET, MOUNT, LAMP, DOWN;

        private static final ResourceLocation ON = ResourceLocation.fromNamespaceAndPath("apoc_optics", "on");

        static HeadFit of(ItemStack head, LivingEntity wearer) {
            if (head.isEmpty()) return BARE;
            ItemStack device = MountQuery.get().mounted(head);
            if (device.isEmpty()) device = head;
            var property = ItemProperties.getProperty(device, ON);
            if (property == null) return HELMET;
            if (BuiltInRegistries.ITEM.getKey(device.getItem()).getPath().equals("headlamp")) return LAMP;
            return property.call(device, wearer.level() instanceof ClientLevel level ? level : null, wearer, 0) > 0 ? DOWN : MOUNT;
        }

        /** The shell is shared by wearers. Always assign the bare pose as well as the alternative fits.
         * In the shell's units hair ends at 9, a visor at 10.3 and the near face of an eyecup at 9.3. */
        void apply(ModelPart shell, boolean underVisor) {
            if (shell.hasChild("ocular")) {
                ModelPart lens = shell.getChild("ocular");
                // With a device lowered only the thin seal and the two lateral edges are exposed.
                if (this == DOWN) {
                    lens.zScale = underVisor ? .032F : .037F;
                    lens.z = underVisor ? -8.69F : -8.78F;
                } else {
                    lens.zScale = underVisor ? .18F : 1;
                    lens.z = underVisor ? -7.67F : 0;
                }
                lens.yScale = switch (this) {
                    case LAMP -> .61F;
                    case MOUNT, DOWN -> .72F;
                    case HELMET -> .85F;
                    default -> 1;
                };
                lens.y = -5.5F * (1 - lens.yScale);
            }
            if (shell.hasChild("chin")) {
                // The deepest thermal housing comes down to 3.6. Keep the front intakes below it.
                ModelPart jaw = shell.getChild("chin");
                jaw.yScale = this == DOWN ? .93F : 1;
                jaw.y = this == DOWN ? 2.85F : 0;
            }
            boolean lowerBand = shell.hasChild("jaw_band");
            if (lowerBand || shell.hasChild("harness")) {
                ModelPart band = shell.getChild(lowerBand ? "jaw_band" : "harness");
                band.y = this == DOWN && lowerBand ? 2.85F : 0;
                band.xScale = this == BARE ? 1 : .966F;
                band.zScale = this == DOWN ? .87F : this == BARE ? 1 : .975F;
            }
            if (shell.hasChild("folds")) {
                // Raised stitching lies under the mount. Do not shrink the fabric into the skin.
                shell.getChild("folds").visible = this == BARE || this == HELMET;
            }
            if (shell.hasChild("temples")) {
                ModelPart arms = shell.getChild("temples");
                arms.xScale = this == BARE && !underVisor ? 1 : .965F;
                arms.zScale = this == DOWN ? .84F : underVisor ? .89F : 1;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends LivingEntity> void copy(HumanoidModel<E> from, HumanoidModel<?> to, boolean onBody) {
        from.copyPropertiesTo((HumanoidModel<E>) to);
        to.setAllVisible(false);
        if (onBody) to.body.visible = true;
        else to.head.visible = true;
    }

    /** A piece: its cubes on the head's or the body's {@code shell}, at half scale (they are drawn 2x fine). */
    static final class PieceModel extends HumanoidModel<LivingEntity> {
        private final ModelPart[] shells;

        PieceModel(ModelPart root) {
            super(root);
            shells = new ModelPart[] {head.hasChild("shell") ? head.getChild("shell") : null, body.hasChild("shell") ? body.getChild("shell") : null};
        }

        @Override
        public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
            for (ModelPart shell : shells) {
                if (shell != null) shell.xScale = shell.yScale = shell.zScale = 0.5F;
            }
            super.renderToBuffer(pose, buffer, light, overlay, colour);
        }
    }
}
