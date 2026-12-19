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
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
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

    public BanditRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
    }

    @Override
    public boolean shouldRender(Bandit bandit, Frustum frustum, double camX, double camY, double camZ) {
        if (super.shouldRender(bandit, frustum, camX, camY, camZ)) return true;
        Vec3 to = bandit.laserTo();
        return to != null && frustum.isVisible(new AABB(bandit.getEyePosition(), to).inflate(0.5));
    }

    @Override
    public void render(Bandit bandit, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        model.rightArmPose = hold(bandit);
        super.render(bandit, yaw, partialTick, pose, buffers, light);
        if (bandit.isAlive() && bandit.laserTo() != null) renderLaser(bandit, partialTick, pose, buffers);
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
