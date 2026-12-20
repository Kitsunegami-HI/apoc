package dev.apoc.meme;

/** Colour bands in HSV. Pale pinks must be checked before low-saturation greys. */
public enum WaterColor {
    PINK, RED, AMBER, GREEN, BLUE, PURPLE, GREY;

    public static WaterColor of(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        int hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
        int delta = hi - lo;
        if (delta < 10 || hi < 32) return GREY;
        double hue = 60.0 / delta * (hi == r ? g - b : hi == g ? b - r + 2 * delta : r - g + 4 * delta);
        if (hue < 0) hue += 360;
        if (hi >= 115 && (hue >= 306 && hue < 348 || (hue >= 348 || hue < 8) && b >= hi * .52)) return PINK;
        if (delta < hi * .12) return GREY;
        if (hue < 15 || hue >= 345) return RED;
        if (hue < 70) return AMBER;
        if (hue < 165) return GREEN;
        if (hue < 255) return BLUE;
        return PURPLE;
    }
}
