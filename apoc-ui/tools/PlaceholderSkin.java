import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Draws apoc-ui's placeholder skin (iron and copper, from the art palette) until art's style is picked: every sprite
 * of {@code UiSprites}, with the names and sizes of art's style samples (#133), as a PNG with its {@code .png.mcmeta}. Run from the repository root with JDK 21+:
 *
 * <pre>java apoc-ui/tools/PlaceholderSkin.java apoc-ui/src/main/resources/assets/apoc_ui/textures/gui/sprites/skin/copper</pre>
 *
 * Not part of the build; the pictures it wrote are committed. Art replaces them (same names, sizes free, borders in the
 * mcmeta) and this tool with them.
 */
public final class PlaceholderSkin {
    // Palette: iron and charcoal for surfaces, copper for edges and accents.
    static final int DARK = 0xFF0E0F12;
    static final int SUNK = 0xFF15161A;
    static final int PANEL = 0xFF23252A;
    static final int PANEL_LIGHT = 0xFF33363C;
    static final int IRON = 0xFF3D4148;
    static final int IRON_LIGHT = 0xFF5C616A;
    static final int IRON_DARK = 0xFF2A2D32;
    static final int COPPER = 0xFFB5653A;
    static final int COPPER_LIGHT = 0xFFD98A4E;
    static final int COPPER_DARK = 0xFF6B4128;
    static final int WARM = 0xFF2E2925;
    static final int RED = 0xFFE2705E;

    public static void main(String[] args) throws IOException {
        Path out = Path.of(args.length > 0 ? args[0] : "apoc-ui/src/main/resources/assets/apoc_ui/textures/gui/sprites/skin/copper");
        Files.createDirectories(out);

        // A window: dark edge, copper rim with rivets, dark line, bevelled charcoal.
        Img panel = new Img(32, 32);
        panel.fill(PANEL);
        panel.frame(0, DARK, DARK);
        panel.frame(1, COPPER_LIGHT, COPPER_DARK);
        panel.frame(2, COPPER, COPPER_DARK);
        panel.frame(3, DARK, DARK);
        panel.frame(4, PANEL_LIGHT, PANEL);
        for (int[] c : new int[][] {{5, 5}, {26, 5}, {5, 26}, {26, 26}}) {
            panel.set(c[0], c[1], COPPER_LIGHT);
            panel.set(c[0] + 1, c[1] + 1, COPPER_DARK);
        }
        save(out, "panel", panel, nineSlice(32, 32, 8));

        Img title = new Img(32, 16);
        title.fill(WARM);
        title.row(0, 0xFF3A332D);
        title.row(14, COPPER_DARK);
        title.row(15, DARK);
        save(out, "title", title, nineSlice(32, 16, 4));

        save(out, "close", cross(IRON_DARK, COPPER_LIGHT), null);
        save(out, "close_hover", cross(IRON, RED), null);
        save(out, "close_pressed", cross(DARK, RED), null);

        save(out, "button", button(IRON, IRON_LIGHT, IRON_DARK, DARK), nineSlice(32, 16, 4));
        save(out, "button_hover", button(0xFF4B5058, 0xFF737882, IRON, COPPER_LIGHT), nineSlice(32, 16, 4));
        save(out, "button_pressed", button(IRON_DARK, DARK, IRON, COPPER), nineSlice(32, 16, 4));
        save(out, "button_disabled", button(0xFF26282C, 0xFF2E3035, 0xFF202226, 0xFF17181B), nineSlice(32, 16, 4));

        save(out, "tab", tab(IRON_DARK, IRON, false), nineSlice(32, 15, 4));
        save(out, "tab_hover", tab(IRON, IRON_LIGHT, false), nineSlice(32, 15, 4));
        save(out, "tab_selected", tab(SUNK, PANEL_LIGHT, true), nineSlice(32, 15, 4));

        Img inset = new Img(16, 16);
        inset.fill(SUNK);
        inset.frame(0, DARK, PANEL_LIGHT);
        save(out, "inset", inset, nineSlice(16, 16, 4));

        save(out, "row", row(0x00000000, 0), nineSlice(32, 20, 3));
        save(out, "row_alt", row(0x0AFFFFFF, 0), nineSlice(32, 20, 3));
        save(out, "row_hover", row(0x1EFFFFFF, COPPER_LIGHT), nineSlice(32, 20, 3));
        Img selected = row(0x40D98A4E, 0);
        selected.frame(0, COPPER_LIGHT, COPPER_LIGHT);
        save(out, "row_selected", selected, nineSlice(32, 20, 3));
        save(out, "row_disabled", row(0x46000000, 0), nineSlice(32, 20, 3));

        Img track = new Img(6, 16);
        track.fill(0xFF101114);
        track.frame(0, 0xFF2A2C30, 0xFF2A2C30);
        save(out, "scroll_track", track, nineSlice(6, 16, 2));
        Img scroller = new Img(6, 16);
        scroller.fill(IRON);
        scroller.frame(0, IRON_LIGHT, DARK);
        save(out, "scroller", scroller, nineSlice(6, 16, 2));

        save(out, "slot", slot(18, 0xFF1A1B1F), null);
        save(out, "slot_hover", slot(18, 0xFF2D2F35), null);
        save(out, "slot_large", slot(26, 0xFF1A1B1F), null);

        Img progressTrack = new Img(16, 7);
        progressTrack.fill(0xFF101114);
        progressTrack.frame(0, DARK, PANEL_LIGHT);
        save(out, "progress_track", progressTrack, nineSlice(16, 7, 3));
        Img progressFill = new Img(16, 7);
        for (int x = 1; x < 15; x++) {
            progressFill.set(x, 1, 0xFFF0B07A);
            for (int y = 2; y < 5; y++) progressFill.set(x, y, COPPER_LIGHT);
            progressFill.set(x, 5, COPPER);
        }
        save(out, "progress_fill", progressFill, nineSlice(16, 7, 2));

        Img field = new Img(16, 14);
        field.fill(0xFF0F1013);
        field.frame(0, DARK, PANEL_LIGHT);
        field.row(12, COPPER_DARK);
        save(out, "field", field, nineSlice(16, 14, 3));

        Img tooltip = new Img(16, 16);
        tooltip.fill(0xF0141519);
        tooltip.frame(0, COPPER, COPPER_DARK);
        tooltip.frame(1, DARK, DARK);
        save(out, "tooltip", tooltip, nineSlice(16, 16, 4));
    }

