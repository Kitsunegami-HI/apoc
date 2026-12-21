package dev.apoc.meme;

/** Average the six unwrapped body parts, compositing the optional outer layer over each texel.
 *  A little chroma weighting keeps the outfit legible even on a mostly black and white skin. */
public final class SkinBlend {
    private SkinBlend() {}

    @FunctionalInterface
    public interface Pixels { int argb(int x, int y); }

    public static int mix(Pixels pixels, boolean slim) {
        int arm = slim ? 3 : 4;
        Sum sum = new Sum();
        sum.part(pixels, 0, 0, 32, 0, 8, 8, 8);
        sum.part(pixels, 16, 16, 16, 32, 8, 12, 4);
        sum.part(pixels, 40, 16, 40, 32, arm, 12, 4);
        sum.part(pixels, 32, 48, 48, 48, arm, 12, 4);
        sum.part(pixels, 0, 16, 0, 32, 4, 12, 4);
        sum.part(pixels, 16, 48, 0, 48, 4, 12, 4);
        if (sum.weight == 0) return -1;
        return sum.channel(sum.red) << 16 | sum.channel(sum.green) << 8 | sum.channel(sum.blue);
    }

    private static final class Sum {
        double red, green, blue, weight;

        void part(Pixels p, int x, int y, int ox, int oy, int w, int h, int d) {
            for (int row = 0; row < h + d; row++) {
                int start = row < d ? d : 0;
                int end = row < d ? d + 2 * w : 2 * (w + d);
                for (int col = start; col < end; col++) {
                    int front = p.argb(ox + col, oy + row);
                    double opacity = (front >>> 24) / 255.0;
                    add(front, opacity);
                    int base = p.argb(x + col, y + row);
                    add(base, (1 - opacity) * (base >>> 24) / 255.0);
                }
            }
        }

        void add(int color, double alpha) {
            if (alpha == 0) return;
            int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
            int spread = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
            double w = alpha * (1 + spread / 48.0);
            weight += w;
            red += w * r;
            green += w * g;
            blue += w * b;
        }

        int channel(double sum) {
            double average = sum / weight;
            double grey = (red + green + blue) / (3 * weight);
            return Math.clamp((int) Math.round(average + .26 * (average - grey)), 0, 255);
        }
    }
}
