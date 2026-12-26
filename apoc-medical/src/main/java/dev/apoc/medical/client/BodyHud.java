package dev.apoc.medical.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.net.DownedAllies;
import dev.apoc.medical.scan.ScannerItem;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.GuiSpriteManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The body status HUD (design doc, medical; #38), drawn from the {@link BodyState} the server sends:
 *
 * <ul>
 *   <li>top left, a figure of the seven parts on a panel, drawn from the art session's sprites ({@link HudSprites},
 *       laid out by {@link HudLayout}, scaled by the client config): each part tinted by how hurt it is (dark grey:
 *       disabled; dark red: the lethal wound's chest, and all that is left of a limb that is off), a mark on a part for each kind of wound on it; beside it the
 *       wounds by name with their marks (treated ones grey), each part short of some of its maximum (surgery off a
 *       surgery bed) with what is left of it, the pain in words, being out of breath, an overdose's symptom; under it
 *       the lethal wound's clock;</li>
 *   <li>below the crosshair while down: the clock and the rescue's progress; while getting someone up, or scanning: its progress;</li>
 *   <li>along the top: where each downed squad mate is (name, distance, seconds left);</li>
 *   <li>the edge of sight darkened, steadily, for a heavily hurt head, drowsiness, a faltering heart or being down.</li>
 * </ul>
 */
public final class BodyHud {
    private static final ResourceLocation VIGNETTE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    /** Vanilla's frost at the edge of sight, from powder snow: here the chills. */
    private static final ResourceLocation FROST = ResourceLocation.withDefaultNamespace("textures/misc/powder_snow_outline.png");

    private BodyHud() {}

    /** On the mod bus, client only. */
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ApocMedical.id("body_vignette"), BodyHud::vignette);
        event.registerAbove(ApocMedical.id("body_vignette"), ApocMedical.id("body_frost"), BodyHud::frost);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocMedical.id("downed_status"), BodyHud::downed);
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ApocMedical.id("downed_allies"), BodyHud::allies);
        event.registerAbove(VanillaGuiLayers.EFFECTS, ApocMedical.id("body_status"), BodyHud::body);
    }

    /** On the mod bus, client only: the figure's layout is a resource. */
    public static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new HudLayout.Loader());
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

    /** Frost at the edge of sight while chilled, more of it badly ({@link HudMath#frost}). */
    private static void frost(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        if (state == null || hidden()) return;
        float f = HudMath.frost(state.feel().symptoms());
        if (f <= 0) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, f);
        g.blit(FROST, 0, 0, -90, 0, 0, g.guiWidth(), g.guiHeight(), g.guiWidth(), g.guiHeight());
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** How far the panel sits from the screen's top left, and how far the text beside it starts. */
    private static final int MARGIN = 4, GAP = 4;
    /**
     * GUI pixels kept clear at the bottom of the screen: the chat (ten lines above the input) and the hotbar. The panel
     * and the lethal clock under it shrink to stay above them.
     */
    private static final int CHAT_ROOM = 130;
    /** The lethal clock's line under the panel: a gap and the font's height. */
    private static final int CLOCK_ROOM = 3 + 9;
    /** How high a wound's mark is. */
    private static final int MARK_HEIGHT = 7;
    /** The column the wound list's marks take before their text. */
    private static final int MARK_COLUMN = 10;

    /**
     * The figure on its panel, scaled by the client config, with a mark per kind of wound on each part; beside it the
     * wound list and the rest in the game's font; under it the lethal wound's clock. Not under the medical screen, which
     * says it all.
     */
    private static void body(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || hidden() || mc.getDebugOverlay().showDebugScreen() || mc.screen instanceof MedicalScreen) return;
        GuiSpriteManager sprites = mc.getGuiSprites();
        HudLayout layout = HudLayout.current();
        SpriteContents figure = sprites.getSprite(HudSprites.OUTLINE).contents();
        int w = figure.width(), h = figure.height(), pad = layout.padding();
        float scale = HudMath.figureScale(mc.getWindow().getGuiScale(), MedicalClientConfig.bodyHudScale(), h + 2 * pad,
                g.guiHeight() - CHAT_ROOM - MARGIN - CLOCK_ROOM);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.pose().pushPose();
        g.pose().translate(MARGIN, MARGIN, 0);
        g.pose().scale(scale, scale, 1);
        g.blitSprite(HudSprites.PANEL, 0, 0, w + 2 * pad, h + 2 * pad);
        boolean colorBlind = MedicalClientConfig.bodyHudColorBlind();
        for (Part p : Part.ALL) {
            BodyState.PartState part = state.parts().get(p.ordinal());
            tint(g, HudMath.partColor(part, p == Part.CHEST && state.down().lethal(), colorBlind));
            if (part.severed()) stump(g, layout, p, pad, w, h);
            else g.blitSprite(HudSprites.part(p), pad, pad, w, h);
        }
        g.setColor(1, 1, 1, 1);
        g.blitSprite(HudSprites.SHADE, pad, pad, w, h);
        g.blitSprite(HudSprites.OUTLINE, pad, pad, w, h);
        for (Part p : Part.ALL) {
            List<HudLayout.Spot> spots = layout.spots(p);
            List<HudMath.Mark> marks = HudMath.marks(state.parts().get(p.ordinal()), spots.size());
            for (int i = 0; i < marks.size(); i++) {
                HudMath.Mark m = marks.get(i);
                mark(g, sprites, m.injury(), m.treated(), pad + spots.get(i).x(), pad + spots.get(i).y());
            }
        }
        g.pose().popPose();

        Map<ResourceLocation, int[]> wounds = new LinkedHashMap<>();
        for (BodyState.PartState part : state.parts()) {
            for (BodyState.WoundState wound : part.wounds()) wounds.computeIfAbsent(wound.injury(), k -> new int[2])[wound.treated() ? 1 : 0]++;
        }
        Font font = mc.font;
        int tx = MARGIN + (int) Math.ceil((w + 2 * pad) * scale) + GAP, ty = MARGIN + Math.round(pad * scale);
        for (Map.Entry<ResourceLocation, int[]> e : wounds.entrySet()) {
            ResourceLocation injury = e.getKey();
            String key = key(injury);
            int[] c = e.getValue();
            if (c[0] > 0) {
                mark(g, sprites, injury, false, tx, ty);
                g.drawString(font, Component.translatable("apoc_medical.hud.wound", Component.translatable(key), c[0]), tx + MARK_COLUMN, ty, HudMath.injuryColor(injury));
                ty += 10;
            }
            if (c[1] > 0) {
                mark(g, sprites, injury, true, tx, ty);
                g.drawString(font, Component.translatable("apoc_medical.hud.wound.treated", Component.translatable(key), c[1]), tx + MARK_COLUMN, ty, HudMath.TREATED);
                ty += 10;
            }
        }
        RenderSystem.disableBlend();
        for (Part p : Part.ALL) {
            BodyState.PartState part = state.parts().get(p.ordinal());
            if (part.severed()) {
                g.drawString(font, Component.translatable("apoc_medical.hud.severed", Component.translatable("apoc_medical.part." + p.id())),
                        tx + MARK_COLUMN, ty, 0xFFE03030);
                ty += 10;
            }
            if (!part.reduced()) continue;
            g.drawString(font, Component.translatable("apoc_medical.hud.reduced", Component.translatable("apoc_medical.part." + p.id()),
                    HudMath.keptPercent(part)), tx + MARK_COLUMN, ty, 0xFFA09890);
            ty += 10;
        }
        int pain = HudMath.painLevel(state.pain());
        if (pain > 0) {
            g.drawString(font, Component.translatable("apoc_medical.hud.pain." + pain), tx + MARK_COLUMN, ty, 0xFFB070E0);
            ty += 10;
        }
        if (state.breathless()) {
            g.drawString(font, Component.translatable("apoc_medical.hud.breathless"), tx + MARK_COLUMN, ty, 0xFFD0D0D0);
            ty += 10;
        }
        for (Component line : HudMath.symptomLines(state.feel().symptoms())) {
            g.drawString(font, line, tx + MARK_COLUMN, ty, 0xFFC8A078);
            ty += 10;
        }
        BodyState.DownState down = state.down();
        if (down.lethal() && !down.downed()) {
            Component text = down.stabilized() ? Component.translatable("apoc_medical.hud.lethal.stabilized")
                    : Component.translatable("apoc_medical.hud.lethal", HudMath.clock(down.lethalSeconds()));
            // Under whichever ends lower, the panel or the lines beside it (each line is 10 high, the last ends at ty - 1).
            int panelBottom = MARGIN + (int) Math.ceil((h + 2 * pad) * scale);
            g.drawString(font, text, MARGIN, Math.max(panelBottom, ty - 1) + 3, 0xFFE03030);
        }
    }

    /** What is left of a limb that is off: the top of it, as far as its first mark goes; the rest is only the figure's outline. */
    private static void stump(GuiGraphics g, HudLayout layout, Part limb, int pad, int w, int h) {
        int down = layout.spots(limb).getFirst().y() + MARK_HEIGHT;
        g.blitSprite(HudSprites.part(limb), w, h, 0, 0, pad, pad, w, down);
    }

    /**
     * Draws {@code injury}'s mark at its own size, tinted with the injury's colour (grey once treated); the unknown mark
     * when the resource packs have none for it.
     */
    static void mark(GuiGraphics g, GuiSpriteManager sprites, ResourceLocation injury, boolean treated, int x, int y) {
        ResourceLocation id = HudSprites.wound(injury);
        TextureAtlasSprite sprite = sprites.getSprite(id);
        if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            id = HudSprites.UNKNOWN;
            sprite = sprites.getSprite(id);
        }
        // Text drawn between marks leaves blending off, so turn it on for each mark.
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        tint(g, treated ? HudMath.TREATED : HudMath.injuryColor(injury));
        g.blitSprite(id, x, y, sprite.contents().width(), sprite.contents().height());
        g.setColor(1, 1, 1, 1);
    }

    /** The translation key of an injury's name. */
    static String key(ResourceLocation injury) {
        return injury.getNamespace() + ".injury." + injury.getPath().replace('/', '.');
    }

    /** Multiplies what is drawn next by an ARGB colour's red, green and blue. */
    private static void tint(GuiGraphics g, int argb) {
        g.setColor(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f, 1);
    }

    private static void downed(GuiGraphics g, DeltaTracker delta) {
        BodyState state = ClientBody.get();
        LocalPlayer player = Minecraft.getInstance().player;
        if (state == null || hidden() || player == null) return;
        Font font = Minecraft.getInstance().font;
        int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 16;
        BodyState.DownState down = state.down();
        if (down.downed()) {
            Component text = Component.translatable(down.unconscious() ? "apoc_medical.hud.unconscious" : "apoc_medical.hud.downed",
                    HudMath.clock(down.downedSeconds()));
            g.drawCenteredString(font, text, cx, y, 0xFFE03030);
            if (down.rescue() > 0) bar(g, cx, y + 11, down.rescue(), Component.translatable("apoc_medical.hud.being_rescued"));
            else g.drawCenteredString(font, Component.translatable("apoc_medical.hud.downed.hint"), cx, y + 11, 0xFFA0A0A0);
            int hintY = down.rescue() > 0 ? y + 30 : y + 22;
            g.drawCenteredString(font, Component.translatable("apoc_medical.hud.give_up_hint", MedicalKeys.OPEN.getTranslatedKeyMessage()),
                    cx, hintY, 0xFF808080);
        } else if (down.faintSeconds() > 0) {
            Component text = Component.translatable("apoc_medical.hud.fainted", HudMath.clock(down.faintSeconds()));
            g.drawCenteredString(font, text, cx, y, 0xFFE0A040);
            if (down.rescue() > 0) bar(g, cx, y + 11, down.rescue(), Component.translatable("apoc_medical.hud.being_rescued"));
        } else if (state.rescuing() > 0) {
            bar(g, cx, y, state.rescuing(), Component.translatable("apoc_medical.hud.rescuing"));
        } else if (player.getUseItem().getItem() instanceof ScannerItem scanner) {
            float done = player.getTicksUsingItem() + delta.getGameTimeDeltaPartialTick(false);
            bar(g, cx, y, done / player.getUseItem().getUseDuration(player), Component.translatable(scanner.usingKey()));
        }
    }

    /**
     * A label and, under it, a bar filled to {@code progress}: the progress sprite (white, tinted green) cut to length, as
     * vanilla's boss bar.
     */
    private static void bar(GuiGraphics g, int cx, int y, float progress, Component label) {
        Minecraft mc = Minecraft.getInstance();
        g.drawCenteredString(mc.font, label, cx, y, 0xFFE0E0E0);
        SpriteContents track = mc.getGuiSprites().getSprite(HudSprites.BAR_BACKGROUND).contents();
        int w = track.width(), h = track.height(), x = cx - w / 2, by = y + 10;
        int fill = Math.round(w * Mth.clamp(progress, 0, 1));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blitSprite(HudSprites.BAR_BACKGROUND, x, by, w, h);
        if (fill > 0) {
            tint(g, HudMath.BAR);
            g.blitSprite(HudSprites.BAR_PROGRESS, w, h, 0, 0, x, by, fill, h);
            g.setColor(1, 1, 1, 1);
        }
        RenderSystem.disableBlend();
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
