package dev.apoc.medical.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.net.DownedAllies;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The body status HUD (design doc, medical; #38), drawn from the {@link BodyState} the server sends:
 *
 * <ul>
 *   <li>top left, a figure of the seven parts coloured by how hurt each is (dark grey: disabled; dark red: the lethal
 *       wound's chest), a dot on a part for each kind of wound on it, and beside it the wounds by name (treated ones
 *       grey), the pain in words, being out of breath, an overdose's symptom, and the lethal wound's clock;</li>
 *   <li>below the crosshair while down: the clock and the rescue's progress; while getting someone up: its progress;</li>
 *   <li>along the top: where each downed squad mate is (name, distance, seconds left);</li>
 *   <li>the edge of sight darkened, steadily, for a heavily hurt head, drowsiness, a faltering heart or being down.</li>
 * </ul>
 */
public final class BodyHud {
    private static final ResourceLocation VIGNETTE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");

    private BodyHud() {}

    /** On the mod bus, client only. */
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ApocMedical.id("body_vignette"), BodyHud::vignette);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocMedical.id("downed_status"), BodyHud::downed);
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ApocMedical.id("downed_allies"), BodyHud::allies);
        event.registerAbove(VanillaGuiLayers.EFFECTS, ApocMedical.id("body_status"), BodyHud::body);
    }

    private static boolean hidden() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null || mc.options.hideGui || !MedicalClientConfig.showBodyHud();
    }

    private static void vignette(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        if (state == null || hidden()) return;
        float v = HudMath.vignette(state);
        if (v <= 0) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        g.setColor(v, v, v, 1);
        g.blit(VIGNETTE, 0, 0, -90, 0, 0, g.guiWidth(), g.guiHeight(), g.guiWidth(), g.guiHeight());
        g.setColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** Where each part sits in the figure: x, y, width, height, from the figure's top left. */
    private static final int[][] LAYOUT = {
            {4, 0, 8, 8},    // head
            {4, 9, 8, 7},    // chest
            {4, 17, 8, 5},   // abdomen
            {0, 9, 3, 12},   // left arm (drawn on the left, as the player sees their own body from behind)
            {13, 9, 3, 12},  // right arm
            {4, 23, 3, 12},  // left leg
            {9, 23, 3, 12},  // right leg
    };

    private static void body(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || hidden() || mc.getDebugOverlay().showDebugScreen()) return;
        int x0 = 4, y0 = 4;
        Map<ResourceLocation, int[]> wounds = new LinkedHashMap<>();
        for (Part p : Part.ALL) {
            BodyState.PartState part = state.parts().get(p.ordinal());
            int[] r = LAYOUT[p.ordinal()];
            int x = x0 + r[0], y = y0 + r[1];
            g.fill(x - 1, y - 1, x + r[2] + 1, y + r[3] + 1, 0xC0000000);
            g.fill(x, y, x + r[2], y + r[3], HudMath.partColor(part, p == Part.CHEST && state.down().lethal()));
            int dot = 0;
            for (BodyState.WoundState w : part.wounds()) {
                if (dot < 3) {
                    // Side by side in a wide part, one under another in a narrow one (arms, legs).
                    boolean wide = r[2] >= 8;
                    int dx = x + (wide ? 1 + dot * 3 : (r[2] - 2) / 2), dy = y + (wide ? 1 : 1 + dot * 3);
                    g.fill(dx, dy, dx + 2, dy + 2, w.treated() ? 0xFF808080 : HudMath.injuryColor(w.injury()));
                }
                dot++;
                int[] count = wounds.computeIfAbsent(w.injury(), k -> new int[2]);
                count[w.treated() ? 1 : 0]++;
            }
        }
        Font font = mc.font;
        int tx = x0 + 20, ty = y0;
        for (Map.Entry<ResourceLocation, int[]> e : wounds.entrySet()) {
            String key = e.getKey().getNamespace() + ".injury." + e.getKey().getPath().replace('/', '.');
            int[] c = e.getValue();
            if (c[0] > 0) {
                g.drawString(font, Component.translatable("apoc_medical.hud.wound", Component.translatable(key), c[0]), tx, ty, HudMath.injuryColor(e.getKey()));
                ty += 9;
            }
            if (c[1] > 0) {
                g.drawString(font, Component.translatable("apoc_medical.hud.wound.treated", Component.translatable(key), c[1]), tx, ty, 0xFF909090);
                ty += 9;
            }
        }
        int pain = HudMath.painLevel(state.pain());
        if (pain > 0) {
            g.drawString(font, Component.translatable("apoc_medical.hud.pain." + pain), tx, ty, 0xFFB070E0);
            ty += 9;
        }
        if (state.breathless()) {
            g.drawString(font, Component.translatable("apoc_medical.hud.breathless"), tx, ty, 0xFFD0D0D0);
            ty += 9;
        }
        if (state.feel().overdose() > 0) {
            g.drawString(font, Component.translatable("apoc_medical.hud.overdose." + Math.min(3, state.feel().overdose())), tx, ty, 0xFF80C060);
            ty += 9;
        }
        BodyState.DownState down = state.down();
        if (down.lethal() && !down.downed()) {
            Component text = down.stabilized() ? Component.translatable("apoc_medical.hud.lethal.stabilized")
                    : Component.translatable("apoc_medical.hud.lethal", HudMath.clock(down.lethalSeconds()));
            g.drawString(font, text, x0, y0 + 38, 0xFFE03030);
        }
    }

    private static void downed(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        if (state == null || hidden()) return;
        Font font = Minecraft.getInstance().font;
        int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 16;
        BodyState.DownState down = state.down();
        if (down.downed()) {
            Component text = Component.translatable("apoc_medical.hud.downed", HudMath.clock(down.downedSeconds()));
            g.drawCenteredString(font, text, cx, y, 0xFFE03030);
            if (down.rescue() > 0) bar(g, cx, y + 11, down.rescue(), Component.translatable("apoc_medical.hud.being_rescued"));
            else g.drawCenteredString(font, Component.translatable("apoc_medical.hud.downed.hint"), cx, y + 11, 0xFFA0A0A0);
        } else if (state.rescuing() > 0) {
            bar(g, cx, y, state.rescuing(), Component.translatable("apoc_medical.hud.rescuing"));
        }
    }

    private static void bar(GuiGraphics g, int cx, int y, float progress, Component label) {
        Font font = Minecraft.getInstance().font;
        g.drawCenteredString(font, label, cx, y, 0xFFE0E0E0);
        int w = 80, x = cx - w / 2, by = y + 10;
        g.fill(x - 1, by - 1, x + w + 1, by + 4, 0xC0000000);
        g.fill(x, by, x + Math.round(w * Math.min(1, progress)), by + 3, 0xFF40C040);
    }

    private static void allies(GuiGraphics g, DeltaTracker delta) {
        DownedAllies allies = ClientBody.allies();
        LocalPlayer player = Minecraft.getInstance().player;
        if (allies.allies().isEmpty() || hidden() || player == null) return;
        Font font = Minecraft.getInstance().font;
        int cx = g.guiWidth() / 2, half = Math.min(120, g.guiWidth() / 2 - 40);
        int row = 0;
        for (DownedAllies.Ally ally : allies.allies()) {
            double dx = ally.x() - player.getX(), dz = ally.z() - player.getZ();
            float bearing = HudMath.bearing(dx, dz, player.getYRot());
            boolean behind = Math.abs(bearing) > 90;
            int x = cx + Math.round(Math.max(-90, Math.min(90, bearing)) / 90f * half);
            int distance = (int) Math.round(Math.sqrt(dx * dx + (ally.y() - player.getY()) * (ally.y() - player.getY()) + dz * dz));
            String arrow = behind ? (bearing < 0 ? "◀ " : "▶ ") : "▼ ";
            Component text = Component.translatable("apoc_medical.hud.ally", arrow + ally.name(), distance, ally.secondsLeft());
            int color = ally.rescue() > 0 ? 0xFFE0C040 : 0xFFE03030;
            int y = 22 + row * 10;
            g.drawCenteredString(font, text, x, y, color);
            row++;
        }
    }
}
