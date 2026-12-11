package dev.apoc.optics.client;

import dev.apoc.fx.client.beam.LightBeam;
import dev.apoc.optics.ApocOptics;
import dev.apoc.optics.device.Carried;
import dev.apoc.optics.device.Kind;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The beams of players' lamps, for others to see, and themselves from behind; drawn by apoc-fx. */
final class LampBeams {
    private static final int COLOR = 0xFFF0D0;
    private static final float STRENGTH = 0.8F;
    /** How far one reaches, in blocks. */
    private static final double REACH = 16;
    /** Its radius at the lens, and how much wider it is a block further on. */
    private static final float LENS = 0.05F, WIDENING = 0.18F;
    /** A beam dies away over its last part, and should not before what it falls on: it goes on this many times as far. */
    private static final double BEYOND = 1.5;
    /** What is nearer than this to the lens has no beam before it. */
    private static final double NEAREST = 0.3;

    private LampBeams() {}

    static void collect(float partialTick, Consumer<LightBeam> beams) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player.isSpectator() || player == camera.getEntity() && !camera.isDetached()) continue;
            EquipmentSlot lamp = Carried.lit(player, Kind.LAMP);
            if (lamp != null && player.position().closerThan(camera.getPosition(), LightBeam.FAR)) beam(player, lamp, partialTick, beams);
        }
    }

    /** From the lamp to what its holder looks at. */
    private static void beam(AbstractClientPlayer player, EquipmentSlot lamp, float partialTick, Consumer<LightBeam> beams) {
        Vec3 eye = player.getEyePosition(partialTick), look = player.getViewVector(partialTick);
        BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(look.scale(REACH)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        // Both hands are on a gun, and it is held along the look, a little below the eye; its light is at its front.
        Vec3 from = lamp == EquipmentSlot.HEAD ? brow(player, eye, look, partialTick)
                : player.getMainHandItem().is(ApocOptics.TAKES_WEAPON_LIGHT) ? eye.add(look.scale(0.8 * player.getScale())).add(0, -0.32 * player.getScale(), 0)
                : hand(player, lamp, partialTick);
        Vec3 way = hit.getLocation().subtract(from);
        double length = way.length();
        if (way.dot(look) < NEAREST) return;
        double reaches = hit.getType() == HitResult.Type.MISS ? length : length * BEYOND;
        beams.accept(new LightBeam(from, from.add(way.scale(reaches / length)), LENS, LENS + (float) reaches * WIDENING, COLOR, STRENGTH));
    }

    /** Where a headlamp's glass is: the head turns about the neck. */
    private static Vec3 brow(AbstractClientPlayer player, Vec3 eye, Vec3 look, float partialTick) {
        Vec3 up = Vec3.directionFromRotation(player.getViewXRot(partialTick) - 90, player.getViewYRot(partialTick));
        return eye.add(0, -0.21 * player.getScale(), 0).add(look.scale(0.41 * player.getScale())).add(up.scale(0.37 * player.getScale()));
    }

    /** About where the glass of a flashlight in that hand of {@code player}'s is. */
    private static Vec3 hand(AbstractClientPlayer player, EquipmentSlot hand, float partialTick) {
        HumanoidArm arm = hand == EquipmentSlot.MAINHAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float yaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 ahead = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), right = new Vec3(-ahead.z, 0, ahead.x);
        return player.getPosition(partialTick).add(0, player.getEyeHeight() * 0.55, 0)
                .add(ahead.scale(0.53 * player.getScale())).add(right.scale((arm == HumanoidArm.RIGHT ? 0.35 : -0.35) * player.getScale()));
    }
}
