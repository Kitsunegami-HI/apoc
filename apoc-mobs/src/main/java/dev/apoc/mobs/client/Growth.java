package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Limb;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * What grows on a special infected or a strain ({@link Growths}), with its textures, named after it like the body's
 * ({@code <id>_growth.png}, and {@code <id>_growth_glow.png} drawn full-bright over it).
 */
final class Growth {
    /** How bright pipes are that are not lit, of full: enough to tell a screamer by at night. */
    private static final float RANK_AT_REST = 0.4F;

    final ModelPart root, body, head, rightArm, leftArm, rightLeg, leftLeg;
    /** What swells before it goes off, or spits. */
    private final List<ModelPart> sacs = new ArrayList<>();
    /** A screamer's pipes in their ranks, from foot to tip: they light one after another. */
    private final List<ModelPart> ranks = new ArrayList<>();
    /** Of those of the water, what moves by itself or comes and goes; null where nothing of the kind grows. */
    final @Nullable WaterGrowth water;
    private final RenderType skin, glow;

    private Growth(ModelPart root, String id) {
        this.root = root;
        body = root.getChild("body");
        head = body.getChild("head");
        rightArm = body.getChild("right_arm");
        leftArm = body.getChild("left_arm");
        rightLeg = root.getChild("right_leg");
        leftLeg = root.getChild("left_leg");
        skin = RenderType.entityCutoutNoCull(texture(id));
        glow = RenderType.eyes(texture(id + "_glow"));
        for (ModelPart on : new ModelPart[] {body, head, rightArm, leftArm}) {
            Stream.concat(Stream.of("swell", "throat"), Stream.iterate(1, i -> i <= 12, i -> i + 1).map(i -> "sac_" + i))
                    .filter(on::hasChild).map(on::getChild).forEach(sacs::add);
        }
        for (int i = 1; body.hasChild("rank_" + i); i++) ranks.add(body.getChild("rank_" + i));
        water = WaterGrowth.of(this);
    }

    /** The part with this name, on whichever limb it is ({@code apoc_art/drowned_kinds.py} says which there are). */
    ModelPart named(String name) {
        for (ModelPart on : new ModelPart[] {body, head, rightArm, leftArm, rightLeg, leftLeg}) if (on.hasChild(name)) return on.getChild(name);
        throw new IllegalArgumentException("no part " + name);
    }

    static ResourceLocation texture(String id) {
        return ApocMobs.id("textures/entity/infected/" + id + ".png");
    }

    static ModelLayerLocation layer(String id) {
        return new ModelLayerLocation(ApocMobs.id("infected"), "growth_" + id);
    }

    /**
     * All the growths there are, each baked as it is first drawn: a special kind's by its id, a strain's by the strain's, and by
     * {@code <type>_<strain>} what a strain is on that kind alone.
     */
    static final class All {
        private final Function<ModelLayerLocation, ModelPart> bake;
        private final Map<String, Growth> growths = new HashMap<>();

        All(Function<ModelLayerLocation, ModelPart> bake) {
            this.bake = bake;
        }

        /** What grows on one of {@code type} and {@code strain}; null for nothing. */
        @Nullable Growth of(ResourceLocation type, @Nullable ResourceLocation strain) {
            if (strain == null) return of(type);
            Growth own = of(strain.withPrefix(type.getPath() + "_"));
            return own != null ? own : of(strain);
        }

        @Nullable private Growth of(ResourceLocation id) {
            if (!id.getNamespace().equals(ApocMobs.MODID) || !Growths.ALL.containsKey(id.getPath())) return null;
            return growths.computeIfAbsent(id.getPath(), path -> new Growth(bake.apply(layer(path)), path + "_growth"));
        }
    }

    ModelPart part(Limb limb) {
        return switch (limb) {
            case HEAD -> head;
            case RIGHT_ARM -> rightArm;
            case LEFT_ARM -> leftArm;
            case RIGHT_LEG -> rightLeg;
            case LEFT_LEG -> leftLeg;
        };
    }

    /** Swells the sacs to so many times their size. */
    void swell(float scale) {
        for (ModelPart sac : sacs) sac.xScale = sac.yScale = sac.zScale = scale;
    }

    /**
     * Draws all of it and its glow, {@code bright} of full. Ranks of pipes glow by {@code climb}, how far up them the light
     * has come, 0–1.
     */
    void render(PoseStack pose, MultiBufferSource buffers, int light, int overlay, float bright, float climb) {
        root.render(pose, buffers.getBuffer(skin), light, overlay);
        ranks.forEach(rank -> rank.visible = false);
        ModelPart dark = water == null ? null : water.dark();
        if (dark != null) dark.visible = false;
        glow(root, pose, buffers, bright);
        if (dark != null) dark.visible = true;
        pose.pushPose();
        root.translateAndRotate(pose);
        body.translateAndRotate(pose);
        for (int i = 0; i < ranks.size(); i++) {
            ranks.get(i).visible = true;
            glow(ranks.get(i), pose, buffers, RANK_AT_REST + (1 - RANK_AT_REST) * Mth.clamp(climb * ranks.size() - i, 0, 1));
        }
        pose.popPose();
    }

    /** Draws what is on one {@code limb}, from that limb's pivot. */
    void render(Limb limb, PoseStack pose, MultiBufferSource buffers, int light) {
        part(limb).loadPose(PartPose.ZERO);
        if (water != null) water.fallen();
        part(limb).render(pose, buffers.getBuffer(skin), light, OverlayTexture.NO_OVERLAY);
        glow(part(limb), pose, buffers, GrowthLayer.REST);
    }

    private void glow(ModelPart part, PoseStack pose, MultiBufferSource buffers, float bright) {
        part.render(pose, buffers.getBuffer(glow), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, CoreGlowLayer.grey(bright));
    }
}
