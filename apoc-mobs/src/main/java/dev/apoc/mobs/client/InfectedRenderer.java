package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.entity.Infected;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the infected: one model for every kind, and each entity type's own textures, named after its id in
 * {@code textures/entity/infected/} (#88): {@code <id>.png} the body; {@code <id>_outer.png} the outer layer, hair, hoods
 * and hems ({@link OuterLayer}); {@code <id>_glow.png} the core and its cracks drawn full-bright on top, over what that
 * outfit leaves bare ({@link CoreGlowLayer}); and {@code <id>_glow_flash.png} its white flash as the core shatters. Any
 * other entity type of this class (an elite variant, say) gets textures of its own by the same rule.
 */
public class InfectedRenderer extends MobRenderer<Infected, InfectedModel> {
    private final Textures textures;

    /** An entity type's textures. */
    public record Textures(ResourceLocation skin, ResourceLocation outer, ResourceLocation glow, ResourceLocation flash) {
        /** The textures of the entity type with this id. */
        public static Textures of(ResourceLocation type) {
            String ns = type.getNamespace(), id = type.getPath();
            return new Textures(texture(ns, id), texture(ns, id + "_outer"), texture(ns, id + "_glow"), texture(ns, id + "_glow_flash"));
        }
    }

    /** A renderer for the entity type with this id: one per type, so each knows its textures from the start. */
    public InfectedRenderer(EntityRendererProvider.Context context, ResourceLocation type) {
        super(context, new InfectedModel(context.bakeLayer(InfectedModel.LAYER)), 0.5F);
        this.textures = Textures.of(type);
        addLayer(new OuterLayer(this, context.getModelSet(), textures.outer()));
        addLayer(new CoreGlowLayer(this, textures.glow(), textures.flash()));
        addLayer(new Cuts.Layer<>(this, context.bakeLayer(Cuts.LAYER)));
        Growth growth = Growth.of(type, context::bakeLayer);
        if (growth != null) addLayer(new GrowthLayer(this, growth));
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
            // Model space after the yaw: forward is -z. Lay the trunk along it, then slide the neck back to the middle.
            // The pose is already scaled, so these are model sizes (scale 1), as the server reckons them before scaling.
            poseStack.translate(0, (float) HitLocator.LYING_NECK.y, 1.5F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        }
    }

    /** A shattered core dies on its feet: no keeling over, it crumbles where it stands. */
    @Override
    protected float getFlipDegrees(Infected entity) {
        return entity.isShattered() ? 0 : super.getFlipDegrees(entity);
    }

    @Override
    public ResourceLocation getTextureLocation(Infected entity) {
        return textures.skin();
    }

    private static ResourceLocation texture(String namespace, String name) {
        return ResourceLocation.fromNamespaceAndPath(namespace, "textures/entity/infected/" + name + ".png");
    }
}