    static Img button(int fill, int light, int shade, int edge) {
        Img b = new Img(32, 16);
        b.fill(fill);
        b.frame(1, light, shade);
        b.frame(0, edge, edge);
        return b;
    }

    static Img tab(int fill, int light, boolean selected) {
        Img t = new Img(32, 15);
        t.fill(fill);
        for (int x = 0; x < 32; x++) t.set(x, 0, DARK);
        for (int y = 0; y < 15; y++) {
            t.set(0, y, DARK);
            t.set(31, y, DARK);
        }
        for (int x = 1; x < 31; x++) t.set(x, 1, selected ? COPPER_LIGHT : light);
        if (!selected) for (int x = 0; x < 32; x++) t.set(x, 14, DARK);
        return t;
    }

    static Img cross(int background, int ink) {
        Img c = new Img(11, 11);
        c.fill(background);
        c.frame(0, DARK, DARK);
        for (int i = 3; i <= 7; i++) {
            c.set(i, i, ink);
            c.set(10 - i, i, ink);
        }
        return c;
    }

    static Img row(int fill, int edge) {
        Img r = new Img(32, 20);
        r.fill(fill);
        r.row(19, 0xFF2C2E33);
        if (edge != 0) for (int y = 0; y < 20; y++) r.set(0, y, edge);
        return r;
    }

    static Img slot(int size, int fill) {
        Img s = new Img(size, size);
        s.fill(fill);
        s.frame(0, DARK, PANEL_LIGHT);
        return s;
    }

    static String nineSlice(int width, int height, int border) {
        return "{\n  \"gui\": {\n    \"scaling\": {\n      \"type\": \"nine_slice\",\n      \"width\": " + width + ",\n      \"height\": "
                + height + ",\n      \"border\": " + border + "\n    }\n  }\n}\n";
    }

    static void save(Path dir, String name, Img img, String mcmeta) throws IOException {
        ImageIO.write(img.image, "png", dir.resolve(name + ".png").toFile());
        Path meta = dir.resolve(name + ".png.mcmeta");
        if (mcmeta != null) Files.writeString(meta, mcmeta, StandardCharsets.UTF_8);
        else Files.deleteIfExists(meta);
    }

    /** A picture being drawn, transparent to start with. */
    static final class Img {
        final BufferedImage image;
        final int w, h;

        Img(int w, int h) {
            this.w = w;
            this.h = h;
            image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        }

        void set(int x, int y, int argb) {
            if (x >= 0 && y >= 0 && x < w && y < h) image.setRGB(x, y, argb);
        }

        void fill(int argb) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) set(x, y, argb);
        }

        void row(int y, int argb) {
            for (int x = 0; x < w; x++) set(x, y, argb);
        }

        /** The ring {@code inset} pixels in: {@code topLeft} on the top and left edges, {@code bottomRight} on the others. */
        void frame(int inset, int topLeft, int bottomRight) {
            int x0 = inset, y0 = inset, x1 = w - 1 - inset, y1 = h - 1 - inset;
            for (int x = x0; x <= x1; x++) {
                set(x, y0, topLeft);
                set(x, y1, bottomRight);
            }
            for (int y = y0; y <= y1; y++) {
                set(x0, y, topLeft);
                set(x1, y, bottomRight);
            }
        }
    }
}
