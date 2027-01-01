package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.PingKind;
import net.minecraft.client.gui.GuiGraphics;

/** The marks' icons, drawn by code around a point: {@code s} is half their size, in GUI pixels. */
final class Icons {
    private Icons() {}

    /** The heartbeat of {@link PingKind#DOWNED}: x, y of each bend, of the mark's half size. */
    private static final float[] BEAT = {-0.7f, 0.04f, -0.36f, 0.04f, -0.14f, -0.56f, 0.16f, 0.56f, 0.36f, 0.04f, 0.7f, 0.04f};

    static void draw(GuiGraphics g, PingKind kind, float x, float y, float s, float alpha) {
        int c = Draw.fade(Palette.of(kind), alpha), dark = Draw.fade(Palette.SHADE, alpha);
        float o = 1.2f;
        switch (kind) {
            // A triangle pointing down at it.
            case ENEMY -> {
                Draw.triangle(g, x - s - o * 1.6f, y - s * 0.85f - o, x + s + o * 1.6f, y - s * 0.85f - o, x, y + s + o * 1.8f, dark);
                Draw.triangle(g, x - s, y - s * 0.85f, x + s, y - s * 0.85f, x, y + s, c);
                Draw.triangle(g, x - s * 0.35f, y - s * 0.55f, x + s * 0.35f, y - s * 0.55f, x, y + s * 0.1f, Draw.fade(0xFF5A0000, alpha));
            }
            // A heartbeat, red on white: the red cross is not ours to use.
            case DOWNED -> {
                Draw.disc(g, x, y, s + o, dark);
                Draw.disc(g, x, y, s, Draw.fade(0xFFFFFFFF, alpha));
                for (int i = 2; i < BEAT.length; i += 2) {
                    Draw.line(g, x + BEAT[i - 2] * s, y + BEAT[i - 1] * s, x + BEAT[i] * s, y + BEAT[i + 1] * s, s * 0.1f, c);
                }
            }
            // A ring with a dot: one of ours.
            case MINE, FRIEND -> {
                Draw.disc(g, x, y, s + o, dark);
                Draw.ring(g, x, y, s * 0.55f, s, 0, (float) (2 * Math.PI), c);
                Draw.disc(g, x, y, s * 0.3f, c);
            }
            // A crate with a lid and a strap.
            case SUPPLY -> {
                Draw.rect(g, x - s - o, y - s * .72f - o, x + s + o, y + s * .72f + o, dark);
                Draw.rect(g, x - s, y - s * .72f, x + s, y + s * .72f, c);
                Draw.rect(g, x - s, y - s * .32f, x + s, y - s * .16f, dark);
                Draw.rect(g, x - s * .16f, y - s * .72f, x + s * .16f, y + s * .72f, dark);
            }
            // A crate.
            case ITEM -> {
                Draw.rect(g, x - s - o, y - s * 0.8f - o, x + s + o, y + s * 0.8f + o, dark);
                Draw.rect(g, x - s, y - s * 0.8f, x + s, y + s * 0.8f, c);
                Draw.rect(g, x - s, y - s * 0.8f, x + s, y - s * 0.35f, Draw.fade(0xFFB07A10, alpha));
                Draw.rect(g, x - s * 0.18f, y - s * 0.8f, x + s * 0.18f, y + s * 0.8f, Draw.fade(0xFFB07A10, alpha));
            }
            // A door in its frame, with its knob.
            case DOOR -> {
                Draw.rect(g, x - s * 0.62f - o, y - s - o, x + s * 0.62f + o, y + s + o, dark);
                Draw.rect(g, x - s * 0.62f, y - s, x + s * 0.62f, y + s, c);
                Draw.rect(g, x - s * 0.38f, y - s * 0.76f, x + s * 0.38f, y + s * 0.76f, Draw.fade(0xFF6B3A00, alpha));
                Draw.rect(g, x + s * 0.12f, y - s * 0.05f, x + s * 0.3f, y + s * 0.13f, c);
            }
            // A bed: its frame, the pillow at its head.
            case BED -> {
                Draw.rect(g, x - s - o, y - s * 0.45f - o, x + s + o, y + s * 0.45f + o, dark);
                Draw.rect(g, x - s, y - s * 0.45f, x + s, y + s * 0.45f, c);
                Draw.rect(g, x - s * 0.85f, y - s * 0.3f, x - s * 0.35f, y + s * 0.3f, Draw.fade(0xFFFFFFFF, alpha));
                Draw.rect(g, x - s * 0.2f, y - s * 0.45f, x + s, y + s * 0.45f, Draw.fade(0xFF2F8A6C, alpha));
            }
            // A diamond on the spot.
            case GROUND, NOTHING -> {
                Draw.quad(g, x, y - s - o * 1.4f, x + s * 0.75f + o * 1.2f, y, x, y + s + o * 1.4f, x - s * 0.75f - o * 1.2f, y, dark);
                Draw.quad(g, x, y - s, x + s * 0.75f, y, x, y + s, x - s * 0.75f, y, c);
                Draw.quad(g, x, y - s * 0.4f, x + s * 0.3f, y, x, y + s * 0.4f, x - s * 0.3f, y, Draw.fade(0xFFFFFFFF, alpha * 0.85f));
            }
        }
    }

    /** The corners of a box around a selected companion. */
    static void brackets(GuiGraphics g, float x0, float y0, float x1, float y1, int argb) {
        float len = Math.max(3, Math.min(x1 - x0, y1 - y0) * 0.28f), t = 1.5f;
        int dark = Draw.fade(Palette.SHADE, ((argb >>> 24) & 0xFF) / 255f);
        for (int pass = 0; pass < 2; pass++) {
            float e = pass == 0 ? 0.8f : 0;
            int c = pass == 0 ? dark : argb;
            Draw.rect(g, x0 - e, y0 - e, x0 + len + e, y0 + t + e, c);
            Draw.rect(g, x0 - e, y0 - e, x0 + t + e, y0 + len + e, c);
            Draw.rect(g, x1 - len - e, y0 - e, x1 + e, y0 + t + e, c);
            Draw.rect(g, x1 - t - e, y0 - e, x1 + e, y0 + len + e, c);
            Draw.rect(g, x0 - e, y1 - t - e, x0 + len + e, y1 + e, c);
            Draw.rect(g, x0 - e, y1 - len - e, x0 + t + e, y1 + e, c);
            Draw.rect(g, x1 - len - e, y1 - t - e, x1 + e, y1 + e, c);
            Draw.rect(g, x1 - t - e, y1 - len - e, x1 + e, y1 + e, c);
        }
    }
}
