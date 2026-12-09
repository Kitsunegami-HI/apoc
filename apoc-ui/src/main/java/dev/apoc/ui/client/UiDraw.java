package dev.apoc.ui.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * Drawing helpers in the style of the skin in effect ({@link UiSkin#get}): sprites (stretched as their mcmeta says), tinted sprites, text that never runs
 * past its box (cut with "..." when too long, so the caller can show the whole of it on hover), outlines and fills.
 */
public final class UiDraw {
    private static final FormattedText ELLIPSIS = FormattedText.of("...");

    private UiDraw() {}

    public static Font font() {
        return Minecraft.getInstance().font;
    }

    /** {@code sprite} of the skin in effect, over {@code r}. */
    public static void sprite(GuiGraphics g, UiSprite sprite, Rect r) {
        sprite(g, sprite.id(), r);
    }

    public static void sprite(GuiGraphics g, UiSprite sprite, int x, int y, int width, int height) {
        sprite(g, sprite.id(), x, y, width, height);
    }

    /** The atlas sprite {@code sprite} as it is (not the skin's). */
    public static void sprite(GuiGraphics g, ResourceLocation sprite, Rect r) {
        sprite(g, sprite, r.x(), r.y(), r.width(), r.height());
    }

    public static void sprite(GuiGraphics g, ResourceLocation sprite, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        RenderSystem.enableBlend();
        g.blitSprite(sprite, x, y, width, height);
        RenderSystem.disableBlend();
    }

    /** A sprite multiplied by {@code argb}: draw such sprites light (white or grey) so any colour works. */
    public static void tinted(GuiGraphics g, UiSprite sprite, Rect r, int argb) {
        tinted(g, sprite.id(), r, argb);
    }

    public static void tinted(GuiGraphics g, ResourceLocation sprite, Rect r, int argb) {
        if (r.isEmpty()) return;
        g.setColor((argb >> 16 & 0xFF) / 255f, (argb >> 8 & 0xFF) / 255f, (argb & 0xFF) / 255f, (argb >>> 24) / 255f);
        RenderSystem.enableBlend();
        g.blitSprite(sprite, r.x(), r.y(), r.width(), r.height());
        RenderSystem.disableBlend();
        g.setColor(1, 1, 1, 1);
    }

    public static void panel(GuiGraphics g, Rect r) {
        sprite(g, UiSprites.PANEL, r);
    }

    public static void inset(GuiGraphics g, Rect r) {
        sprite(g, UiSprites.INSET, r);
    }

    public static void fill(GuiGraphics g, Rect r, int argb) {
        if (!r.isEmpty()) g.fill(r.x(), r.y(), r.right(), r.bottom(), argb);
    }

    public static void outline(GuiGraphics g, Rect r, int argb) {
        if (!r.isEmpty()) g.renderOutline(r.x(), r.y(), r.width(), r.height(), argb);
    }

    /** A one-pixel line across {@code r} at its top. */
    public static void divider(GuiGraphics g, Rect r, int argb) {
        g.fill(r.x(), r.y(), r.right(), r.y() + 1, argb);
    }

    /** Text at x,y in the skin's shadow setting; returns its width. */
    public static int text(GuiGraphics g, FormattedCharSequence text, int x, int y, int argb) {
        g.drawString(font(), text, x, y, argb, UiSkin.get().textShadow());
        return font().width(text);
    }

    /**
     * {@code text} left-aligned in {@code box} (vertically centred), cut to fit; returns whether it was cut, so the
     * caller can show the whole of it on hover.
     */
    public static boolean textIn(GuiGraphics g, FormattedText text, Rect box, int argb) {
        return textIn(g, text, box, argb, Align.LEFT);
    }

    public static boolean textIn(GuiGraphics g, FormattedText text, Rect box, int argb, Align align) {
        Font font = font();
        boolean cut = font.width(text) > box.width();
        FormattedCharSequence line = cut ? ellipsize(font, text, box.width()) : Language.getInstance().getVisualOrder(text);
        int w = font.width(line);
        int x = switch (align) {
            case LEFT -> box.x();
            case CENTRE -> box.x() + (box.width() - w) / 2;
            case RIGHT -> box.right() - w;
        };
        int y = box.y() + (box.height() - font.lineHeight + 1) / 2;
        text(g, line, x, y, argb);
        return cut;
    }

    /** {@code text} cut to {@code maxWidth} pixels with "..." at the end, or whole if it fits. */
    public static FormattedCharSequence ellipsize(Font font, FormattedText text, int maxWidth) {
        if (font.width(text) <= maxWidth) return Language.getInstance().getVisualOrder(text);
        int room = maxWidth - font.width(ELLIPSIS);
        if (room <= 0) return FormattedCharSequence.EMPTY;
        FormattedText head = font.substrByWidth(text, room);
        return Language.getInstance().getVisualOrder(FormattedText.composite(head, ELLIPSIS));
    }

    public static boolean fits(FormattedText text, int width) {
        return font().width(text) <= width;
    }

    /** {@code text} broken into lines no wider than {@code width}. */
    public static List<FormattedCharSequence> wrap(FormattedText text, int width) {
        return font().split(text, Math.max(1, width));
    }

    /** Where text sits in its box. */
    public enum Align {
        LEFT, CENTRE, RIGHT
    }
}
