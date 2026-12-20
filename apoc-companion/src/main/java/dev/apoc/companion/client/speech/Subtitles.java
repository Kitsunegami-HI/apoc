package dev.apoc.companion.client.speech;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.speech.SubtitlePayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * What companions say, as subtitles at the bottom middle of the screen, over the hotbar (design doc: companions, squad
 * AI, 台词: 先做字幕): her name, then the line, on a dark band, fading at the end; a newer line below an older one still
 * showing. Said quietly, smaller and greyed, in italics, as a whisper. The line's {@code {placeholders}} are filled from
 * what the server sent. Client side.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class Subtitles {
    /** How long a line fades out over its last part (milliseconds); how many show at once. */
    static final long FADE_MS = 600;
    static final int MOST = 2;
    /** Her name's colour, the line's, a whisper's, and the band's (alpha 0x90). */
    static final int NAME = 0xF2C46B, TEXT = 0xFFFFFF, WHISPER = 0xB9BCC8, BAND = 0x90000000;

    /** A line on the screen: who, what, how, from when until when (milliseconds). */
    record Shown(Component name, String text, boolean quiet, long born, long until) {}

    private static final List<Shown> SHOWN = new ArrayList<>();

    private Subtitles() {}

    public static void show(SubtitlePayload p) {
        // A line her character's table does not have (the lead, 2026-12-20: a new character's lines come a few at a time): unsaid.
        if (!Language.getInstance().has(p.key())) return;
        String text = Language.getInstance().getOrDefault(p.key());
        for (int i = 0; i < p.names().size(); i++) text = text.replace("{" + p.names().get(i) + "}", p.values().get(i).getString());
        long now = Util.getMillis();
        // One voice at a time: what was showing fades out at once.
        SHOWN.replaceAll(s -> new Shown(s.name(), s.text(), s.quiet(), s.born(), Math.min(s.until(), now + FADE_MS)));
        SHOWN.add(new Shown(p.name(), text, p.quiet(), now, now + p.ticks() * 50L));
        while (SHOWN.size() > MOST) SHOWN.removeFirst();
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CHAT, ApocCompanion.id("subtitles"), Subtitles::render);
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        SHOWN.clear();
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || SHOWN.isEmpty()) return;
        long now = Util.getMillis();
        SHOWN.removeIf(s -> now >= s.until());
        Font font = mc.font;
        // Over the hotbar and the line vanilla shows above it.
        int y = g.guiHeight() - 82;
        for (int i = SHOWN.size() - 1; i >= 0; i--) {
            Shown s = SHOWN.get(i);
            float alpha = Math.min(1, (s.until() - now) / (float) FADE_MS);
            if (alpha <= 0.02F) continue;
            MutableComponent line = Component.empty().append(s.name().copy().withStyle(Style.EMPTY.withColor(NAME).withBold(!s.quiet())));
            if (s.quiet()) {
                line.append(Component.translatable("apoc_companion.subtitle.quiet").withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.literal(s.text()).withStyle(Style.EMPTY.withColor(WHISPER).withItalic(true)));
            } else {
                line.append(Component.translatable("apoc_companion.subtitle.said")).append(Component.literal(s.text()).withStyle(Style.EMPTY.withColor(TEXT)));
            }
            float scale = s.quiet() ? 0.85F : 1F;
            int width = font.width(line);
            g.pose().pushPose();
            g.pose().translate(g.guiWidth() / 2F - width * scale / 2F, y, 0);
            g.pose().scale(scale, scale, 1);
            int band = ((int) ((BAND >>> 24) * alpha) << 24);
            g.fill(-4, -2, width + 4, font.lineHeight + 1, band);
            g.drawString(font, line, 0, 0, ((int) (255 * alpha) << 24) | 0xFFFFFF, false);
            g.pose().popPose();
            y -= s.quiet() ? 11 : 13;
        }
    }
}
