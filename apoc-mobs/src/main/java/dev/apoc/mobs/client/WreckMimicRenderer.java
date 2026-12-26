package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.WreckMimic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

/** The wheels never turn. Eight arms lift the wreck and walk it, with six feelers whipping about above them. */
public final class WreckMimicRenderer extends EntityRenderer<WreckMimic> {
    static final ModelResourceLocation SHELL = ModelResourceLocation.standalone(ApocMobs.id("block/wreck_mimic"));
    private static final ResourceLocation SKIN = ApocMobs.id("textures/entity/wreck_tendril.png");
    private static final int SIDES = 7, STEPS = 14;
    private final Vector3f[] rings = new Vector3f[2 * SIDES];
    private final Vector3f[] normals = new Vector3f[2 * SIDES];

    public WreckMimicRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 1;
        for (int i = 0; i < rings.length; i++) {
            rings[i] = new Vector3f();
            normals[i] = new Vector3f();
        }
    }

    @Override
    public void render(WreckMimic car, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = car.tickCount + partial;
        float progress = car.opening(partial);
        float open = progress * progress * (3 - 2 * progress);
        if (car.deathTime > 0) open *= Math.max(0, 1 - (car.deathTime + partial) / 14);
        float phase = age * 0.17F + car.getId();
        float lift = open * (0.76F + 0.06F * Mth.sin(phase * 2) + 0.32F * Mth.sin(progress * Mth.PI));
        float swing = car.lashAge(partial);
        float lash = Mth.clamp(1 - Math.abs(swing - WreckMimic.WIND_UP) / 5, 0, 1);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(car.hurtTime > 0));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.pushPose();
        pose.translate(0, lift, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(open * (4 * Mth.sin(phase) + 8 * Mth.sin(progress * Mth.TWO_PI))));
        pose.mulPose(Axis.XP.rotationDegrees(open * (2 * Mth.cos(phase * 2) - 7 * lash)));
        pose.translate(-1, 0, -2);
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                Blocks.AIR.defaultBlockState(), mc.getModelManager().getModel(SHELL), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();

        if (open > 0.01F) {
            VertexConsumer skin = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
            float stride = car.walkAnimation.position(partial) * 0.7F;
            float speed = car.walkAnimation.speed(partial);
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 4; i++) {
                    float z = (i - 1.5F) * 0.78F;
                    float step = stride + i * 2.6F + side * Mth.HALF_PI;
                    float wave = phase + i * 1.7F + side;
                    float out = side * (1.4F + 0.17F * Mth.sin(wave) + 0.18F * Math.abs(z));
                    float foot = 0.06F + Math.max(0, Mth.sin(step)) * 0.42F * speed;
                    float reach = z * 1.6F + 0.46F * Mth.cos(step) * speed + 0.14F * Mth.sin(wave);
                    arm(pose.last(), skin, light, overlay, open, 0.205F, wave,
                            new Vector3f(side * 0.34F, lift + 0.35F, z),
                            new Vector3f(out * 1.35F, lift + 1.25F + 0.35F * Mth.cos(wave), z * 1.2F),
                            new Vector3f(out * 0.7F, foot - 0.26F, reach),
                            new Vector3f(out * 1.3F, foot, reach + 0.24F * side));
                }
                for (int i = 0; i < 3; i++) {
                    float wave = phase * 1.2F + 2.3F * i + side;
                    float z = (i - 1) * 1.16F;
                    float high = 2.75F + 0.48F * Mth.sin(wave);
                    float spread = side * (1.6F + 0.48F * Mth.cos(wave));
                    float strike = i == 0 ? lash : 0;
                    arm(pose.last(), skin, light, overlay, open, i == 0 ? 0.18F : 0.13F, wave,
                            new Vector3f(side * 0.52F, lift + 0.45F, z),
                            new Vector3f(2.25F * side, 0.5F, z * 1.65F),
                            new Vector3f(spread, high + 0.9F, z * 1.8F),
                            new Vector3f(Mth.lerp(strike, spread * 0.66F, side * 0.15F),
                                    Mth.lerp(strike, high - 0.45F, 1), Mth.lerp(strike, z * 1.25F + Mth.sin(wave), -3.3F)));
                }
            }
        }
        pose.popPose();
        super.render(car, yaw, partial, pose, buffers, light);
    }

    /** Sweep a tapering tube along a cubic. Carry the radial axis along the curve to avoid twists at vertical tangents. */
    private void arm(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float open, float thickness, float phase,
                     Vector3f base, Vector3f a, Vector3f b, Vector3f tip) {
        Vector3f axis = new Vector3f(0, 0, 1), across = new Vector3f(), tangent = new Vector3f(), point = new Vector3f();
        Vector3f da = new Vector3f(a).sub(base), db = new Vector3f(b).sub(a), dc = new Vector3f(tip).sub(b);
        for (int i = 0; i <= STEPS; i++) {
            float t = (float) i / STEPS, u = 1 - t;
            point.set(base).mul(u * u * u).fma(3 * u * u * t, a).fma(3 * u * t * t, b).fma(t * t * t, tip);
            tangent.set(da).mul(u * u).fma(2 * u * t, db).fma(t * t, dc).normalize();
            tangent.cross(axis, across).normalize();
            across.cross(tangent, axis);
            float curl = 0.13F * Mth.sin(t * Mth.PI);
            point.fma(curl * Mth.sin(phase * 2 - 10 * t), across).fma(curl * Mth.cos(phase - 12 * t), axis);
            point.lerp(base, 1 - open);
            float radius = thickness * open * (1 - t * t) * (1 + 0.1F * Mth.sin(phase * 2 - 16 * t));
            int row = (i & 1) * SIDES;
            for (int j = 0; j < SIDES; j++) {
                float angle = j * Mth.TWO_PI / SIDES;
                Vector3f n = normals[row + j].set(axis).mul(Mth.cos(angle)).fma(Mth.sin(angle), across);
                rings[row + j].set(point).fma(radius, n);
            }
            if (i == 0) continue;
            int last = SIDES - row;
            for (int j = 0; j < SIDES; j++) {
                int next = (j + 1) % SIDES;
                vertex(pose, out, light, overlay, last + j, j, i - 1);
                vertex(pose, out, light, overlay, last + next, j + 1, i - 1);
                vertex(pose, out, light, overlay, row + next, j + 1, i);
                vertex(pose, out, light, overlay, row + j, j, i);
            }
        }
    }

    private void vertex(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int index, int u, int v) {
        Vector3f p = rings[index], n = normals[index];
        out.addVertex(pose, p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv((float) u / SIDES, (float) v / STEPS)
                .setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
    }

    @Override
    public ResourceLocation getTextureLocation(WreckMimic entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
