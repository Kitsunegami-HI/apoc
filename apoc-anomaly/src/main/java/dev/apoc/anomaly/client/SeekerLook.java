package dev.apoc.anomaly.client;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.anomaly.client.Solids.Solid;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.relic.Relic;
import dev.apoc.anomaly.relic.Relics;
import dev.apoc.anomaly.relic.Seek;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 指北锥: a cone of steel with a red point, which it has towards the nearest anomaly wherever it is in the world, in hand or
 * lying, and turns about it the faster the nearer that is ({@link Seek}). With none about, and in a slot, it wanders. From
 * the anomalies this client knows of: nothing is sent for it.
 */
final class SeekerLook implements RelicLook {
    private static final int SIDES = 6;
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private final Solid pale = RelicBodies.stripes(SIDES, 0.36f, 0.18f, 0.375f, 0), dark = RelicBodies.stripes(SIDES, 0.36f, 0.18f, 0.375f, 1),
            point = Solids.prism(SIDES, 0.18f, 0, 0.4f), rim = Solids.ring(16, 4, 0.12f).scaled(0.5f);

    /** Where one points and how far round it is, as its speed changes: by the stack that is drawn, as it is the same from frame to frame. */
    private static final class Turning {
        private final Vector3f to = new Vector3f();
        private float round;
        private long at = -1;
    }

    private final Map<ItemStack, Turning> turning = new MapMaker().weakKeys().makeMap();

    @Override
    public void draw(ItemStack stack, ItemDisplayContext context, float seconds, PoseStack pose, MultiBufferSource buffers, int light) {
        if (context == ItemDisplayContext.GUI) {
            // As a needle is drawn, up and to the right, and never quite still.
            pose.mulPose(Axis.ZP.rotationDegrees(-42 + 14 * Mth.sin(seconds * 0.5f) + 6 * Mth.sin(seconds * 1.3f)));
            pose.mulPose(Axis.XP.rotationDegrees(-18));
            body(pose, buffers, seconds * Seek.speed(-1, 0) * 2 % 1, light);
            return;
        }
        Turning mine = turning.computeIfAbsent(stack, s -> new Turning());
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f toEye = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        // The hand is drawn in a space of its own, close before the eye: from there it is as from the eye itself.
        Vector3f off = context.firstPerson() ? new Vector3f() : toEye.transformPosition(new Vector3f()).rotate(camera.rotation());
        Vec3 here = camera.getPosition().add(off.x, off.y, off.z);
        float reach = reach(stack);
        AnomalyEntity nearest = nearest(here, reach);
        Vector3f to;
        if (nearest == null) {
            float a = seconds * 0.35f + 1.2f * Mth.sin(seconds * 0.23f);
            to = new Vector3f(Mth.cos(a), 0.25f * Mth.sin(seconds * 0.4f), Mth.sin(a)).normalize();
        } else {
            to = nearest.middle(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true)).subtract(here).toVector3f();
            if (to.lengthSquared() < 1.0e-4f) to.set(UP);
            to.normalize();
        }
        turn(mine, to, Seek.speed(nearest == null ? -1 : nearest.outside(here), reach));
        // From the world into what is drawn here.
        Vector3f local = new Vector3f(mine.to).rotate(new Quaternionf(camera.rotation()).conjugate());
        toEye.invert(new Matrix4f()).transformDirection(local).normalize();
        pose.mulPose(new Quaternionf().rotationTo(UP, local));
        body(pose, buffers, mine.round, light);
    }

    private static void turn(Turning mine, Vector3f to, float speed) {
        long now = net.minecraft.Util.getMillis();
        if (mine.at < 0 || now - mine.at > 1000) mine.to.set(to);
        else {
            float passed = (now - mine.at) / 1000f;
            mine.round = (mine.round + passed * speed) % 1;
            mine.to.lerp(to, 1 - (float) Math.exp(-passed * 7));
            // Right about, there is no way between.
            if (mine.to.lengthSquared() < 1.0e-4f) mine.to.set(to);
            mine.to.normalize();
        }
        mine.at = now;
    }

    private static float reach(ItemStack stack) {
        Relic relic = Relics.of(stack);
        return relic == null ? 0 : (float) relic.does().stream().filter(w -> w.effect() instanceof Seek).mapToDouble(Relic.Working::radius).max().orElse(0);
    }

    private static @Nullable AnomalyEntity nearest(Vec3 here, float reach) {
        AnomalyEntity nearest = null;
        double least = Double.MAX_VALUE;
        if (Minecraft.getInstance().level == null) return null;
        for (AnomalyEntity a : About.near(Minecraft.getInstance().level, here, reach)) {
            // Of two that it is in at once, the one whose middle is nearer.
            double far = a.outside(here) + a.middle().distanceTo(here) * 1.0e-3;
            if (far < least) {
                least = far;
                nearest = a;
            }
        }
        return nearest;
    }

    /** Along the y axis, its point up. */
    private void body(PoseStack pose, MultiBufferSource buffers, float round, int light) {
        pose.mulPose(Axis.YP.rotationDegrees(round * 360));
        // One buffer at a time: asking for the next ends the last.
        VertexConsumer solid = buffers.getBuffer(Solids.SOLID);
        pose.pushPose();
        pose.translate(0, -0.2, 0);
        Solids.draw(pale, pose, solid, 0xFFE4E9F0, light);
        Solids.draw(dark, pose, solid, 0xFF77808F, light);
        VertexConsumer glow = buffers.getBuffer(Solids.GLOW);
        pose.translate(0, 0.775, 0);
        Solids.shine(point, pose, glow, 0xFFFF4B3A, 0.45f);
        pose.popPose();
        pose.translate(0, -0.6, 0);
        // Not level, so that its turning shows as well.
        pose.mulPose(Axis.XP.rotationDegrees(14));
        Solids.shine(rim, pose, glow, 0xFFF2F6FF, 0);
    }
}
