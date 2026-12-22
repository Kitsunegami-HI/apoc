package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.relic.Shown;
import dev.apoc.fx.client.view.Heat;
import dev.apoc.fx.client.view.Views;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Vector3f;

/**
 * Who gives off heat as a lamp does light ({@link Shown#beacon}), as whoever looks through goggles sees them: in a halo of
 * light that is not there for the bare eye. A thermal imager shows them as hot as fire, which apoc-fx draws ({@link Heat#hot}).
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
final class Beacons {
    private static final int ROUND = 20;

    private Beacons() {}

    static void setup() {
        Heat.hot(Shown::beacon);
    }

    /** What sees the light of heat: goggles, and the game's own night vision. */
    private static boolean seen() {
        Minecraft mc = Minecraft.getInstance();
        return !Views.thermal() && (Views.goggles() || mc.player != null && mc.player.hasEffect(MobEffects.NIGHT_VISION));
    }

    @SubscribeEvent
    static void drawn(RenderLivingEvent.Post<?, ?> event) {
        if (!Shown.beacon(event.getEntity()) || !seen()) return;
        PoseStack pose = event.getPoseStack();
        // Upside down it is their picture on a screen, not they.
        if (pose.last().pose().determinant3x3() < 0) return;
        float high = event.getEntity().getBbHeight();
        pose.pushPose();
        pose.translate(0, high * 0.55, 0);
        // Towards the eye by as much as gets it out of the body, or half of it would be in there.
        Vector3f nearer = pose.last().pose().getTranslation(new Vector3f()).normalize(-0.6f);
        pose.translate(nearer.x, nearer.y, nearer.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        VertexConsumer into = event.getMultiBufferSource().getBuffer(RenderType.lightning());
        disc(pose.last(), into, high * 1.15f, high * 1.15f, 0x70);
        disc(pose.last(), into, high * 0.42f, high * 0.62f, 0xE0);
        pose.popPose();
    }

    /** Light that goes from {@code alpha} at the middle to nothing at the edge, in two steps: more of it near the middle. */
    private static void disc(PoseStack.Pose pose, VertexConsumer into, float wide, float high, int alpha) {
        for (int i = 0; i < ROUND; i++) {
            float a = Mth.TWO_PI * i / ROUND, b = Mth.TWO_PI * (i + 1) / ROUND, half = 0.45f;
            int mid = alpha * 2 / 5;
            corner(pose, into, 0, 0, alpha);
            corner(pose, into, 0, 0, alpha);
            corner(pose, into, Mth.cos(a) * wide * half, Mth.sin(a) * high * half, mid);
            corner(pose, into, Mth.cos(b) * wide * half, Mth.sin(b) * high * half, mid);
            corner(pose, into, Mth.cos(b) * wide * half, Mth.sin(b) * high * half, mid);
            corner(pose, into, Mth.cos(a) * wide * half, Mth.sin(a) * high * half, mid);
            corner(pose, into, Mth.cos(a) * wide, Mth.sin(a) * high, 0);
            corner(pose, into, Mth.cos(b) * wide, Mth.sin(b) * high, 0);
        }
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer into, float x, float y, int alpha) {
        into.addVertex(pose, x, y, 0).setColor(235, 255, 235, alpha);
    }
}
