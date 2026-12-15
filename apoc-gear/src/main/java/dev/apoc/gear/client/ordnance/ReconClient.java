package dev.apoc.gear.client.ordnance;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.client.FxClient;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.OptiwandItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.RangefinderItem;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * Client zoom, under-door camera feed, and tactical electro-optical HUD overlays for the {@link RangefinderItem} and
 * {@link OptiwandItem}.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class ReconClient {
    private static boolean peeking;
    private static float lastSteerYaw;

    private ReconClient() {}

    public static boolean isPeeking() {
        return peeking;
    }

    @SubscribeEvent
    static void computeFov(ComputeFovModifierEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player != null && player.isUsingItem() && player.getUseItem().is(Ordnance.RANGEFINDER.get())) {
            event.setNewFovModifier(0.22F);
        }
    }

    @SubscribeEvent
    static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isUsingItem()) return;
        if (player.getUseItem().is(Ordnance.RANGEFINDER.get())
                || (peeking && player.getUseItem().is(Ordnance.OPTIWAND.get()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            stopPeek();
            return;
        }
        boolean holdingOptiwand = player.isUsingItem() && player.getUseItem().is(Ordnance.OPTIWAND.get());
        if (holdingOptiwand && player.getTicksUsingItem() >= OptiwandItem.DEPLOY_TICKS) {
            BlockPos door = OptiwandItem.findTargetDoor(mc.level, player, OptiwandItem.PROBE_REACH + 0.35);
            OptiwandItem.ProbeView view = door == null ? null : OptiwandItem.computeProbeView(mc.level, player, door);
            if (view != null) {
                FxClient.play(CameraShot.of(CameraPoint.world(view.cameraPos()), CameraPoint.world(view.lookAt()))
                        .timing(0, 20, 6)
                        .keepControl()
                        .keepHud());
                peeking = true;
                lastSteerYaw = view.steerYawDeg();
                return;
            }
        }
        stopPeek();
    }

    public static void stopPeek() {
        if (!peeking) return;
        peeking = false;
        lastSteerYaw = 0.0F;
        FxClient.stopShot();
    }

    public static void renderHud(GuiGraphics gfx, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui) return;
        float pt = deltaTracker.getGameTimeDeltaPartialTick(false);
        if (player.isUsingItem() && player.getUseItem().is(Ordnance.RANGEFINDER.get())) {
            drawRangefinderHud(gfx, mc, player, pt);
        } else if (peeking) {
            drawOptiwandHud(gfx, mc);
        }
    }

    private static void drawRangefinderHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, float pt) {
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        int margin = Math.max(24, Math.min(w, h) / 14);
        int bg = 0xAA04080A;

        // Scope vignette bezel framing rectangular optic window
        gfx.fill(0, 0, w, margin, bg);
        gfx.fill(0, h - margin, w, h, bg);
        gfx.fill(0, margin, margin * 2, h - margin, bg);
        gfx.fill(w - margin * 2, margin, w, h - margin, bg);

        int reticle = 0xD85CFF86;
        int dim = 0x993CC462;
        // Thin etched crosshairs + mil-dot stadia marks
        gfx.fill(cx - 56, cy, cx - 8, cy + 1, dim);
        gfx.fill(cx + 9, cy, cx + 57, cy + 1, dim);
        gfx.fill(cx, cy - 42, cx + 1, cy - 8, dim);
        gfx.fill(cx, cy + 9, cx + 1, cy + 43, dim);
        for (int s = 18; s <= 48; s += 15) {
            gfx.fill(cx - s, cy - 2, cx - s + 1, cy + 3, reticle);
            gfx.fill(cx + s, cy - 2, cx + s + 1, cy + 3, reticle);
            gfx.fill(cx - 2, cy - s, cx + 3, cy - s + 1, reticle);
            gfx.fill(cx - 2, cy + s, cx + 3, cy + s + 1, reticle);
        }
        gfx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFF4646);

        RangefinderItem.Reading r = RangefinderItem.measure(mc.level, player, pt);
        Font font = mc.font;
        String distText = r.hit()
                ? Component.translatable("apoc_gear.hud.rangefinder.dist", String.format(Locale.ROOT, "%.1f", r.distance())).getString()
                : Component.translatable("apoc_gear.hud.rangefinder.oob").getString();
        float yaw = Mth.wrapDegrees(player.getYRot());
        int az = Math.floorMod(Math.round(yaw + 180.0F), 360);
        int el = Math.round(-player.getXRot());
        String compass = compassLabel(az);
        String bearingText = Component.translatable("apoc_gear.hud.rangefinder.bearing",
                String.format(Locale.ROOT, "%03d", az),
                compass,
                String.format(Locale.ROOT, "%+03d", el)).getString();

        int boxW = 148;
        int boxX = cx - boxW / 2;
        int boxY = margin + 8;
        gfx.fill(boxX, boxY, boxX + boxW, boxY + 26, 0x9007120B);
        gfx.renderOutline(boxX, boxY, boxW, 26, 0xB048E874);
        gfx.drawCenteredString(font, distText, cx, boxY + 4, 0xFF72FF94);
        gfx.drawCenteredString(font, bearingText, cx, boxY + 15, 0xFFB8F2C6);

        if (r.targetName() != null) {
            String lockText = Component.translatable("apoc_gear.hud.rangefinder.lock", r.targetName()).getString();
            int lockY = cy + 52;
            gfx.drawCenteredString(font, lockText, cx, lockY, 0xFFFFC857);
            gfx.renderOutline(cx - 12, cy - 12, 24, 24, 0xD0FFC857);
        }
    }

    private static void drawOptiwandHud(GuiGraphics gfx, Minecraft mc) {
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int bezel = 14;
        // Subtle green phosphor tint + LCD bezel + scanlines
        gfx.fill(0, 0, w, h, 0x1826FF66);
        for (int y = bezel; y < h - bezel; y += 6) {
            gfx.fill(bezel, y, w - bezel, y + 1, 0x14081A0E);
        }
        gfx.fill(0, 0, w, bezel, 0xD0060B08);
        gfx.fill(0, h - bezel, w, h, 0xD0060B08);
        gfx.fill(0, bezel, bezel, h - bezel, 0xD0060B08);
        gfx.fill(w - bezel, bezel, w, h - bezel, 0xD0060B08);
        gfx.renderOutline(bezel, bezel, w - bezel * 2, h - bezel * 2, 0xCC4FE878);

        int cx = w / 2;
        int cy = h / 2;
        gfx.fill(cx - 14, cy, cx + 15, cy + 1, 0x9970FF98);
        gfx.fill(cx, cy - 10, cx + 1, cy + 11, 0x9970FF98);

        Font font = mc.font;
        String header = Component.translatable("apoc_gear.hud.optiwand.feed",
                String.format(Locale.ROOT, "%+.0f", lastSteerYaw)).getString();
        gfx.fill(bezel + 8, bezel + 6, bezel + 18 + font.width(header), bezel + 20, 0xA008160C);
        gfx.drawString(font, header, bezel + 13, bezel + 9, 0xFF7BFF9E, false);
    }

    private static String compassLabel(int az) {
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return dirs[Math.floorMod((az + 22) / 45, 8)];
    }
}
