import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Draws apoc-medical's placeholder item textures (16 × 16) with plain shapes, so nothing borrowed goes in the repo.
 * Run from the repository root with the JDK alone:
 *
 * <pre>java tools/PlaceholderItemIcons.java apoc-medical/src/main/resources/assets/apoc_medical/textures</pre>
 *
 * (items into {@code item/}, blocks into {@code block/}).
 *
 * The real art replaces these later (design doc: art drawn by code, the tools/ pipeline).
 */
public final class PlaceholderItemIcons {
    private static final Color OUTLINE = new Color(0x2b, 0x2b, 0x2b);
    private static final Color WHITE = new Color(0xee, 0xee, 0xe6);
    private static final Color RED = new Color(0xc0, 0x30, 0x30);

    public static void main(String[] args) throws IOException {
        File root = new File(args.length > 0 ? args[0] : ".");
        File out = new File(root, "item"), blocks = new File(root, "block");
        out.mkdirs();
        blocks.mkdirs();
        write(out, "bandage", g -> {
            box(g, 3, 4, 10, 8, WHITE);
            box(g, 7, 4, 2, 8, new Color(0xd8, 0xc8, 0xa8));
        });
        write(out, "herbal_dressing", g -> {
            box(g, 3, 3, 10, 10, new Color(0xd8, 0xd0, 0xb0));
            box(g, 6, 6, 4, 4, new Color(0x4a, 0x8a, 0x3a));
        });
        write(out, "herbal_tea", g -> {
            box(g, 4, 5, 7, 8, new Color(0xc8, 0xc8, 0xc8));
            box(g, 5, 6, 5, 3, new Color(0x6a, 0x8a, 0x2a));
            box(g, 11, 7, 2, 3, new Color(0xc8, 0xc8, 0xc8));
        });
        write(out, "tourniquet", g -> {
            box(g, 2, 7, 12, 3, new Color(0x30, 0x30, 0x30));
            box(g, 6, 5, 4, 7, new Color(0x9a, 0x9a, 0xa0));
        });
        write(out, "hemostatic_dressing", g -> {
            box(g, 3, 3, 10, 10, WHITE);
            box(g, 7, 5, 2, 6, RED);
            box(g, 5, 7, 6, 2, RED);
        });
        write(out, "splint", g -> {
            box(g, 4, 2, 3, 12, new Color(0xa0, 0x70, 0x40));
            box(g, 9, 2, 3, 12, new Color(0xa0, 0x70, 0x40));
            box(g, 3, 6, 10, 2, WHITE);
        });
        write(out, "burn_dressing", g -> {
            box(g, 3, 3, 10, 10, new Color(0xb8, 0xd8, 0xe8));
            box(g, 6, 6, 4, 4, new Color(0x40, 0x80, 0xc0));
        });
        write(out, "field_kit", g -> {
            box(g, 2, 4, 12, 9, new Color(0x50, 0x60, 0x40));
            box(g, 7, 6, 2, 5, WHITE);
            box(g, 5, 8, 6, 1, WHITE);
            box(g, 6, 2, 4, 2, new Color(0x50, 0x60, 0x40));
        });
        write(out, "painkiller", g -> {
            box(g, 4, 6, 8, 4, WHITE);
            box(g, 8, 6, 4, 4, new Color(0x5a, 0x80, 0xc8));
        });
        write(out, "surgery_kit", g -> {
            box(g, 2, 4, 12, 9, new Color(0x90, 0x98, 0xa0));
            box(g, 7, 6, 2, 5, RED);
            box(g, 5, 8, 6, 1, RED);
            box(g, 6, 2, 4, 2, new Color(0x90, 0x98, 0xa0));
        });
        write(blocks, "surgery_bed", g -> {
            g.setColor(new Color(0xb8, 0xc0, 0xc8));
            g.fillRect(0, 0, 16, 16);
            g.setColor(WHITE);
            g.fillRect(1, 1, 14, 9);
            g.setColor(new Color(0x60, 0x68, 0x70));
            g.fillRect(0, 10, 16, 2);
            g.fillRect(2, 12, 2, 4);
            g.fillRect(12, 12, 2, 4);
        });
    }

    private interface Draw {
        void draw(Graphics2D g);
    }

    private static void write(File dir, String name, Draw draw) throws IOException {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        draw.draw(g);
        g.dispose();
        ImageIO.write(image, "png", new File(dir, name + ".png"));
    }

    /** A filled box with a one-pixel dark outline around it. */
    private static void box(Graphics2D g, int x, int y, int w, int h, Color fill) {
        g.setColor(OUTLINE);
        g.fillRect(x - 1, y - 1, w + 2, h + 2);
        g.setColor(fill);
        g.fillRect(x, y, w, h);
    }
}
