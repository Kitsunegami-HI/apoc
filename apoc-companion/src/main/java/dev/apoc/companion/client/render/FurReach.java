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
import net.minecraft.world.level.block.Blocks;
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
    private record Sample(UUID companion, int frame, double time, Pose kind, boolean ear, int side,
                          Palm.Pose left, Palm.Pose right, float bend, float progress) {
        Palm.Pose arm(int sign) { return sign > 0 ? left : right; }
    }
    private static final Map<Player, Sample> LAST = new WeakHashMap<>();
    private static final Map<Integer, ModelPart> SKINS = new java.util.HashMap<>();
    private static int frame;
    private static boolean handDrawn;

    private final List<Palm.Surface> surfaces = new ArrayList<>();
    private final Matrix4f inverse, local = new Matrix4f();
    private final Vector3f v = new Vector3f();
    private final AbstractClientPlayer owner;
    private final CompanionEntity her;
    private final float yaw, progress, bend;
    private final Pose kind;
    private Vec3 cheekLeft, cheekRight, armA, armB;
    private final Vec3 shift;
    private final double time;

    @SubscribeEvent
    static void start(RenderFrameEvent.Pre event) {
        frame++;
        handDrawn = false;
    }

    @SubscribeEvent
    static void nestView(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.getCameraEntity() != mc.player
                || !mc.options.getCameraType().isFirstPerson()) return;
        float pt = (float) event.getPartialTick();
        float recline = TenderMotion.reclining(mc.player, pt);
        if (recline > 0) {
            event.setPitch(Mth.lerp(recline, event.getPitch(), -13f + event.getPitch() * .09f));
            event.setYaw(Mth.rotLerp(recline, event.getYaw(), mc.player.yBodyRot));
            return;
        }
        float sit = CompanyMotion.seat(mc.player, (float) event.getPartialTick());
        if (sit > 0) {
            event.setPitch(event.getPitch() + sit * Mth.clamp(51 - event.getPitch(), -14, 38));
            return;
        }
        Sample s = LAST.get(mc.player);
        if (s != null && frame - s.frame <= 1 && (s.kind == Pose.CURL || s.kind == Pose.RUB)) {
            var hand = s.arm(s.side);
            if (hand != null) {
                var target = hand.aim();
                float pitch = (float) Math.toDegrees(Math.atan2(mc.player.getEyeHeight() - target.y, target.horizontalDistance()));
                float yaw = (float) Math.toDegrees(Math.atan2(-target.x, target.z));
                float weight = CompanyMotion.weight(s.progress * s.kind.duration, s.kind.duration);
                event.setPitch(Mth.lerp(weight, event.getPitch(), Mth.clamp(pitch, 28, 61)));
                event.setYaw(event.getYaw() + weight * Mth.clamp(yaw * (target.y > 1 ? .14f : .4f), -17, 17));
            }
            return;
        }
        if (s != null && s.kind.duet() && frame-s.frame<=1) {
            float w = CompanyMotion.weight(s.progress*s.kind.duration,s.kind.duration);
            boolean dance = s.kind==Pose.DANCE;
            float angle=Mth.wrapDegrees(event.getYaw()-mc.player.yBodyRot);
            w *= Mth.clamp((74-Math.abs(angle))/35,0,1);
            event.setYaw(Mth.rotLerp(w,event.getYaw(),mc.player.yBodyRot-(dance?0:50)));
            event.setPitch(Mth.lerp(w,event.getPitch(),dance?23:29));
            return;
        }
        if (s == null || s.kind != Pose.NEST && s.kind != Pose.LINGER || frame - s.frame > 1) return;
        float w = Mth.clamp(Math.min(s.progress, 1 - s.progress) * (s.kind == Pose.LINGER ? 120 : 5), 0, 1);
        if (s.kind == Pose.LINGER) {
            // Only guide the initial glance. Give aim back before she keeps pace alongside.
            w *= Mth.clamp((100 - s.progress * Pose.LINGER.duration) / 35, 0, 1);
        }
        float angle = Mth.wrapDegrees(event.getYaw() - mc.player.yBodyRot);
        w = w * w * (3 - 2 * w) * Mth.clamp((63 - Math.abs(angle)) / 27, 0, 1);
        event.setYaw(event.getYaw() - w * (s.kind == Pose.LINGER ? 40 : 21));
        event.setPitch(event.getPitch() + w * Mth.clamp(43 - event.getPitch(), -8, 16));
    }

    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        var p = Minecraft.getInstance().player;
        if (p != null && TenderMotion.reclining(p, event.getPartialTick()) > 0) { event.setCanceled(true); return; }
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

    /** A separate timeline for paired gestures. Animation layers may also supply a shoulder support pose. */
    public static float support(CompanionEntity c, float pt) {
        Pose pose = c.togetherPose();
        if (!(pose.closeUp() || pose.duet() || pose == Pose.RUB || pose == Pose.CURL || pose == Pose.LAP || pose == Pose.BRUSH || pose == Pose.LINGER) || c.reaction() == 0 || Together.part(c.reaction()) != pose) return 0;
        float t = (Together.age(c.reaction(), c.level().getGameTime()) + pt) / pose.duration;
        return t > 0 && t < 1 ? t : 0;
    }

    public static FurReach begin(CompanionEntity her, Matrix4f root, float pt) {
        float paired = support(her, pt);
        float progress = paired != 0 ? paired : gesture(her, pt);
        if (progress == 0 || !her.isAlive() || her.isPassenger() || her.downed() || her.limp()
                || !(her.getOwner() instanceof AbstractClientPlayer p) || !p.isAlive() || p.isInvisible()
                || p.isUsingItem() || p.swinging || p.isPassenger() || p.isVehicle() || !p.getMainHandItem().isEmpty()
                || !p.getOffhandItem().isEmpty() || p.distanceToSqr(her) > 10) return null;
        return new FurReach(her, p, root, pt, progress, paired != 0);
    }

    private FurReach(CompanionEntity c, AbstractClientPlayer player, Matrix4f root, float pt, float progress, boolean paired) {
        owner = player;
        her = c;
        this.progress = progress;
        kind = paired ? (her.togetherPose().closeUp() || her.togetherPose().company() ? her.togetherPose() : Pose.HUG) : Pose.NONE;
        float peak = Mth.clamp((Math.min(progress, 1 - progress) - .05f) * 3.5f, 0, 1);
        bend = kind == Pose.HUG ? peak * peak * (3 - 2 * peak) : 0;
        time = c.level().getGameTime() + (double) pt;
        yaw = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        shift = player.getPosition(pt).subtract(c.getPosition(pt));
        inverse = new Matrix4f().rotateY(yaw * Mth.DEG_TO_RAD)
                .translate((float) -shift.x, (float) -shift.y, (float) -shift.z).mul(new Matrix4f(root).invert());
    }

    private Vec3 point(float x, float y, float z) {
        local.transformPosition(v.set(x / 16, y / 16, z / 16));
        return new Vec3(v.x, v.y, v.z);
    }

    /** Use physical bone matrices even for facial masks currently hidden by the expression. */
    void landmark(dev.apoc.companion.geo.cache.object.GeoBone b, Matrix4f matrix) {
        if (kind == Pose.NONE) return;
        String name = b.getName();
        if (kind == Pose.DANCE && (name.equals("LeftHand") || name.equals("RightHand"))) {
            local.set(inverse).mul(matrix);
            Vec3 hand=point(b.getPivotX(), b.getPivotY()-1, b.getPivotZ());
            if (name.equals("LeftHand")) armA=hand;
            else armB=hand;
            return;
        }
        if (!name.equals("Head") && !name.equals("RightArm") && !name.equals("LeftArm")) return;
        local.set(inverse).mul(matrix);
        if (name.equals("Head")) {
            if (kind == Pose.BRUSH || kind == Pose.LAP) {
                boolean dry = Together.reply(her.reaction()) == dev.apoc.companion.bond.Closeness.Reply.DRY;
                float phase = progress * (kind == Pose.LAP ? 30 : dry ? 16 : 10) * Mth.PI;
                float along = (dry ? 1.8f : 3.3f) * Mth.cos(phase);
                float y = b.getPivotY() + 3.8f + along;
                cheekLeft = point(b.getPivotX() - 3.35f, y, b.getPivotZ() + 3.9f);
                cheekRight = point(b.getPivotX() + 3.35f, y, b.getPivotZ() + 3.9f);
                if (cheekLeft.x < cheekRight.x) {
                    var swap = cheekRight;
                    cheekRight = cheekLeft;
                    cheekLeft = swap;
                }
                return;
            }
            float stroke = kind == Pose.CHEEK ? .95f * Mth.sin(progress * 12.56637f) : .18f * Mth.sin(progress * 6.283f);
            float y = b.getPivotY() + 1.64f + stroke;
            var a = point(b.getPivotX() - 5.45f, y, b.getPivotZ() - 3.95f);
            var other = point(b.getPivotX() + 5.45f, y, b.getPivotZ() - 3.95f);
            cheekLeft = a.x > other.x ? a : other;
            cheekRight = a.x > other.x ? other : a;
        } else {
            Vec3 at = point(b.getPivotX(), b.getPivotY(), b.getPivotZ());
            if (name.equals("LeftArm")) armA = at;
            else armB = at;
        }
    }

    private boolean earTarget() {
        return kind == Pose.RUB || kind == Pose.CURL && her.character().getPath().equals("uzuki_akari");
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
        boolean wanted = kind.tender() ? zone == (earTarget() ? WheelEntry.EAR : WheelEntry.TAIL)
                : kind == Pose.BRUSH && Together.opposite(her.reaction()) ? zone == WheelEntry.TAIL
                : kind == Pose.NONE && zone == (progress > 0 ? WheelEntry.EAR : WheelEntry.TAIL);
        surfaces.add(new Palm.Surface(new AABB(x, y, z, X, Y, Z), wanted));
    }

    // Player and companion can be rendered in either order. Keep at most one frame of body-relative data.
    private static Sample recent(Player p) {
        var s = LAST.get(p);
        if (s == null || frame - s.frame > 1 || p.isUsingItem() || p.swinging
                || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) return null;
        return s;
    }

    public static boolean active(Player p) { return recent(p) != null; }

    public static float bend(Player p) {
        var s = recent(p);
        return s == null ? 0 : s.bend;
    }

    public static boolean apply(Player p, ModelPart arm, int side) {
        Sample s = recent(p);
        if (s == null || s.arm(side) == null) return false;
        var pose = s.arm(side);
        arm.xRot = pose.pitch();
        arm.yRot = pose.yaw();
        arm.zRot = 0;
        arm.yScale *= pose.stretch();
        return true;
    }

    private static int side(Player p) { return p.getMainArm() == HumanoidArm.RIGHT ? -1 : 1; }

    private Vec3 origin(int sign, boolean slim) {
        if (kind == Pose.DANCE) return Palm.shoulder(sign,slim).add(DuetMotion.shoulder(her,progress*kind.duration),0,0);
        if (kind == Pose.LAP) return Palm.shoulder(sign, slim).add(0,
                -9.7 * Palm.UNIT * CompanyMotion.weight(progress * kind.duration, kind.duration), 0);
        return Palm.shoulder(sign, slim).add(0, -3.1 * Palm.UNIT * bend, 3.6 * Palm.UNIT * bend);
    }

    private Palm.Pose solve(int sign, boolean slim, Sample last) {
        var previous = last == null ? null : last.arm(sign);
        Vec3 aim = previous == null ? null : previous.aim();
        double dt = last == null ? 1 : time - last.time;
        double t = Math.abs(progress);
        double weight = Math.min(t, 1 - t) * 5.2;
        if (kind.company()) weight = CompanyMotion.weight((float) t * kind.duration, kind.duration);
        if (kind.tender()) {
            if (kind == Pose.RUB) {
                Vec3 cheek = sign > 0 ? cheekLeft : cheekRight;
                if (cheek == null) return null;
                return Palm.reach(surfaces, origin(sign, slim), sign, slim, false,
                        cheek.add(sign * .14, .025, .05), weight, aim, dt);
            }
            var target = Palm.cradle(surfaces, origin(sign, slim), sign, earTarget(), aim);
            if (target == null) return null;
            return Palm.reach(surfaces, origin(sign, slim), sign, slim, false, target, weight, aim, dt);
        }
        if (kind == Pose.BRUSH && Together.opposite(her.reaction())) {
            return Palm.solve(surfaces, sign, slim, false, t * Math.PI * 12, weight, aim, dt);
        }
        if (kind == Pose.NONE) {
            return Palm.solve(surfaces, sign, slim, progress > 0, t * Math.PI * 4, weight, aim, dt);
        }
        Vec3 goal;
        if (kind == Pose.LAP) {
            goal = sign > 0 ? armA : cheekRight;
            if (goal != null && sign > 0) goal = goal.add(.08, .08, .01);
        } else if (kind == Pose.CUP || kind == Pose.CHEEK || kind == Pose.BRUSH) {
            goal = sign > 0 ? cheekLeft : cheekRight;
            if (kind == Pose.CUP && sign != side(owner)) weight = Math.min(t - .043, 1 - t) * 5;
        } else {
            if (armA == null || armB == null) return null;
            goal = (armA.x > armB.x) == (sign > 0) ? armA : armB;
            if (kind == Pose.SNUG) goal=goal.add(.178,-.105,-.026);
            else if (kind == Pose.DANCE) goal=goal.add(.026*sign,0,-.012);
            else goal = goal.add(.055 * sign, -.065 + .025 * Math.sin(t * 12.57), .075);
        }
        return Palm.reach(surfaces, origin(sign, slim), sign, slim, false, goal, weight, aim, dt);
    }

    void finish(PoseStack stack, MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        boolean slim = owner.getSkin().model() == PlayerSkin.Model.SLIM;
        Sample last = LAST.get(owner);
        if (last != null && (frame - last.frame > 1 || last.ear != (progress > 0) || last.kind != kind
                || !last.companion.equals(her.getUUID()) || time < last.time || time - last.time > 3)) last = null;
        int side = progress > 0 ? side(owner) * (Together.opposite(her.reaction()) ? -1 : 1)
                : last != null ? last.side : Palm.tailHand(surfaces, side(owner));
        if (kind == Pose.CURL && !earTarget() || kind == Pose.BRUSH && Together.opposite(her.reaction()))
            side = last != null ? last.side : Palm.tailHand(surfaces, side(owner));
        if (kind == Pose.LINGER) side = -1;
        if (kind == Pose.SNUG) side = 1;
        if (last != null && last.side != side) last = null;
        boolean both = kind == Pose.DANCE || kind == Pose.LAP || kind == Pose.CUP || kind == Pose.NEST || kind == Pose.HUG;
        var left = both || side > 0 ? solve(1, slim, last) : null;
        var right = both || side < 0 ? solve(-1, slim, last) : null;
        if (left == null && right == null) { LAST.remove(owner); return; }
        LAST.put(owner, new Sample(her.getUUID(), frame, time, kind, progress > 0, side, left, right, bend, progress));
        if (kind == Pose.BRUSH && progress > .05 && progress < .95) {
            var hand = side > 0 ? left : right;
            if (hand != null) tool(stack, buffers, light, side, slim, hand);
        }
        if (owner != mc.getCameraEntity() || !mc.options.getCameraType().isFirstPerson() || owner.isSpectator()
                || mc.options.hideGui && mc.screen == null) return;
        handDrawn = true;
        if (left != null) draw(stack, buffers, light, 1, slim, left);
        if (right != null) draw(stack, buffers, light, -1, slim, right);
    }

    private void tool(PoseStack stack, MultiBufferSource buffers, int light, int side, boolean slim, Palm.Pose hand) {
        var wet = dev.apoc.companion.client.wet.WetWorld.of(her);
        boolean towel = Together.reply(her.reaction()) == dev.apoc.companion.bond.Closeness.Reply.DRY
                || wet != null && wet.towel(her.reaction());
        var wrist = origin(side, slim).add(Palm.direction(hand.pitch(), hand.yaw()).scale(Palm.LENGTH * hand.stretch()));
        stack.pushPose();
        stack.translate(shift.x, shift.y, shift.z);
        stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        stack.translate(wrist.x, wrist.y, wrist.z);
        stack.mulPose(Axis.YP.rotation(-hand.yaw()));
        stack.mulPose(Axis.XP.rotation(hand.pitch() + Mth.HALF_PI));
        float scale = CompanyMotion.weight(progress * kind.duration, kind.duration);
        stack.scale(scale, scale, scale);
        if (towel) {
            strip(stack, buffers, light, Blocks.WHITE_WOOL, -.148f, -.14f, -.032f, .296f, .28f, .04f);
            strip(stack, buffers, light, Blocks.LIGHT_BLUE_WOOL, -.15f, -.12f, -.034f, .30f, .022f, .044f);
        } else {
            strip(stack, buffers, light, Blocks.STRIPPED_CHERRY_LOG, -.17f, .053f, -.034f, .34f, .038f, .035f);
            for (int i = 0; i < 8; i++)
                strip(stack, buffers, light, Blocks.BIRCH_PLANKS, -.152f + .041f * i, -.056f, -.016f, .018f, .11f, .02f);
        }
        stack.popPose();
    }

    private static void strip(PoseStack stack, MultiBufferSource buffers, int light, net.minecraft.world.level.block.Block block,
                              float x, float y, float z, float dx, float dy, float dz) {
        stack.pushPose();
        stack.translate(x, y, z);
        stack.scale(dx, dy, dz);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), stack, buffers,
                light, OverlayTexture.NO_OVERLAY, net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
        stack.popPose();
    }

    private void draw(PoseStack stack, MultiBufferSource buffers, int light, int side, boolean slim, Palm.Pose pose) {
        stack.pushPose();
        stack.translate(shift.x, shift.y, shift.z);
        stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        stack.scale(-1, -1, 1);
        Vec3 origin = origin(side, slim);
        stack.translate(origin.x, -origin.y, -origin.z);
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
