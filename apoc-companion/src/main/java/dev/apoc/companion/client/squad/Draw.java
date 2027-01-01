package dev.apoc.companion.client.squad;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

/** Shapes drawn by code for the squad's marks and wheel: quads, discs, ring sectors, the mark icons. GUI pixels. */
final class Draw {
    private Draw() {}

    /** A quad through four corners, in either winding (the GUI's render type culls one of them). */
    static void quad(GuiGraphics g, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int argb) {
        Matrix4f m = g.pose().last().pose();
        VertexConsumer v = g.bufferSource().getBuffer(RenderType.gui());
        // GuiGraphics#fill goes round so that the shoelace sum is negative (y down); so do we.
        double sum = (ax * by - bx * ay) + (bx * cy - cx * by) + (cx * dy - dx * cy) + (dx * ay - ax * dy);
        if (sum > 0) {
            float tx = bx, ty = by;
            bx = dx;
            by = dy;
            dx = tx;
            dy = ty;
        }
        v.addVertex(m, ax, ay, 0).setColor(argb);
        v.addVertex(m, bx, by, 0).setColor(argb);
        v.addVertex(m, cx, cy, 0).setColor(argb);
        v.addVertex(m, dx, dy, 0).setColor(argb);
    }

    static void triangle(GuiGraphics g, float ax, float ay, float bx, float by, float cx, float cy, int argb) {
        quad(g, ax, ay, bx, by, cx, cy, cx, cy, argb);
    }

    static void rect(GuiGraphics g, float x0, float y0, float x1, float y1, int argb) {
        quad(g, x0, y0, x1, y0, x1, y1, x0, y1, argb);
    }

    /** A line {@code 2 * half} thick, as far past its ends, so that one bent out of several has no notches. */
    static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float half, int argb) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l == 0) return;
        float ux = dx / l * half, uy = dy / l * half;
        quad(g, x0 - ux - uy, y0 - uy + ux, x0 - ux + uy, y0 - uy - ux, x1 + ux + uy, y1 + uy - ux, x1 + ux - uy, y1 + uy + ux, argb);
    }

    /** A disc of radius {@code r} around ({@code x}, {@code y}). */
    static void disc(GuiGraphics g, float x, float y, float r, int argb) {
        ring(g, x, y, 0, r, 0, (float) (2 * Math.PI), argb);
    }

    /**
     * A sector of a ring between radii {@code inner} and {@code outer}, from angle {@code from} to {@code to} (radians
     * clockwise from the top).
     */
    static void ring(GuiGraphics g, float x, float y, float inner, float outer, float from, float to, int argb) {
        int steps = Math.max(2, (int) Math.ceil(Math.abs(to - from) / (Math.PI / 24)));
        for (int i = 0; i < steps; i++) {
            float a0 = from + (to - from) * i / steps, a1 = from + (to - from) * (i + 1) / steps;
            float s0 = (float) Math.sin(a0), c0 = (float) -Math.cos(a0), s1 = (float) Math.sin(a1), c1 = (float) -Math.cos(a1);
            quad(g, x + s0 * inner, y + c0 * inner, x + s0 * outer, y + c0 * outer, x + s1 * outer, y + c1 * outer, x + s1 * inner, y + c1 * inner, argb);
        }
    }

    /** {@code argb} with its alpha times {@code alpha}. */
    static int fade(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, alpha)));
        return a << 24 | argb & 0xFFFFFF;
    }

    /** Text centred on {@code x}, with a dark edge so it reads on anything. */
    static void centred(GuiGraphics g, Font font, Component text, float x, float y, int argb) {
        int w = font.width(text);
        int edge = fade(0xFF000000, ((argb >>> 24) & 0xFF) / 255f * 0.75f);
        float left = x - w / 2f;
        if (((argb >>> 24) & 0xFF) < 8) return;
        g.drawString(font, text.getVisualOrderText(), left + 1, y, edge, false);
        g.drawString(font, text.getVisualOrderText(), left - 1, y, edge, false);
        g.drawString(font, text.getVisualOrderText(), left, y + 1, edge, false);
        g.drawString(font, text.getVisualOrderText(), left, y - 1, edge, false);
        g.drawString(font, text.getVisualOrderText(), left, y, argb, false);
    }

    /** Text starting at {@code x}, with a shadow. */
    static void text(GuiGraphics g, Font font, Component text, float x, float y, int argb) {
        if (((argb >>> 24) & 0xFF) < 8) return;
        g.drawString(font, text.getVisualOrderText(), x, y, argb, true);
    }
}
