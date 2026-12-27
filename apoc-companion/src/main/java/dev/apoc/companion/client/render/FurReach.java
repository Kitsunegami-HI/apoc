package dev.apoc.companion.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.squad.WheelEntry;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Capture only the current participant's visible geometry, after animation, physics and clothing masks. */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class FurReach {
    private record Sample(UUID companion, int frame, double time, boolean ear, int side, Palm.Pose pose) {}
    private static final Map<Player, Sample> LAST = new WeakHashMap<>();
    private static final Map<Integer, ModelPart> SKINS = new java.util.HashMap<>();
    private static int frame;
    private static boolean handDrawn;

    private final List<Palm.Surface> surfaces = new ArrayList<>();
    private final Matrix4f inverse, local = new Matrix4f();
    private final Vector3f v = new Vector3f();
    private final AbstractClientPlayer owner;
    private final CompanionEntity her;
    private final float yaw, progress;
    private final Vec3 shift;
    private final double time;

    @SubscribeEvent
    static void start(RenderFrameEvent.Pre event) {
        frame++;
        handDrawn = false;
    }

    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        if (handDrawn && event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().isEmpty())
            event.setCanceled(true);
    }

    /** Signed progress. Positive for an ear stroke, negative for brushing the tail, zero when idle. */
    public static float gesture(CompanionEntity c, float pt) {
        Pose pose = c.togetherPose();
        if (!pose.touch() || c.reaction() == 0) return 0;
        float ticks = Together.age(c.reaction(), c.level().getGameTime()) + pt;
        return ticks > 0 && ticks < pose.duration ? (pose == Pose.EAR ? ticks : -ticks) / pose.duration : 0;
    }

    public static FurReach begin(CompanionEntity her, Matrix4f root, float pt) {
        float progress = gesture(her, pt);
        if (progress == 0 || !her.isAlive() || her.isPassenger() || her.downed() || her.limp()
                || !(her.getOwner() instanceof AbstractClientPlayer p) || !p.isAlive() || p.isInvisible()
                || p.isUsingItem() || p.swinging || p.isPassenger() || p.isVehicle() || !p.getMainHandItem().isEmpty()
                || !p.getOffhandItem().isEmpty() || p.distanceToSqr(her) > 10) return null;
        return new FurReach(her, p, root, pt, progress);
    }

    private FurReach(CompanionEntity c, AbstractClientPlayer player, Matrix4f root, float pt, float progress) {
        owner = player;
        her = c;
        this.progress = progress;
        time = c.level().getGameTime() + (double) pt;
        yaw = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        shift = player.getPosition(pt).subtract(c.getPosition(pt));
        inverse = new Matrix4f().rotateY(yaw * Mth.DEG_TO_RAD)
                .translate((float) -shift.x, (float) -shift.y, (float) -shift.z).mul(new Matrix4f(root).invert());
    }

    void sample(GeoCube cube, Matrix4f matrix, WheelEntry zone) {
        local.set(inverse).mul(matrix);
        float x = 99, y = 99, z = 99, X = -99, Y = -99, Z = -99;
        for (var quad : cube.quads()) {
            if (quad == null) continue;
            for (var vertex : quad.vertices()) {
                local.transformPosition(vertex.position(), v);
                x = Math.min(x, v.x); y = Math.min(y, v.y); z = Math.min(z, v.z);
                X = Math.max(X, v.x); Y = Math.max(Y, v.y); Z = Math.max(Z, v.z);
            }
        }
        if (x > X || Y < .30 || z > 1.15 || Z < -.16 || x > 1 || X < -1) return;
        boolean wanted = zone == (progress > 0 ? WheelEntry.EAR : WheelEntry.TAIL);
        surfaces.add(new Palm.Surface(new AABB(x, y, z, X, Y, Z), wanted));
    }

    // Player and companion can be rendered in either order. Keep at most one frame of body-relative data.
    public static boolean apply(Player p, ModelPart arm) {
        Sample s = LAST.get(p);
        if (s == null || frame - s.frame > 1 || p.isUsingItem() || p.swinging
                || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return false;
        arm.xRot = s.pose.pitch();
        arm.yRot = s.pose.yaw();
        arm.zRot = 0;
        arm.yScale *= s.pose.stretch();
        return true;
    }

    private static int side(Player p) { return p.getMainArm() == HumanoidArm.RIGHT ? -1 : 1; }

    public static boolean useLeft(Player p) {
        Sample s = LAST.get(p);
        return s != null && frame - s.frame <= 1 && s.side > 0;
    }

    void finish(PoseStack stack, MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        boolean slim = owner.getSkin().model() == PlayerSkin.Model.SLIM;
        Sample last = LAST.get(owner);
        if (last != null && (frame - last.frame > 1 || last.ear != (progress > 0)
                || !last.companion.equals(her.getUUID()) || time < last.time || time - last.time > 3)) last = null;
        int side = progress > 0 ? side(owner) * (Together.opposite(her.reaction()) ? -1 : 1)
                : last != null ? last.side : Palm.tailHand(surfaces, side(owner));
        if (last != null && last.side != side) last = null;
        double t = Math.abs(progress);
        var pose = Palm.solve(surfaces, side, slim, progress > 0, t * Math.PI * 4,
                Math.min(t, 1 - t) * 5.2, last == null ? null : last.pose.aim(), last == null ? 1 : time - last.time);
        if (pose == null) { LAST.remove(owner); return; }
        LAST.put(owner, new Sample(her.getUUID(), frame, time, progress > 0, side, pose));
        if (owner != mc.getCameraEntity() || !mc.options.getCameraType().isFirstPerson() || owner.isSpectator()
                || mc.options.hideGui && mc.screen == null) return;
        // Render in the world depth pass, never on top of the head or through a wall.
        handDrawn = true;
        stack.pushPose();
        stack.translate(shift.x, shift.y, shift.z);
        stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        stack.scale(-1, -1, 1);
        Vec3 origin = Palm.shoulder(side, slim);
        stack.translate(origin.x, -origin.y, 0);
        stack.mulPose(Axis.YP.rotation(pose.yaw()));
        stack.mulPose(Axis.XP.rotation(pose.pitch()));
        float unit = (float) Palm.UNIT;
        stack.scale(unit * 16, unit * 16 * pose.stretch(), unit * 16);
        var texture = owner.getSkin().texture();
        arm(side, slim, false).render(stack, buffers.getBuffer(RenderType.entitySolid(texture)), light, OverlayTexture.NO_OVERLAY);
        if (owner.isModelPartShown(side < 0 ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE))
            arm(side, slim, true).render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY);
        stack.popPose();
    }

    private static ModelPart arm(int side, boolean slim, boolean sleeve) {
        int key = (side < 0 ? 4 : 0) | (slim ? 2 : 0) | (sleeve ? 1 : 0);
        return SKINS.computeIfAbsent(key, k -> {
            float pad = sleeve ? .25f : 0, width = slim ? 3 : 4;
            int u = side < 0 ? 40 : sleeve ? 48 : 32, v = side > 0 ? 48 : sleeve ? 32 : 16;
            var cube = new ModelPart.Cube(u, v, -width / 2, -2, -2, width, 12, 4, pad, pad, pad,
                    false, 64, 64, EnumSet.allOf(Direction.class));
            return new ModelPart(List.of(cube), Map.of());
        });
    }
}
