package dev.apoc.companion.client.squad;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.squad.Sightings;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The squad's lines on the screen, at the left edge's middle: the player's rule of engagement and the companion he has
 * selected, while he has a companion about him or a moment after either changes; under them, squad mates' orders that
 * are about no spot and their changes of rule, fading. Also where the marks and the wheel are hung among the HUD's
 * layers, and the matrices the marks are projected with.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class SquadHud {
    /** How long the line shows after a change with no companion about (milliseconds); how often they are looked for (ticks). */
    private static final long SHOW_MS = 5000;
    private static final int LOOK_EVERY = 20;
    private static boolean companionsAbout, atEase;
    /** Where the lines were drawn last frame (left, top, right, bottom in GUI pixels), or null for nowhere. */
    private static @Nullable int[] area;

    private SquadHud() {}

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocCompanion.id("squad_marks"), MarkLayer::render);
        event.registerAbove(VanillaGuiLayers.EFFECTS, ApocCompanion.id("squad_hud"), SquadHud::render);
        event.registerAboveAll(ApocCompanion.id("squad_wheel"), WheelLayer::render);
    }

    /** The matrices the level was drawn with, for the marks. */
    @SubscribeEvent
    static void levelDrawn(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            Projection.capture(event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera().getPosition());
        }
    }

    /** Whether the player has a companion of his about, now and then. */
    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            companionsAbout = false;
            return;
        }
        if (mc.level.getGameTime() % LOOK_EVERY != 0) return;
        boolean about = false;
        atEase = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (Sightings.mine(mc.player, e)) {
                about = true;
                if (e instanceof CompanionEntity her && her.relaxed()) {
                    atEase = true;
                    break;
                }
            }
        }
        companionsAbout = about;
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        area = null;
        if (mc.options.hideGui || mc.player == null) return;
        long now = Util.getMillis();
        Font font = mc.font;
        int x = 6, top = g.guiHeight() / 2 - 24, y = top, right = x;
        long since = now - SquadClient.changed();
        if (companionsAbout || since < SHOW_MS) {
            float alpha = companionsAbout ? 1 : Math.min(1, (SHOW_MS - since) / 1000f);
            int colour = Palette.of(SquadClient.engagement());
            Draw.disc(g, x + 3, y + 4, 3, Draw.fade(colour, alpha));
            g.flush();
            Component rule = Component.translatable("apoc_companion.squad.hud.engagement", Labels.engagement(SquadClient.engagement()));
            Draw.text(g, font, rule, x + 9, y, Draw.fade(Palette.TEXT, alpha));
            right = Math.max(right, x + 9 + font.width(rule));
            y += 11;
            if (SquadClient.downtime()) {
                Component state = Component.translatable(atEase ? "apoc_companion.downtime.hud" : "apoc_companion.downtime.pending");
                Draw.text(g, font, state, x + 9, y, Draw.fade(Palette.SELECTED, alpha));
                right = Math.max(right, x + 9 + font.width(state));
                y += 11;
            }
            if (SquadClient.selected() >= 0 && SquadClient.selectedName() != null) {
                Component selected = Component.translatable("apoc_companion.squad.hud.selected", SquadClient.selectedName());
                Draw.text(g, font, selected, x + 9, y, Draw.fade(Palette.SELECTED, alpha));
                right = Math.max(right, x + 9 + font.width(selected));
                y += 11;
                if (mc.level != null && mc.level.getEntity(SquadClient.selected()) instanceof CompanionEntity her) {
                    Component food = Component.translatable(her.meal().isEmpty() ? "apoc_companion.downtime.satiety" : "apoc_companion.downtime.eating",
                            her.satiety());
                    Draw.text(g, font, food, x + 9, y, Draw.fade(her.satiety() <= 40 ? 0xffffbb65 : Palette.TEXT, alpha));
                    right = Math.max(right, x + 9 + font.width(food));
                    y += 11;
                }
            }
            y += 3;
        }
        List<SquadClient.Note> notes = SquadClient.notes(now);
        for (SquadClient.Note note : notes) {
            long age = now - note.born();
            float alpha = Math.min(1, (SquadClient.NOTE_MS - age) / (float) SquadClient.NOTE_FADE_MS);
            Draw.text(g, font, note.text(), x, y, Draw.fade(Palette.TEXT, alpha));
            right = Math.max(right, x + font.width(note.text()));
            y += 10;
        }
        if (y > top) area = new int[] {0, top, right, y};
    }

    /** Where the lines were drawn last frame (left, top, right, bottom), for marks to keep clear of; null for nowhere. */
    static @Nullable int[] area() {
        return area;
    }
}
