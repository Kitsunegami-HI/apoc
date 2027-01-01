package dev.apoc.companion.client.squad;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.SquadPayloads;
import dev.apoc.companion.squad.WheelEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The part under the reticle, using this frame's worn model, animated bones and actual cube transforms. */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class TouchPick {
    private static CompanionEntity target;
    private static WheelEntry part;
    private static float nearest;
    private static boolean pressed;
    private final CompanionEntity her;
    private final Vector3f eye, direction;
    private final Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f();

    public static WheelEntry hovered() { return part == WheelEntry.EAR_OTHER ? WheelEntry.EAR : part; }

    public String oppositeEar() {
        // She faces her owner when she offers an ear.
        return Minecraft.getInstance().player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT
                ? "Right_ear" : "Left_ear";
    }

    private static boolean enabled(Minecraft mc) {
        return mc.player != null && mc.screen == null && mc.level != null && mc.getCameraEntity() == mc.player
                && mc.options.getCameraType().isFirstPerson() && !mc.player.isSpectator() && !mc.player.isVehicle()
                && mc.options.keySprint.isDown() && !mc.options.keyShift.isDown() && !CommandKey.held()
                && mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty() && SquadClient.downtime();
    }

    @SubscribeEvent
    static void begin(RenderFrameEvent.Pre event) {
        target = null;
        part = null;
        nearest = 3;
    }

    private TouchPick(CompanionEntity her, Matrix4f matrix, float pt) {
        this.her = her;
        var player = Minecraft.getInstance().player;
        eye = matrix.transformPosition(player.getEyePosition(pt).subtract(her.getPosition(pt)).toVector3f());
        direction = matrix.transformDirection(player.getViewVector(pt).toVector3f()).normalize();
    }

    public static TouchPick forModel(CompanionEntity her, Matrix4f matrix, float pt) {
        var mc = Minecraft.getInstance();
        if (her.reserve() || !enabled(mc) || dev.apoc.companion.bond.Memento.handing(her) || her.distanceToSqr(mc.player) > 16 || (!her.relaxed() && her.togetherPose() != Pose.OFFER)
                || her.limp() || her.downed()
                || !mc.player.getUUID().equals(her.getOwnerUUID())) return null;
        if (mc.hitResult instanceof EntityHitResult e && e.getEntity() != her) return null;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK)
            nearest = Math.min(nearest, (float) mc.player.getEyePosition(pt).distanceTo(mc.hitResult.getLocation()));
        return new TouchPick(her, matrix, pt);
    }

    public void cube(GeoCube cube, Matrix4f matrix, WheelEntry zone) {
        for (var quad : cube.quads()) {
            if (quad == null) continue;
            var v = quad.vertices();
            matrix.transformPosition(v[0].position(), a);
            matrix.transformPosition(v[1].position(), b);
            matrix.transformPosition(v[2].position(), c);
            matrix.transformPosition(v[3].position(), d);
            float hit = Intersectionf.intersectRayTriangle(eye, direction, a, b, c, 1e-8f);
            if (hit < 0) hit = Intersectionf.intersectRayTriangle(eye, direction, a, c, d, 1e-8f);
            if (hit > 0 && hit < nearest) {
                nearest = hit;
                target = her;
                part = her.togetherPose() == Pose.OFFER ? WheelEntry.ANSWER : zone;
                if (hovered() == WheelEntry.EAR && !her.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty())
                    part = null;
            }
        }
    }

    @SubscribeEvent
    static void hint(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (part == null || mc.options.hideGui || !enabled(mc)) return;
        var g = event.getGuiGraphics();
        g.drawCenteredString(mc.font, Component.translatable("apoc_companion.touch.hint",
                mc.options.keyUse.getTranslatedKeyMessage(), Component.translatable("apoc_companion.wheel." + part.key())),
                g.guiWidth() / 2, g.guiHeight() / 2 + 16, 0xffffe1ac);
    }

    @SubscribeEvent
    static void release(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown() || mc.player == null) pressed = false;
    }

    @SubscribeEvent
    static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || !enabled(mc)) return;
        if (!pressed && (part == null || target == null || target.isRemoved() || target.level() != mc.level
                || mc.getConnection() == null || !mc.getConnection().hasChannel(SquadPayloads.WheelPayload.TYPE))) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (pressed) return;
        pressed = true;
        var aim = Aim.entity(target.getId(), target.getBoundingBox().getCenter(), mc.player.getLookAngle());
        PacketDistributor.sendToServer(new SquadPayloads.WheelPayload(aim, part));
    }
}
