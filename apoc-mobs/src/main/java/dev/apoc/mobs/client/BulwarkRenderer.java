package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.BulwarkBlow;
import dev.apoc.mobs.entity.Bulwark;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** The plates move with the forearms. Only the unbroken knees get the second, luminous pass. */
public final class BulwarkRenderer extends EntityRenderer<Bulwark> {
    private static final ResourceLocation SKIN = ApocMobs.id("textures/entity/infected/bulwark.png");
    private static final ResourceLocation GLOW = ApocMobs.id("textures/entity/infected/bulwark_glow.png");
    private final Model model = new Model();

    public BulwarkRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 1;
    }

    @Override
    public void render(Bulwark mob, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        // A corpse is drawn by raid with a standing, unspawned copy facing 180 degrees.
        pose.mulPose(Axis.YP.rotationDegrees(180 - (mob.isAddedToLevel() ? yaw : mob.yBodyRot)));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.5, 0);
        model.animate(mob, partial);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(mob.hurtTime > 0));
        model.root.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN)), light, overlay);
        if (mob.isAddedToLevel() && mob.deathTime < Bulwark.FALL) {
            model.shin[0].visible = !mob.broken(true);
            model.shin[1].visible = !mob.broken(false);
            model.root.render(pose, buffers.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            model.shin[0].visible = model.shin[1].visible = true;
        }
        pose.popPose();
        super.render(mob, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(Bulwark mob) {
        return SKIN;
    }

    static final class Model {
        final ModelPart root = GreatModels.bulwark().bakeRoot();
        private final ModelPart hips = root.getChild("hips"), body = hips.getChild("body"), head = body.getChild("head");
        private final ModelPart[] arm = {body.getChild("arm_left"), body.getChild("arm_right")};
        private final ModelPart[] forearm = {arm[0].getChild("forearm_left"), arm[1].getChild("forearm_right")};
        private final ModelPart[] leg = {root.getChild("leg_left"), root.getChild("leg_right")};
        private final ModelPart[] shin = {leg[0].getChild("shin_left"), leg[1].getChild("shin_right")};

        private void animate(Bulwark mob, float partial) {
            if (!mob.isAddedToLevel()) {
                root.getAllParts().forEach(ModelPart::resetPose);
                head.z += 3;
                head.xRot = -32 * Mth.DEG_TO_RAD;
                return;
            }
            float death = mob.deathTime == 0 ? 0 : mob.deathTime + partial;
            float step = mob.walkAnimation.position(partial) * 0.48F;
            float stride = Mth.sin(step) * Math.min(1, mob.walkAnimation.speed(partial) * 2);
            pose(mob.blowAge(partial), mob.downAge(partial), death, stride, mob.isAggressive(), mob.broken(true), mob.broken(false));
        }

        void pose(float age, float since, float death, float stride, boolean aggressive, boolean left, boolean right) {
            root.getAllParts().forEach(ModelPart::resetPose);
            boolean crawlOnArms = left && right;
            float knees = ease(death / 12), fall = ease((death - 11) / (Bulwark.FALL - 11));
            float crawl = crawlOnArms ? ease(since / 10) : 0;
            float down = crawlOnArms ? 1 : ease(since / 8) * (1 - ease((since - Bulwark.DOWN + 8) / 8));
            float drop = Math.max(down, knees) * (1 - crawl);
            float open = (1 - knees) * ease(age / 16) * (1 - ease((age - BulwarkBlow.WIND_UP - 6) / (BulwarkBlow.RECOVER - 6)));
            float sweep = ease((age - BulwarkBlow.WIND_UP + 4) / 8);
            float guard = aggressive ? (1 - open) * (1 - drop) * (1 - crawl) : 0;
            stride *= (1 - drop) * (1 - knees) * (1 - open);
            float sink = 15 * drop + 22 * crawl + (1 - crawl) * 7 * fall + Math.abs(stride) * 1.4F;
            hips.y += sink;
            hips.zRot = (stride * 3 + down * (left ? 6 : -6)) * Mth.DEG_TO_RAD;
            body.xRot = Mth.lerp(fall, 16 * guard + 10 * open + 41 * drop + 72 * crawl, 90) * Mth.DEG_TO_RAD;
            body.yRot = (open * (28 - 56 * sweep) + stride * (5 + 7 * crawl)) * Mth.DEG_TO_RAD;
            head.xRot = (24 * guard - 15 * drop - 52 * crawl + 10 * fall) * Mth.DEG_TO_RAD;
            for (int i = 0; i < 2; i++) {
                int side = i == 0 ? 1 : -1;
                float swing = stride * side;
                float planted = (i == 0 ? left : right) ? 0 : down * (1 - knees);
                leg[i].y += sink;
                leg[i].xRot = (swing * 19 * (1 - crawl) - 96 * planted + 68 * crawl + 65 * fall * (1 - crawl)) * Mth.DEG_TO_RAD;
                shin[i].xRot = (Math.max(0, -swing) * 15 + 90 * drop + 6 * planted + 22 * crawl - 65 * fall * (1 - crawl)) * Mth.DEG_TO_RAD;

                // Keep both plates down over the knees even at the top of a stride.
                arm[i].y += 5 * guard;
                float reach = i == 1 ? sweep : 0;
                float x = -37 * guard - 66 * drop - (142 + 12 * swing) * crawl - 15 * swing * (1 - crawl) * (1 - guard);
                float y = 19 * guard, z = 33 * guard - 24 * drop - 18 * crawl;
                arm[i].xRot = Mth.lerp(fall, Mth.lerp(open, x, -77 - 20 * reach - 65 * crawl), -156) * Mth.DEG_TO_RAD;
                arm[i].yRot = side * Mth.lerp(open, y, -42 + 92 * reach) * Mth.DEG_TO_RAD;
                arm[i].zRot = side * Mth.lerp(open, z, -34 + 48 * reach) * Mth.DEG_TO_RAD;
                forearm[i].xRot = Mth.lerp(fall, 17 * guard - 18 * open - 32 * drop + 10 * crawl, -12) * Mth.DEG_TO_RAD;
                forearm[i].yRot = side * (10 * guard + 20 * open) * Mth.DEG_TO_RAD;
                forearm[i].zRot = side * (-35 * guard + 14 * open) * Mth.DEG_TO_RAD;
            }
        }

        private static float ease(float t) {
            t = Mth.clamp(t, 0, 1);
            return t * t * (3 - 2 * t);
        }
    }
}
