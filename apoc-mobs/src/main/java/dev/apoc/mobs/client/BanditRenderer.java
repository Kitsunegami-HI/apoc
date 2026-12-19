package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import java.util.stream.IntStream;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Draws bandits as players are drawn, with skins laid out as theirs: {@code textures/entity/bandit/<n>.png}, or a boss's own
 * ({@code textures/entity/boss/<name>.png}, as its tier says). How they hold
 * the guns of gun mods is those mods' to say.
 */
public class BanditRenderer extends HumanoidMobRenderer<Bandit, PlayerModel<Bandit>> {
    private static final ResourceLocation[] SKINS = IntStream.range(0, Bandit.SKINS)
            .mapToObj(n -> ApocMobs.id("textures/entity/bandit/" + n + ".png")).toArray(ResourceLocation[]::new);
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public BanditRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    public boolean shouldRender(Bandit bandit, Frustum frustum, double camX, double camY, double camZ) {
        if (super.shouldRender(bandit, frustum, camX, camY, camZ)) return true;
        if (bandit.railAttachDy() > 0.5F
                && frustum.isVisible(bandit.getBoundingBox().expandTowards(0, bandit.railAttachDy() + 0.5, 0))) {
            return true;
        }
        Vec3 to = bandit.laserTo();
        return to != null && frustum.isVisible(new AABB(bandit.getEyePosition(), to).inflate(0.5));
    }

    @Override
    public void render(Bandit bandit, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.rightArmPose = hold(bandit);
        super.render(bandit, yaw, partialTick, pose, buffers, light);
        if (bandit.isAlive() && bandit.railAttachDy() > 0.5F) renderRailHoist(bandit, partialTick, pose, buffers, light);
        if (bandit.isAlive() && bandit.laserTo() != null) renderLaser(bandit, partialTick, pose, buffers);
    }

    /** Draws the overhead steel trolley clamp and taut hoist rod connecting the back shackle up to the ceiling rail. */
    private static void renderRailHoist(Bandit bandit, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float bodyYaw = Mth.rotLerp(partialTick, bandit.yBodyRotO, bandit.yBodyRot) * Mth.DEG_TO_RAD;
        double backX = Math.sin(bodyYaw);
        double backZ = -Math.cos(bodyYaw);
        Vec3 shackle = new Vec3(backX * 0.34, 2.02, backZ * 0.34);
        double topY = bandit.railAttachDy();
        Vec3 trolley = new Vec3(0, topY - 0.06, 0);

        PoseStack.Pose last = pose.last();
        VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(WHITE));

