package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.entity.Floater;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws the infected: one model for every kind, and each entity type's own textures, named after its id in
 * {@code textures/entity/infected/} (#88): {@code <id>.png} the body; {@code <id>_outer.png} the outer layer, hair, hoods
 * and hems ({@link OuterLayer}); {@code <id>_glow.png} the core and its cracks drawn full-bright on top, over what that
 * outfit leaves bare ({@link CoreGlowLayer}); and {@code <id>_glow_flash.png} its white flash as the core shatters. Any
 * other entity type of this class (an elite variant, say) gets textures of its own by the same rule.
 */
public class InfectedRenderer extends MobRenderer<Infected, InfectedModel> {
    private final ResourceLocation type;
    private final Map<ResourceLocation, Textures> strains = new HashMap<>();
    private final Textures textures;

    /** An entity type's textures, or those of a strain of it. */
    public record Textures(ResourceLocation skin, ResourceLocation outer, ResourceLocation glow, ResourceLocation flash) {
        /** The textures of the entity type with this id. */
        public static Textures of(ResourceLocation type) {
            String ns = type.getNamespace(), id = type.getPath();
            return new Textures(texture(ns, id), texture(ns, id + "_outer"), texture(ns, id + "_glow"), texture(ns, id + "_glow_flash"));
        }

        /** The textures of the entity type {@code type} as {@code strain} has it ({@code <type>_<strain>.png}); its outer layer is the type's. */
        public static Textures of(ResourceLocation type, ResourceLocation strain) {
            String ns = strain.getNamespace(), id = type.getPath() + "_" + strain.getPath();
            return new Textures(texture(ns, id), of(type).outer(), texture(ns, id + "_glow"), texture(ns, id + "_glow_flash"));
        }
    }

    /** A renderer for the entity type with this id, one per type. */
    public InfectedRenderer(EntityRendererProvider.Context context, ResourceLocation type) {
        super(context, new InfectedModel(context.bakeLayer(InfectedModel.LAYER)), 0.5F);
        this.type = type;
        this.textures = Textures.of(type);
        addLayer(new OuterLayer(this, context.getModelSet(), textures.outer()));
        addLayer(new CoreGlowLayer(this, this::textures));
        addLayer(new Cuts.Layer<>(this, context.bakeLayer(Cuts.LAYER)));
        addLayer(new GrowthLayer(this, new Growth.All(context::bakeLayer), type));
        if (type.equals(InfectedTypes.GUNNER.getId())) addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    private Textures textures(Infected entity) {
        ResourceLocation strain = entity.strainId();
        return strain == null ? textures : strains.computeIfAbsent(strain, id -> Textures.of(type, id));
    }

    /** What grows on one about to go off flashes, as a creeper does, and does not redden with a body that is dead already. */
    static int overlay(Infected entity, float partialTick) {
        float flash = flash(entity, partialTick);
        return flash > 0 ? OverlayTexture.pack(OverlayTexture.u(flash), OverlayTexture.v(false)) : getOverlayCoords(entity, 0);
    }

    private static float flash(Infected entity, float partialTick) {
        return entity.act() > 0 && entity.archetype().goesOff() ? 0.5F * GrowthLayer.throb(entity.actProgress(partialTick)) : 0;
    }

    @Override
    protected float getWhiteOverlayProgress(Infected entity, float partialTick) {
        return flash(entity, partialTick);
    }

    /** One that has burst is ash and splinters already. */
    @Override
    public boolean shouldRender(Infected entity, Frustum frustum, double x, double y, double z) {
        return !entity.isBurst() && super.shouldRender(entity, frustum, x, y, z);
    }

    /**
     * Lying (crawling on a stump): flat on its belly with the neck over the middle of its short box, the body trailing
     * behind, the way the server places the core ({@code HitLocator.LYING_NECK}).
     */
    @Override
    protected void setupRotations(Infected entity, PoseStack poseStack, float bob, float yBodyRot, float partialTick, float scale) {
        super.setupRotations(entity, poseStack, bob, yBodyRot, partialTick, scale);
        if (entity.isLying()) {
            float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot()) * (entity.bodyPitch() == 0 ? 0 : 1);
            // One that swims up or down leans about its neck, as the server has it (HitLocator.askew).
            if (pitch != 0) poseStack.rotateAround(Axis.XP.rotationDegrees(-pitch), 0, (float) HitLocator.LYING_NECK.y, 0);
            // Model space after the yaw: forward is -z. Lay the trunk along it, then slide the neck back to the middle.
            // The pose is already scaled, so these are model sizes (scale 1), as the server reckons them before scaling.
            poseStack.translate(0, (float) entity.lies(), 1.5F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        }
    }

    /** A shattered core dies on its feet: no keeling over, it crumbles where it stands. A floater goes down as it hung. */
    @Override
    protected float getFlipDegrees(Infected entity) {
        return entity.isShattered() || entity instanceof Floater ? 0 : super.getFlipDegrees(entity);
    }

    @Override
    public ResourceLocation getTextureLocation(Infected entity) {
        return textures(entity).skin();
    }

    private static ResourceLocation texture(String namespace, String name) {
        return ResourceLocation.fromNamespaceAndPath(namespace, "textures/entity/infected/" + name + ".png");
    }
}
