package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the infected: one model for every archetype, a texture each ({@code textures/entity/infected/<archetype>.png}),
 * and the core's glow on top ({@link CoreGlowLayer}).
 */
public class InfectedRenderer extends MobRenderer<Infected, InfectedModel> {
    static final ResourceLocation GLOW = texture("glow");
    static final ResourceLocation GLOW_FLASH = texture("glow_flash");
    private static final Map<Archetype, ResourceLocation> TEXTURES = new EnumMap<>(Archetype.class);

    static {
        for (Archetype a : Archetype.values()) TEXTURES.put(a, texture(a.id()));
    }

    public InfectedRenderer(EntityRendererProvider.Context context) {
        super(context, new InfectedModel(context.bakeLayer(InfectedModel.LAYER)), 0.5F);
        addLayer(new CoreGlowLayer(this, GLOW, GLOW_FLASH));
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
        return TEXTURES.get(entity.archetype());
    }

    private static ResourceLocation texture(String name) {
        return ApocMobs.id("textures/entity/infected/" + name + ".png");
    }
}