        // Overhead steel trolley carriage clamping the rail underside.
        drawBox(vc, last, -0.12, topY - 0.11, -0.12, 0.12, topY + 0.03, 0.12, 58, 62, 68, light);
        // Compact power indicator pip on the carriage front/back faces.
        boolean powered = bandit.isRailPowered();
        int pipLight = powered ? LightTexture.FULL_BRIGHT : light;
        int pr = powered ? 80 : 70, pg = powered ? 220 : 35, pb = powered ? 100 : 35;
        drawBox(vc, last, -0.04, topY - 0.08, -0.135, 0.04, topY - 0.02, 0.135, pr, pg, pb, pipLight);
        // Clevis clamp seated around the back hoist shackle.
        drawBox(vc, last, shackle.x - 0.055, shackle.y - 0.055, shackle.z - 0.055,
                shackle.x + 0.055, shackle.y + 0.055, shackle.z + 0.055, 92, 96, 102, light);
        // Taut square-section steel hoist strut linking shackle to overhead trolley.
        drawStrut(vc, last, shackle, trolley, 0.032, 74, 78, 84, light);
    }

    private static void drawStrut(VertexConsumer vc, PoseStack.Pose pose, Vec3 a, Vec3 b, double half,
            int r, int g, int bl, int light) {
        Vec3 axis = b.subtract(a);
        if (axis.lengthSqr() < 1e-6) return;
        Vec3 dir = axis.normalize();
        Vec3 ref = Math.abs(dir.x) < 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
        Vec3 u = dir.cross(ref).normalize().scale(half);
        Vec3 v = dir.cross(u).normalize().scale(half);
        Vec3[] bottom = {a.subtract(u).subtract(v), a.add(u).subtract(v), a.add(u).add(v), a.subtract(u).add(v)};
        Vec3[] top = {b.subtract(u).subtract(v), b.add(u).subtract(v), b.add(u).add(v), b.subtract(u).add(v)};
        Vec3[] normals = {v.scale(-1).normalize(), u.normalize(), v.normalize(), u.scale(-1).normalize()};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            quad(vc, pose, bottom[i], bottom[j], top[j], top[i], normals[i], r, g, bl, light);
        }
    }

    private static void drawBox(VertexConsumer vc, PoseStack.Pose pose, double x0, double y0, double z0,
            double x1, double y1, double z1, int r, int g, int b, int light) {
        Vec3 p000 = new Vec3(x0, y0, z0), p100 = new Vec3(x1, y0, z0), p110 = new Vec3(x1, y1, z0), p010 = new Vec3(x0, y1, z0);
        Vec3 p001 = new Vec3(x0, y0, z1), p101 = new Vec3(x1, y0, z1), p111 = new Vec3(x1, y1, z1), p011 = new Vec3(x0, y1, z1);
        quad(vc, pose, p000, p010, p110, p100, new Vec3(0, 0, -1), r, g, b, light);
        quad(vc, pose, p101, p111, p011, p001, new Vec3(0, 0, 1), r, g, b, light);
        quad(vc, pose, p001, p011, p010, p000, new Vec3(-1, 0, 0), r, g, b, light);
        quad(vc, pose, p100, p110, p111, p101, new Vec3(1, 0, 0), r, g, b, light);
        quad(vc, pose, p010, p011, p111, p110, new Vec3(0, 1, 0), r, g, b, light);
        quad(vc, pose, p001, p000, p100, p101, new Vec3(0, -1, 0), r, g, b, light);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 n,
            int r, int g, int bl, int light) {
        solidVertex(vc, pose, a, 0F, 0F, n, r, g, bl, light);
        solidVertex(vc, pose, b, 1F, 0F, n, r, g, bl, light);
        solidVertex(vc, pose, c, 1F, 1F, n, r, g, bl, light);
        solidVertex(vc, pose, d, 0F, 1F, n, r, g, bl, light);
        // Back-face pass so arbitrary winding still renders solid from every camera angle.
        solidVertex(vc, pose, d, 0F, 1F, n, r, g, bl, light);
        solidVertex(vc, pose, c, 1F, 1F, n, r, g, bl, light);
        solidVertex(vc, pose, b, 1F, 0F, n, r, g, bl, light);
        solidVertex(vc, pose, a, 0F, 0F, n, r, g, bl, light);
    }

    private static void solidVertex(VertexConsumer vc, PoseStack.Pose pose, Vec3 p, float u, float v, Vec3 n,
            int r, int g, int b, int light) {
        vc.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(r, g, b, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }

    private void renderLaser(Bandit bandit, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Vec3 rawTo = bandit.laserTo();
        if (rawTo == null) return;
        Vec3 origin = bandit.getPosition(partialTick);
        Vec3 shoulder = origin.add(0, bandit.getEyeHeight() - 0.14, 0);
        Vec3 rawDir = rawTo.subtract(shoulder);
        if (rawDir.lengthSqr() < 1e-4) return;
        Vec3 dir = rawDir.normalize();
        Vec3 right = Math.abs(dir.y) > 0.99 ? new Vec3(1, 0, 0) : dir.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 from = shoulder.add(right.scale(0.18)).add(dir.scale(Math.min(0.55, rawDir.length() * 0.4)));
        BlockHitResult clip = bandit.level().clip(new ClipContext(from, rawTo, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bandit));
        Vec3 to = clip.getType() == HitResult.Type.MISS ? rawTo : clip.getLocation();

        Vec3 a = from.subtract(origin);
        Vec3 b = to.subtract(origin);
        Vec3 cam = this.entityRenderDispatcher.camera.getPosition();
        double camDist = cam.distanceTo(from.add(to).scale(0.5));
        double scale = 1.0 + Math.min(camDist, 96.0) / 40.0;
        Vec3 view = cam.subtract(from.add(to).scale(0.5));
        Vec3 side = dir.cross(view);
        if (side.lengthSqr() < 1e-6) side = right;
        side = side.normalize();

        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        Matrix4f mat = pose.last().pose();
        drawBeam(vc, mat, a, b, side.scale(0.020 * scale), 220, 0, 0, 130);
        drawBeam(vc, mat, a, b, side.scale(0.007 * scale), 255, 16, 16, 255);

        Vec3 dotSide = view.cross(new Vec3(0, 1, 0));
        if (dotSide.lengthSqr() < 1e-6) dotSide = new Vec3(1, 0, 0);
        dotSide = dotSide.normalize().scale(0.032 * scale);
        Vec3 dotUp = dotSide.cross(view).normalize().scale(0.032 * scale);
        drawBeam(vc, mat, b.subtract(dotUp), b.add(dotUp), dotSide, 255, 24, 24, 255);
    }

    private static void drawBeam(VertexConsumer vc, Matrix4f mat, Vec3 a, Vec3 b, Vec3 side, int r, int g, int bl, int alpha) {
        Vec3[] c = {a.add(side), a.subtract(side), b.subtract(side), b.add(side)};
        for (int i = 0; i < 4; i++) vertex(vc, mat, c[i], r, g, bl, alpha);
        for (int i = 3; i >= 0; i--) vertex(vc, mat, c[i], r, g, bl, alpha);
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, Vec3 p, int r, int g, int b, int a) {
        vc.addVertex(mat, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a);
    }

    private static HumanoidModel.ArmPose hold(Bandit bandit) {
        ItemStack held = bandit.getMainHandItem();
        if (held.isEmpty()) return HumanoidModel.ArmPose.EMPTY;
        if (!(held.getItem() instanceof CrossbowItem)) return HumanoidModel.ArmPose.ITEM;
        if (bandit.isUsingItem()) return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
        return bandit.isAiming() ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.ITEM;
    }

    /** As players are. */
    @Override
    protected void scale(Bandit bandit, PoseStack pose, float partialTick) {
        pose.scale(0.9375F, 0.9375F, 0.9375F);
    }

    /** Its own skin if its tier gives it one (a boss's); else one of the bandits'. */
    @Override
    public ResourceLocation getTextureLocation(Bandit bandit) {
        ResourceLocation own = bandit.ownSkin();
        return own != null ? own : SKINS[bandit.skin()];
    }
}
