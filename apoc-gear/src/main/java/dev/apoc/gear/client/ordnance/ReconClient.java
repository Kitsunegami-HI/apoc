package dev.apoc.gear.client.ordnance;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.view.Heat;
import dev.apoc.fx.client.view.Views;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.OptiwandItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnancePackets;
import dev.apoc.gear.ordnance.RangefinderItem;
import dev.apoc.gear.ordnance.ReconSensors;
import dev.apoc.gear.ordnance.TacticalBinocularsItem;
import dev.apoc.lib.service.MountQuery;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * Client zoom, under-door camera feed, thermal view switching, spot markers, acoustic vector dial, and tactical
 * electro-optical HUD overlays for Batch 2 & 3 recon gadgets.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class ReconClient {
    private static final ResourceLocation THERMAL_VIEW = ApocGear.id("thermal_monocular");
    private static final ResourceLocation OPTICS_ON_COMPONENT = ResourceLocation.fromNamespaceAndPath("apoc_optics", "on");
    private static final int MAX_PINGS = 6;
    private static final int PING_LIFETIME_TICKS = 80;
    private static final int ALERT_LIFETIME_TICKS = 120;
    private static final int SPOT_LIFETIME_TICKS = 160;

    private record AcousticPing(float x, float y, float z, float loudness, String kind, int expiresTick) {}
    private record SensorAlert(int kind, BlockPos pos, int count, float targetX, float targetZ, int expiresTick) {}
    private record SpotMarker(Vec3 pos, int expiresTick) {}

    private static boolean peeking;
    private static boolean thermalActive;
    private static boolean wasUsingBinoculars;
    private static float lastSteerYaw;
    private static int clientTicks;
    private static final Deque<AcousticPing> PINGS = new ArrayDeque<>();
    private static @Nullable SensorAlert activeAlert;
    private static @Nullable SpotMarker spotMarker;

    private ReconClient() {}

    public static boolean isPeeking() {
        return peeking;
    }

    public static void onAcousticPing(OrdnancePackets.AcousticPingPayload payload) {
        Minecraft.getInstance().execute(() -> {
            while (PINGS.size() >= MAX_PINGS) PINGS.removeFirst();
            PINGS.addLast(new AcousticPing(
                    payload.x(), payload.y(), payload.z(), payload.loudness(), payload.kind(),
                    clientTicks + PING_LIFETIME_TICKS));
        });
    }

    public static void onSensorAlert(OrdnancePackets.SensorAlertPayload payload) {
        Minecraft.getInstance().execute(() -> activeAlert = new SensorAlert(
                payload.kind(), payload.pos(), payload.count(), payload.targetX(), payload.targetZ(),
                clientTicks + ALERT_LIFETIME_TICKS));
    }

    public static void seedPreviewPing(float x, float y, float z, float loudness, String kind) {
        while (PINGS.size() >= MAX_PINGS) PINGS.removeFirst();
        PINGS.addLast(new AcousticPing(x, y, z, loudness, kind, clientTicks + 400));
    }

    public static void seedPreviewAlert(int kind, BlockPos pos, int count, float targetX, float targetZ) {
        activeAlert = new SensorAlert(kind, pos, count, targetX, targetZ, clientTicks + 400);
    }

    public static void clearTelemetry() {
        PINGS.clear();
        activeAlert = null;
        spotMarker = null;
    }

    @SubscribeEvent
    static void computeFov(ComputeFovModifierEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isUsingItem()) return;
        ItemStack use = player.getUseItem();
        if (use.is(Ordnance.RANGEFINDER.get())) {
            event.setNewFovModifier(0.22F);
        } else if (use.is(Ordnance.THERMAL_MONOCULAR.get())) {
            event.setNewFovModifier(0.42F);
        } else if (use.is(Ordnance.TACTICAL_BINOCULARS.get())) {
            event.setNewFovModifier(TacticalBinocularsItem.isHighZoom(use) ? 0.14F : 0.26F);
        }
    }

    @SubscribeEvent
    static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isUsingItem()) return;
        ItemStack use = player.getUseItem();
        if (use.is(Ordnance.RANGEFINDER.get())
                || use.is(Ordnance.THERMAL_MONOCULAR.get())
                || use.is(Ordnance.TACTICAL_BINOCULARS.get())
                || (peeking && use.is(Ordnance.OPTIWAND.get()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        clientTicks++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            stopPeek();
            releaseThermalView(null);
            wasUsingBinoculars = false;
            return;
        }
        PINGS.removeIf(p -> p.expiresTick() <= clientTicks);
        if (activeAlert != null && activeAlert.expiresTick() <= clientTicks) activeAlert = null;
        if (spotMarker != null && spotMarker.expiresTick() <= clientTicks) spotMarker = null;

        boolean usingThermal = player.isUsingItem() && player.getUseItem().is(Ordnance.THERMAL_MONOCULAR.get());
        if (usingThermal && !thermalActive) {
            Views.show(THERMAL_VIEW);
            thermalActive = true;
        } else if (!usingThermal && thermalActive) {
            releaseThermalView(player);
        }

        boolean usingBino = player.isUsingItem() && player.getUseItem().is(Ordnance.TACTICAL_BINOCULARS.get());
        if (usingBino && mc.options.keyAttack.isDown()) {
            dropSpotMarker(mc, player);
        } else if (wasUsingBinoculars && !usingBino && player.isShiftKeyDown()) {
            dropSpotMarker(mc, player);
        }
        wasUsingBinoculars = usingBino;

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

    private static void dropSpotMarker(Minecraft mc, LocalPlayer player) {
        if (mc.level == null) return;
        RangefinderItem.Reading r = RangefinderItem.measure(mc.level, player, 1.0F);
        if (!r.hit()) return;
        Vec3 pos = player.getEyePosition(1.0F).add(player.getViewVector(1.0F).normalize().scale(r.distance()));
        spotMarker = new SpotMarker(pos, clientTicks + SPOT_LIFETIME_TICKS);
    }

    @SuppressWarnings("unchecked")
    private static void releaseThermalView(@Nullable LocalPlayer player) {
        if (!thermalActive) return;
        thermalActive = false;
        ResourceLocation restore = player == null ? null : detectActiveOpticsView(player);
        if (restore != null) Views.show(restore);
        else Views.hide();
    }

    @SuppressWarnings("unchecked")
    private static @Nullable ResourceLocation detectActiveOpticsView(LocalPlayer player) {
        DataComponentType<?> raw = BuiltInRegistries.DATA_COMPONENT_TYPE.get(OPTICS_ON_COMPONENT);
        if (raw == null) return null;
        DataComponentType<Boolean> onComp = (DataComponentType<Boolean>) raw;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
        for (EquipmentSlot slot : slots) {
            ItemStack worn = player.getItemBySlot(slot);
            if (worn.isEmpty()) continue;
            ItemStack mounted = MountQuery.get().mounted(worn);
            ItemStack candidate = !mounted.isEmpty() ? mounted : worn;
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(candidate.getItem());
            if ("apoc_optics".equals(key.getNamespace()) && Boolean.TRUE.equals(candidate.get(onComp))) {
                return ResourceLocation.fromNamespaceAndPath("apoc_fx", key.getPath());
            }
        }
        return null;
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
        } else if (player.isUsingItem() && player.getUseItem().is(Ordnance.THERMAL_MONOCULAR.get())) {
            drawThermalHud(gfx, mc, player, pt);
        } else if (player.isUsingItem() && player.getUseItem().is(Ordnance.TACTICAL_BINOCULARS.get())) {
            drawBinocularsHud(gfx, mc, player, player.getUseItem(), pt);
        } else if (peeking) {
            drawOptiwandHud(gfx, mc);
        }

        if (spotMarker != null) {
            drawSpotMarkerHud(gfx, mc, player, spotMarker);
        }
        boolean holdingDetector = player.getMainHandItem().is(Ordnance.SHOT_DETECTOR.get())
                || player.getOffhandItem().is(Ordnance.SHOT_DETECTOR.get());
        if (holdingDetector || ReconSensors.carriesShotDetector(player)) {
            drawShotDetectorHud(gfx, mc, player, holdingDetector);
        }
        if (activeAlert != null) {
            drawSensorAlertHud(gfx, mc, player, activeAlert);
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

    private static void drawThermalHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, float pt) {
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        int reticle = 0xD8E8F4FF;

        // FLIR white-hot crosshair & framing corners
        gfx.fill(cx - 26, cy, cx - 6, cy + 1, reticle);
        gfx.fill(cx + 7, cy, cx + 27, cy + 1, reticle);
        gfx.fill(cx, cy - 22, cx + 1, cy - 6, reticle);
        gfx.fill(cx, cy + 7, cx + 1, cy + 23, reticle);
        gfx.renderOutline(cx - 72, cy - 52, 144, 104, 0x55DCEBFF);

        float yaw = Mth.wrapDegrees(player.getYRot());
        int az = Math.floorMod(Math.round(yaw + 180.0F), 360);
        Font font = mc.font;
        String header = Component.translatable("apoc_gear.hud.thermal.header",
                String.format(Locale.ROOT, "%03d", az), compassLabel(az)).getString();
        int boxW = Math.max(128, font.width(header) + 14);
        gfx.fill(cx - boxW / 2, 18, cx + boxW / 2, 32, 0x88081018);
        gfx.drawCenteredString(font, header, cx, 21, 0xFFEAF4FF);

        // Hot-target lock bracket on nearest warm LivingEntity in sight near crosshair within 64m
        Vec3 from = player.getEyePosition(pt);
        Vec3 look = player.getViewVector(pt).normalize();
        Vec3 end = from.add(look.scale(64.0));
        Entity locked = null;
        double bestDist = 64.0;
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class,
                new AABB(from, end).inflate(2.5), ent -> ent != player && ent.isAlive() && !ent.isSpectator()
                        && !ent.isInvisible() && !ent.getType().is(Heat.COLD))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(from);
            double d = to.length();
            if (d < 0.5 || d > bestDist) continue;
            if (to.normalize().dot(look) > 0.965 && player.hasLineOfSight(e)) {
                bestDist = d;
                locked = e;
            }
        }
        if (locked != null) {
            gfx.renderOutline(cx - 16, cy - 16, 32, 32, 0xE8FFCC66);
            String lockTxt = Component.translatable("apoc_gear.hud.thermal.lock",
                    String.format(Locale.ROOT, "%.1f", bestDist)).getString();
            gfx.drawCenteredString(font, lockTxt, cx, cy + 28, 0xFFFFD878);
        }
    }

    private static void drawBinocularsHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, ItemStack stack, float pt) {
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        int radius = Math.round(h * 0.41F);
        int offsetX = Math.round(radius * 0.58F);
        int mask = 0xEE040607;

        // Dual overlapping circular binocular mask drawn row-by-row for crisp edges
        // (in one batch: on its own each fill is a draw call, some thousand a frame)
        gfx.drawManaged(() -> {
            for (int y = 0; y < h; y++) {
                float dy = y - cy;
                float dySq = dy * dy;
                float rSq = radius * radius;
                if (dySq >= rSq) {
                    gfx.fill(0, y, w, y + 1, mask);
                } else {
                    int half = Math.round(Mth.sqrt(rSq - dySq));
                    int leftEdge = Math.max(0, cx - offsetX - half);
                    int rightEdge = Math.min(w, cx + offsetX + half);
                    if (leftEdge > 0) gfx.fill(0, y, leftEdge, y + 1, mask);
                    if (rightEdge < w) gfx.fill(rightEdge, y, w, y + 1, mask);
                }
            }
        });

        // Mil-radian horizontal/vertical stadia crosshair
        int reticle = 0xD0162218;
        int bright = 0xD87AFF98;
        gfx.fill(cx - 90, cy, cx + 91, cy + 1, reticle);
        gfx.fill(cx, cy - 55, cx + 1, cy + 56, reticle);
        for (int m = -80; m <= 80; m += 10) {
            int tickH = m % 20 == 0 ? 5 : 3;
            gfx.fill(cx + m, cy - tickH, cx + m + 1, cy + tickH + 1, bright);
        }
        for (int m = -40; m <= 40; m += 10) {
            int tickW = m % 20 == 0 ? 5 : 3;
            gfx.fill(cx - tickW, cy + m, cx + tickW + 1, cy + m + 1, bright);
        }

        // 1.8m human-height stadia rangefinder curve in lower right quadrant
        int stX = cx + 42;
        int stBaseY = cy + 48;
        gfx.fill(stX, stBaseY, stX + 52, stBaseY + 1, bright);
        int[] marks = {10, 22, 34, 46};
        int[] heights = {28, 18, 12, 8};
        String[] labels = {"2", "4", "6", "8"};
        Font font = mc.font;
        for (int i = 0; i < marks.length; i++) {
            gfx.fill(stX + marks[i], stBaseY - heights[i], stX + marks[i] + 4, stBaseY - heights[i] + 1, bright);
            gfx.drawString(font, labels[i], stX + marks[i], stBaseY + 2, 0xFF8CFFAA, false);
        }

        // Compass azimuth tape + 4X / 8X label
        float yaw = Mth.wrapDegrees(player.getYRot());
        int az = Math.floorMod(Math.round(yaw + 180.0F), 360);
        boolean high = TacticalBinocularsItem.isHighZoom(stack);
        String top = String.format(Locale.ROOT, "%03d° %s  |  %s", az, compassLabel(az), high ? "8X" : "4X");
        gfx.fill(cx - 56, cy - radius + 12, cx + 56, cy - radius + 26, 0x99060E09);
        gfx.drawCenteredString(font, top, cx, cy - radius + 15, 0xFFA6FFC0);

        RangefinderItem.Reading r = RangefinderItem.measure(mc.level, player, pt);
        if (r.hit()) {
            String dist = String.format(Locale.ROOT, "%.0fm", r.distance());
            gfx.drawCenteredString(font, dist, cx, cy + 44, 0xFFB8FFD0);
        }
    }

    private static void drawSpotMarkerHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, SpotMarker spot) {
        Vec3 delta = spot.pos().subtract(player.getEyePosition());
        double dist = delta.length();
        float targetYaw = (float) (Mth.atan2(-delta.x, delta.z) * Mth.RAD_TO_DEG);
        float rel = Mth.wrapDegrees(targetYaw - player.getYRot());
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int x = Mth.clamp(w / 2 + Math.round(rel * 3.0F), 24, w - 24);
        int y = Math.max(42, h / 2 - 44);
        gfx.fill(x - 3, y - 3, x + 3, y + 3, 0xEEFFC845);
        gfx.drawCenteredString(mc.font, String.format(Locale.ROOT, "◆ %.0fm", dist), x, y + 6, 0xFFFFD86A);
    }

    private static void drawShotDetectorHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, boolean fullDial) {
        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        Font font = mc.font;

        if (fullDial) {
            int r = 46;
            int dialCx = w - 64;
            int dialCy = h - 112;
            gfx.fill(dialCx - r - 6, dialCy - r - 6, dialCx + r + 6, dialCy + r + 6, 0x99061014);
            gfx.renderOutline(dialCx - r - 6, dialCy - r - 6, (r + 6) * 2, (r + 6) * 2, 0xAA3FE096);
            gfx.fill(dialCx - r, dialCy, dialCx + r + 1, dialCy + 1, 0x443FE096);
            gfx.fill(dialCx, dialCy - r, dialCx + 1, dialCy + r + 1, 0x443FE096);
            gfx.fill(dialCx - 2, dialCy - 2, dialCx + 2, dialCy + 2, 0xFF66FFB0);
            gfx.drawCenteredString(font, Component.translatable("apoc_gear.hud.shot_detector.dial"), dialCx, dialCy - r - 16, 0xFF72FFBA);

            for (AcousticPing ping : PINGS) {
                float dx = ping.x() - (float) player.getX();
                float dz = ping.z() - (float) player.getZ();
                double dist = Math.hypot(dx, dz);
                float pingYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
                float relRad = Mth.wrapDegrees(pingYaw - player.getYRot()) * Mth.DEG_TO_RAD;
                float normDist = (float) Mth.clamp(dist / 100.0, 0.18, 0.92);
                int px = dialCx + Math.round(Mth.sin(relRad) * r * normDist);
                int py = dialCy - Math.round(Mth.cos(relRad) * r * normDist);
                int color = ping.loudness() >= 68.0F ? 0xFFFF5544 : 0xFFFFC845;
                gfx.fill(px - 3, py - 3, px + 3, py + 3, color);
            }
        }

        if (PINGS.isEmpty()) return;
        AcousticPing latest = PINGS.getLast();
        double dx = latest.x() - player.getX();
        double dz = latest.z() - player.getZ();
        double dist = Math.hypot(dx, dz);
        float pingYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        int az = Math.floorMod(Math.round(pingYaw + 180.0F), 360);
        float relRad = Mth.wrapDegrees(pingYaw - player.getYRot()) * Mth.DEG_TO_RAD;
        int alpha = Math.min(255, Math.max(40, (latest.expiresTick() - clientTicks) * 4));
        int arcColor = (alpha << 24) | (latest.loudness() >= 68.0F ? 0xFF4A3D : 0xFFC845);

        int pipX = cx + Math.round(Mth.sin(relRad) * 34.0F);
        int pipY = cy - Math.round(Mth.cos(relRad) * 34.0F);
        gfx.fill(pipX - 3, pipY - 3, pipX + 3, pipY + 3, arcColor);

        Component tag = Component.translatable(latest.loudness() >= 68.0F ? "apoc_gear.hud.shot_detector.blast" : "apoc_gear.hud.shot_detector.shot");
        String text = Component.translatable("apoc_gear.hud.shot_detector",
                tag, String.format(Locale.ROOT, "%03d", az), compassLabel(az), String.format(Locale.ROOT, "%.0f", dist)).getString();
        int bw = Math.max(120, font.width(text) + 12);
        int by = h - 60;
        gfx.fill(cx - bw / 2, by, cx + bw / 2, by + 14, 0xA0081114);
        gfx.renderOutline(cx - bw / 2, by, bw, 14, 0xAAFF7A44);
        gfx.drawCenteredString(font, text, cx, by + 3, 0xFFFFD6A0);
    }

    private static void drawSensorAlertHud(GuiGraphics gfx, Minecraft mc, LocalPlayer player, SensorAlert alert) {
        double dx = alert.targetX() - player.getX();
        double dz = alert.targetZ() - player.getZ();
        double dist = Math.hypot(dx, dz);
        float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        int az = Math.floorMod(Math.round(yaw + 180.0F), 360);
        String key = alert.kind() == OrdnancePackets.SensorAlertPayload.KIND_LASER_ALARM
                ? "apoc_gear.hud.alert.laser"
                : "apoc_gear.hud.alert.seismic";
        String msg = Component.translatable(key,
                alert.count(), String.format(Locale.ROOT, "%03d", az), compassLabel(az), String.format(Locale.ROOT, "%.0f", dist)).getString();
        Font font = mc.font;
        int bw = font.width(msg) + 14;
        int bx = gfx.guiWidth() - bw - 10;
        int by = 12;
        int border = alert.kind() == OrdnancePackets.SensorAlertPayload.KIND_LASER_ALARM ? 0xDDFF4848 : 0xDDFFBF47;
        gfx.fill(bx, by, bx + bw, by + 16, 0xB80E0C0C);
        gfx.renderOutline(bx, by, bw, 16, border);
        gfx.drawString(font, msg, bx + 7, by + 4, 0xFFFFE6D0, false);
    }

    private static String compassLabel(int az) {
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return dirs[Math.floorMod((az + 22) / 45, 8)];
    }
}
