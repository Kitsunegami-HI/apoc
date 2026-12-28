package dev.apoc.ark.client;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.MainBattery;
import dev.apoc.ark.battery.ShipFeed;
import dev.apoc.ark.battery.SurfaceCamera;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.landing.LandingArea;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Remote sight. The gunner's vanilla mouse look controls the camera, and normal sneak still dismounts. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class GunSight {
    private static final int AQUA = 0xff8bf6e4, GOLD = 0xffffc36b, WHITE = 0xfff0f4e8;
    private static @Nullable WatchSeat station;
    private static @Nullable GunneryView view;
    private static @Nullable ShipFeed.Returns returns;
    private static @Nullable ShipFeed.Round round;
    private static @Nullable ShipFeed.Fire displayed;
    private static long received;
    private static boolean enabled;

    private GunSight() {}

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ApocArk.id("gun_sight"), GunSight::draw);
    }

    public static void receive(ShipFeed.Returns data) {
        returns = data;
    }

    public static void receive(SurfaceCamera.Column data) {
        if (view != null) view.camera.accept(data);
    }

    public static void receive(SurfaceCamera.Motion data) {
        if (view != null) view.camera.accept(data);
    }

    private static void clearView() {
        if (view != null) view.camera.close();
        displayed = null;
        view = null;
    }

    public static void round(ShipFeed.Round shot) {
        var mc = Minecraft.getInstance();
        boolean mine = mc.level != null && !mc.level.dimension().equals(shot.surface()) && station != null
                && station.blockPosition().equals(shot.mount());
        BatteryEffects.receive(shot, mine && enabled);
        if (!mine) return;
        received = shot.time();
        round = shot;
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        station = null;
        returns = null;
        clearView();
        round = null;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        WatchSeat seat = mc.player != null && mc.player.getVehicle() instanceof WatchSeat s && s.gun() ? s : null;
        if (seat != station) {
            station = seat;
            enabled = seat != null;
            clearView();
            round = null;
            if (seat == null) returns = null;
        }
        if (seat == null || mc.isPaused()) return;
        if (mc.screen != null) {
            if (view != null) view.camera.close();
            displayed = null;
            return;
        }
        if (WatchInstruments.data != null && WatchInstruments.data.flying()) {
            clearView();
            returns = null;
            return;
        }
        if (returns == null) return;
        LandingArea area = returns.area();
        if (view == null || !view.area.equals(area)) {
            clearView();
            view = new GunneryView(area, seat.blockPosition());
        }
        if (!enabled) return;
        var o = mc.options;
        int right = (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0);
        int front = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        view.move(right, front, mc.player.getYRot(), o.keySprint.isDown());
        view.aim(mc.player.getYRot(), mc.player.getXRot(), mc.level.getGameTime());
        view.camera.update(view, o.keySprint.isDown() && (right != 0 || front != 0));
    }

    private static boolean seated() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && station != null && mc.player.getVehicle() == station && mc.screen == null;
    }

    @SubscribeEvent
    static void mouse(InputEvent.MouseButton.Pre event) {
        if (!seated() || event.getAction() != GLFW.GLFW_PRESS) return;
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            toggle();
            event.setCanceled(true);
        } else if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && enabled) {
            fire();
            event.setCanceled(true);
        }
    }

    public static void toggle() {
        if (seated()) {
            enabled = !enabled;
            displayed = null;
            if (!enabled && view != null) view.camera.close();
        }
    }

    public static boolean live() {
        return seated() && enabled && view != null && view.camera.live;
    }

    public static void magnify(double scroll) {
        if (seated() && enabled && view != null) view.zoom(scroll);
    }

    public static void fire() {
        // Input can arrive between a tick moving the camera and the next frame. Fire at the column actually shown.
        if (seated() && enabled && displayed != null) PacketDistributor.sendToServer(displayed);
    }

    @SubscribeEvent
    static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (!seated() || !(event.isAttack() || event.isUseItem())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    static void zoom(InputEvent.MouseScrollingEvent event) {
        if (seated() && enabled && view != null) {
            magnify(event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void hand(RenderHandEvent event) {
        if (seated()) event.setCanceled(true);
    }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        if (!seated()) return;
        var mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        if (!enabled) {
            g.drawCenteredString(mc.font, text("return"), cx, h - 47, GOLD);
            return;
        }
        g.fill(0, 0, w, h, 0xff0b1b22);
        for (int i = 0; i < w; i += 24) g.fill(i, 0, i + 1, h, 0xff132931);
        for (int i = 0; i < h; i += 24) g.fill(0, i, w, i + 1, 0xff132931);
        g.flush();
        if (view == null) {
            g.drawCenteredString(mc.font, text(WatchInstruments.data != null && WatchInstruments.data.flying() ? "sailing" : "loading"), cx, cy, GOLD);
            g.drawCenteredString(mc.font, text("controls"), cx, h - 18, WHITE);
            return;
        }
        float partial = delta.getGameTimeDeltaPartialTick(false);
        float yaw = mc.player.getViewYRot(partial), pitch = mc.player.getViewXRot(partial);
        view.aim(yaw, pitch, mc.level.getGameTime());
        // Briefly widen close views to keep the descending shell and the pressure front in shot.
        float age = (float) (mc.level.getGameTime() - received) + partial;
        float follow = round == null ? 0 : round.impact() ? 1 - smooth((age - 16) / 28) : smooth(age / 10) * (1 - smooth((age - 34) / 14));
        float retreat = Math.max(0, 29 - view.distance) * follow * mc.options.fovEffectScale().get().floatValue();
        boolean live = view.camera.prepare(view, yaw, pitch, retreat);
        view.draw(g);
        if (live || BatteryEffects.observing(view)) view.camera.draw(g, partial, view);
        displayed = view.ready ? new ShipFeed.Fire(station.blockPosition(), view.area, view.x, view.z) : null;
        g.pose().pushPose();
        g.pose().translate(0, 0, 180);
        if (returns != null && returns.area().equals(view.area)) {
            for (var contact : returns.contacts()) {
                if (live && !contact.friendly()) continue;
                BlockPos p = contact.pos();
                if (!view.contact(p.getX(), p.getY(), p.getZ())) continue;
                int x = view.pixelX(), y = view.pixelY();
                if (x < 8 || x > w - 8 || y < 26 || y > h - 28) continue;
                int tint = contact.friendly() ? AQUA : 0xffff7255;
                corners(g, x, y, 6, 3, tint);
                g.fill(x - 1, y - 1, x + 1, y + 1, tint);
            }
        }
        instruments(g, yaw, pitch);
        if (round != null && round.impact()) mark(g, (long) age);
        int elapsed = mc.level.getBlockEntity(station.blockPosition()) instanceof MachineEntity machine ? machine.elapsed() : 0;
        int tint = elapsed >= MachineEntity.CYCLE && view.ready ? AQUA : GOLD;
        corners(g, cx, cy, 19, 6, 0xff10242d);
        corners(g, cx, cy, 18, 6, tint);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, WHITE);
        g.fill(cx - 35, cy, cx - 6, cy + 1, tint);
        g.fill(cx + 7, cy, cx + 36, cy + 1, tint);
        g.fill(cx, cy - 35, cx + 1, cy - 6, tint);
        g.fill(cx, cy + 7, cx + 1, cy + 36, tint);
        g.fill(0, 0, w, 22, 0xed0b1b22);
        g.fill(0, h - 24, w, h, 0xed0b1b22);
        g.fill(0, 21, w, 22, 0xff549e9b);
        g.fill(0, h - 24, w, h - 23, 0xff549e9b);
        g.drawString(mc.font, text(live ? "live" : view.distance <= SightCamera.RANGE ? "link" : "title"), 10, 7, AQUA);
        String pos = "X " + view.x + "   Y " + (view.ready ? view.y : "—") + "   Z " + view.z;
        g.drawCenteredString(mc.font, pos, cx, 7, WHITE);
        String zoom = String.format(Locale.ROOT, "%03d°   %.1f×", Math.floorMod(Math.round(mc.player.getYRot()) + 180, 360), 102 / (view.distance + (live ? retreat : 0)));
        g.drawString(mc.font, zoom, w - mc.font.width(zoom) - 10, 7, GOLD);
        String status = !view.ready ? text("loading") : elapsed >= MachineEntity.CYCLE ? text("ready")
                : text(elapsed < 26 ? "eject" : elapsed < 78 ? "load" : "lock");
        int top = elapsed < MachineEntity.CYCLE ? h - 49 : cy + 39;
        g.fill(cx - 50, top, cx + 50, top + 17, 0xd00b1b22);
        g.drawCenteredString(mc.font, status, cx, top + 3, tint);
        g.fill(cx - 50, top + 15, cx - 50 + elapsed * 100 / MachineEntity.CYCLE, top + 17, tint);
        g.drawCenteredString(mc.font, text("controls"), cx, h - 16, WHITE);
        g.pose().popPose();
    }

    /** Compass, fall circle and a north-up overview of the whole mooring. */
    private static void instruments(GuiGraphics g, float yaw, float pitch) {
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        int course = Math.floorMod(Math.round(yaw) + 180, 360);
        int span = Math.min(130, w / 4);
        g.fill(cx - span, 23, cx + span, 45, 0x99122630);
        for (int k = -36; k <= 36; k++) {
            int bearing = Math.floorMod(course + k, 360);
            if (bearing % 5 != 0) continue;
            int at = cx + k * span / 38;
            g.fill(at, 24, at + 1, bearing % 15 == 0 ? 31 : 27, AQUA);
            if (bearing % 15 == 0) {
                String name = switch (bearing) {
                    case 0 -> "N";
                    case 90 -> "E";
                    case 180 -> "S";
                    case 270 -> "W";
                    default -> Integer.toString(bearing);
                };
                g.drawCenteredString(font, name, at, 33, bearing % 90 == 0 ? GOLD : WHITE);
            }
        }
        g.fill(cx - 1, 22, cx + 2, 32, GOLD);
        for (int k = 0; k < 96; k++) {
            double a = k * Math.PI / 48;
            if (view.offset((float) Math.cos(a) * MainBattery.POWER * 2, (float) Math.sin(a) * MainBattery.POWER * 2)) {
                int x = view.pixelX(), y = view.pixelY();
                if (y > 46 && y < h - 24) g.fill(x, y, x + 1, y + 1, 0xb2b7f9eb);
            }
        }
        if (w < 390 || h < 230) return;
        int scale = w >= 740 ? 2 : 1, size = (BridgeRelief.SIDE - 1) * scale, l = 15, t = h - 40 - size;
        g.fill(l - 4, t - 4, l + size + 4, t + size + 4, 0xdd0e202b);
        var tiles = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        var matrix = g.pose().last().pose();
        for (int z = 0; z < BridgeRelief.SIDE - 1; z++) {
            for (int x = 0; x < BridgeRelief.SIDE - 1; x++) {
                int i = z * BridgeRelief.SIDE + x;
                if (Float.isNaN(view.overview.height[i])) continue;
                int px = l + x * scale, py = t + z * scale;
                int tint = 0xff000000 | view.overview.colour[i];
                tiles.addVertex(matrix, px, py, 0).setColor(tint);
                tiles.addVertex(matrix, px, py + scale, 0).setColor(tint);
                tiles.addVertex(matrix, px + scale, py + scale, 0).setColor(tint);
                tiles.addVertex(matrix, px + scale, py, 0).setColor(tint);
            }
        }
        g.flush();
        int tx = l + Math.round(size * ((view.x - view.area.minX()) / (2f * view.area.radius())));
        int tz = t + Math.round(size * ((view.z - view.area.minZ()) / (2f * view.area.radius())));
        g.fill(l, tz, l + size, tz + 1, 0x80dffffa);
        g.fill(tx, t, tx + 1, t + size, 0x80dffffa);
        g.fill(l + size / 2 - 2, t + size / 2 - 2, l + size / 2 + 2, t + size / 2 + 2, WHITE);
        corners(g, tx, tz, 5, 4, GOLD);
        g.drawString(font, "N", l + size / 2 - 3, t - 15, WHITE);
        int distance = (int) Math.hypot(view.x - view.area.centerX(), view.z - view.area.centerZ());
        String range = distance + " m";
        g.drawString(font, range, l, t - 15, GOLD);
        int degrees = Math.clamp(Math.round(pitch), 36, 90);
        int y = cy + (degrees - 63) * 2;
        g.fill(w - 27, cy - 60, w - 26, cy + 60, 0x99a6d8d6);
        for (int i = -6; i <= 6; i++) g.fill(w - (i % 3 == 0 ? 36 : 31), cy + i * 10, w - 27, cy + i * 10 + 1, WHITE);
        g.fill(w - 59, y - 7, w - 17, y + 7, 0xd10b1b22);
        g.drawCenteredString(font, degrees + "°", w - 38, y - 4, GOLD);
    }

    private static float smooth(float v) {
        float t = Math.clamp(v, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private static void mark(GuiGraphics g, long age) {
        if (age > 38) return;
        var p = round.pos();
        int y = view.camera.live ? p.getY() : view.area.contains(p) ? view.sampleHeight(p.getX(), p.getZ(), p.getY()) : view.y;
        if (!view.contact(p.getX(), y, p.getZ())) return;
        g.drawCenteredString(Minecraft.getInstance().font, text("impact"), view.pixelX(), view.pixelY() - 55, GOLD);
    }

    private static void corners(GuiGraphics g, int x, int y, int r, int length, int colour) {
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                g.fill(x + sx * r, y + sy * r, x + sx * (r - length), y + sy * r + 1, colour);
                g.fill(x + sx * r, y + sy * r, x + sx * r + 1, y + sy * (r - length), colour);
            }
        }
    }

    private static String text(String key) {
        return Component.translatable("apoc_ark.gun." + key).getString();
    }
}
