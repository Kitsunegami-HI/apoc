package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.battery.ShipFeed;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.block.BridgeStation;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** The three slanted faces share a single coordinate system. North-facing consoles rise six units in eight and a half. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class WatchInstruments {
    private static final int MINT = 0xff84f8ec, PALE = 0xffd1fffb, GOLD = 0xfff1bc68;
    static @Nullable ShipFeed.Readings data;

    private WatchInstruments() {}

    public static void receive(ShipFeed.Readings readings) {
        data = readings;
    }

    @SubscribeEvent
    static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        data = null;
    }

    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(dev.apoc.ark.battery.Machinery.SEAT.get(), NoopRenderer<WatchSeat>::new);
    }

    static void draw(BridgeStation.Projector center, PoseStack pose, MultiBufferSource buffers) {
        if (data == null || ArkSights.place().filter(p -> p.dimension().equals(center.getLevel().dimension())).isEmpty()) return;
        pose.pushPose();
        pose.translate(.5, .5, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-center.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot()));
        pose.translate(0, .327, -.006);
        pose.mulPose(Axis.XP.rotationDegrees(-54.7824f));
        pose.scale(1 / 96f, -1 / 96f, 1 / 96f);
        caption(pose, buffers, "speed", -96);
        line(pose, buffers, String.format(Locale.ROOT, "%.1f", data.speed()), -96, -1, PALE, 1.45f);
        line(pose, buffers, "m/s", -96, 13, MINT, .87f);
        caption(pose, buffers, "fuel", 0);
        line(pose, buffers, Integer.toString(data.fuel()), 0, -2, GOLD, 1.5f);
        line(pose, buffers, Component.translatable(data.flying() ? "apoc_ark.watch.flying" : "apoc_ark.watch.moored").getString(), 0, 14, MINT, .8f);
        module(pose, buffers, "engine", data.engine(), -14);
        module(pose, buffers, "bay", data.bay(), 0);
        module(pose, buffers, "medical", data.infirmary(), 14);
        var out = buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucentEmissive(
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/misc/white.png"), false));
        float cruise = Math.max(1, (float) ArkConfig.voyage().speed());
        gauge(pose.last(), out, -125, 6, Math.round(100 * data.speed() / cruise), MINT);
        gauge(pose.last(), out, 67, -9, data.engine(), severity(data.engine()));
        gauge(pose.last(), out, 67, 5, data.bay(), severity(data.bay()));
        gauge(pose.last(), out, 67, 19, data.infirmary(), severity(data.infirmary()));
        pose.popPose();
    }

    private static void gauge(PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer out, int x, int y, int value, int tint) {
        int count = Math.clamp(Math.round(value / 5f), 0, 20);
        for (int i = 0; i < 20; i++) {
            int c = i < count ? tint : 0xff264c52;
            float l = x + i * 3;
            pixel(out, pose, l, y, c);
            pixel(out, pose, l, y + 1.15f, c);
            pixel(out, pose, l + 2.45f, y + 1.15f, c);
            pixel(out, pose, l + 2.45f, y, c);
        }
    }

    private static void pixel(com.mojang.blaze3d.vertex.VertexConsumer out, PoseStack.Pose pose, float x, float y, int c) {
        out.addVertex(pose, x, y, .1f).setColor(c).setUv(.5f, .5f)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }

    private static int severity(int hp) {
        return hp < ArkConfig.modules().disabledBelow() ? 0xffff7670 : hp < ArkConfig.modules().damagedBelow() ? GOLD : MINT;
    }

    private static void module(PoseStack pose, MultiBufferSource buffers, String key, int hp, int y) {
        int tint = severity(hp);
        line(pose, buffers, Component.translatable("apoc_ark.watch." + key).getString(), 79, y, PALE, .84f);
        line(pose, buffers, hp + "%", 114, y, tint, .95f);
    }

    private static void caption(PoseStack pose, MultiBufferSource buffers, String key, int x) {
        line(pose, buffers, Component.translatable("apoc_ark.watch." + key).getString(), x, -16, MINT, .9f);
    }

    private static void line(PoseStack pose, MultiBufferSource buffers, String text, int x, int y, int colour, float size) {
        Font font = Minecraft.getInstance().font;
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(size, size, size);
        font.drawInBatch(text, -font.width(text) * .5f, -4, colour, false, pose.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
