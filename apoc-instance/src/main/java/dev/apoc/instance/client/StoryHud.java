package dev.apoc.instance.client;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.story.Shown;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * What a story puts at the bottom of the screen ({@link Shown}): right over where a companion's lines are a line said, on a
 * dark band as hers are, and over that the hint, which stays; under the crosshair, on the smallest of screens too.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class StoryHud {
    /** How far off the bottom the line is, and the hint. A companion's is at 82; one before it fades out where the line is. */
    private static final int LINE_UP = 95, HINT_UP = 109;
    /** How long a line fades out, and a new hint stands out, in milliseconds. */
    private static final long FADE_MS = 600, NEW_MS = 1500;
    private static final int NAME = 0xF2C46B, TEXT = 0xFFFFFF, HINT = 0xFFE9B0, BAND = 0x90, EDGE = 0xF2C46B;

    private static @Nullable Component hint;
    private static long hintSince;
    private static @Nullable Shown.Line line;
    private static long lineUntil;

    private StoryHud() {}

    public static void hint(Shown.Hint shown) {
        hint = shown.text().orElse(null);
        hintSince = Util.getMillis();
    }

    public static void line(Shown.Line shown) {
        line = shown;
        lineUntil = Util.getMillis() + shown.ticks() * 50L;
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CHAT, ApocInstance.id("story"), StoryHud::render);
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        hint = null;
        line = null;
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        if (Minecraft.getInstance().options.hideGui) return;
        long now = Util.getMillis();
        if (line != null && now >= lineUntil) line = null;
        int over = 0;
        if (line != null) {
            Component said = Component.empty().append(line.who().copy().withStyle(Style.EMPTY.withColor(NAME).withBold(true)))
                    .append(Component.translatable("apoc_instance.story.said")).append(line.line());
            over = band(g, said, LINE_UP, TEXT, Math.min(1, (lineUntil - now) / (float) FADE_MS), 0);
        }
        if (hint != null) band(g, hint, HINT_UP + over, HINT, 1, Math.max(0, 1 - (now - hintSince) / (float) NEW_MS));
    }

    /**
     * {@code text} in the middle, its lowest line {@code up} off the bottom, on a dark band.
     *
     * @param edge how bright the rim round it is, 0 to 1
     * @return how much higher it is than one line would be
     */
    private static int band(GuiGraphics g, Component text, int up, int colour, float alpha, float edge) {
        if (alpha <= 0.02F) return 0;
        Font font = Minecraft.getInstance().font;
        var lines = font.split(text, Math.min(g.guiWidth() - 24, 420));
        int width = lines.stream().mapToInt(font::width).max().orElse(0), high = lines.size() * font.lineHeight;
        int x = (g.guiWidth() - width) / 2, y = g.guiHeight() - up - high + font.lineHeight;
        g.fill(x - 4, y - 2, x + width + 4, y + high + 1, (int) (BAND * alpha) << 24);
        if (edge > 0.02F) g.renderOutline(x - 5, y - 3, width + 10, high + 5, (int) (255 * edge) << 24 | EDGE);
        for (FormattedCharSequence one : lines) {
            g.drawString(font, one, (g.guiWidth() - font.width(one)) / 2, y, (int) (255 * alpha) << 24 | colour, false);
            y += font.lineHeight;
        }
        return high - font.lineHeight;
    }
}
