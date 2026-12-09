import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Draws apoc-mobs' placeholder textures: plain shapes and flat colours, made to be replaced by the pack's resource pack.
 * Not part of the build; the PNGs it writes are committed. Run from the repository root with a JDK (no other
 * dependencies):
 *
 * <pre>java apoc-mobs/tools/PlaceholderTextures.java apoc-mobs/src/main/resources/assets/apoc_mobs/textures/entity/infected</pre>
 *
 * The layout is the one {@code InfectedModel} builds: a 64×64 humanoid sheet (head at 0,0; body 16,16; right arm 40,16;
 * left arm 32,48; right leg 0,16; left leg 16,48) and the core, a 4×3×1 box at 0,32. Each entity type has four sheets in
 * it, named after its id (#88): the body, its outer layer ({@code _outer}: no core; hair, a hood, a jacket, clear in
 * front of the core), its glow layer and the glow's white flash. Fixed seeds: running it again writes the same files.
 */
public final class PlaceholderTextures {
    private static final int SIZE = 64;

    /** A face of a box, as the texture sheet lays it out. */
    enum Face { TOP, BOTTOM, RIGHT, FRONT, LEFT, BACK }

    /** Colours a pixel of a face; {@code x, y} count from the face's top left, {@code w, h} are its size. */
    interface Painter {
        int paint(Face face, int x, int y, int w, int h);
    }

    public static void main(String[] args) throws IOException {
        File out = new File(args.length > 0 ? args[0] : ".");
        if (!out.isDirectory() && !out.mkdirs()) throw new IOException("cannot create " + out);
        write(skin(new Outfit(0x6B5A45, 0x584A39, 0x3E4A5C, 0x333C4A, true), 11), new File(out, "shambler.png"));
        write(hair(12), new File(out, "shambler_outer.png"));
        write(glow(true), new File(out, "shambler_glow.png"));
        write(whiten(glow(true)), new File(out, "shambler_glow_flash.png"));
        write(skin(new Outfit(0x3A3D42, 0x2E3135, 0x26282B, 0x1F2023, false), 23), new File(out, "runner.png"));
        write(hoodedJacket(24), new File(out, "runner_outer.png"));
        write(glow(false), new File(out, "runner_glow.png"));
        write(whiten(glow(false)), new File(out, "runner_glow_flash.png"));
    }

    /** Clothes: shirt and its shade, trousers and their shade, and whether the sleeves stop at the elbow. */
    record Outfit(int shirt, int shirtShade, int trousers, int trouserShade, boolean shortSleeves) {}

    static BufferedImage skin(Outfit o, long seed) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(seed);
        int skin = 0x8C8E86, skinShade = 0x6F716A;
        // Head: ashen skin, hollow eyes, a slack mouth, a crack running up to the core.
        box(img, 0, 0, 8, 8, 8, (f, x, y, w, h) -> {
            int c = noisy(r, skin, skinShade);
            if (f == Face.FRONT) {
                if (y == 4 && (x == 1 || x == 2 || x == 5 || x == 6)) c = 0x1A1A1C;
                if (y == 5 && (x == 2 || x == 5)) c = 0x2A2A30;
                if (y == 6 && x >= 3 && x <= 4) c = 0x3A2A2A;
                if (y == 7 && x >= 2 && x <= 5) c = 0x4A3A36;
                if ((x == 4 && y == 3) || (x == 5 && y == 2)) c = 0x4B4A5E;
            }
            if (f == Face.TOP && r.nextInt(5) == 0) c = 0x4E4A44;
            return c;
        });
        // Body: shirt over the chest, torn to show skin at the belly.
        box(img, 16, 16, 8, 12, 4, (f, x, y, w, h) -> {
            int c = noisy(r, o.shirt(), o.shirtShade());
            if (f == Face.FRONT && y >= 8 && x >= 2 && x <= 5 && r.nextInt(3) > 0) c = noisy(r, skin, skinShade);
            if (f == Face.FRONT && x == 3 && y >= 2 && y <= 6) c = 0x4B4A5E;
            if (y == h - 1 && f != Face.TOP && f != Face.BOTTOM) c = 0x2B2620;
            return c;
        });
        Painter arm = (f, x, y, w, h) -> {
            boolean sleeve = f == Face.TOP || (f != Face.BOTTOM && y < (o.shortSleeves() ? 5 : 10));
            int c = sleeve ? noisy(r, o.shirt(), o.shirtShade()) : noisy(r, skin, skinShade);
            if (f == Face.BOTTOM || (f != Face.TOP && y >= h - 2)) c = noisy(r, 0x6A6B64, 0x55564F);
            return c;
        };
        box(img, 40, 16, 4, 12, 4, arm);
        box(img, 32, 48, 4, 12, 4, arm);
        Painter leg = (f, x, y, w, h) -> {
            if (f == Face.BOTTOM || (f != Face.TOP && y >= h - 2)) return noisy(r, 0x2A2622, 0x1E1B18);
            return noisy(r, o.trousers(), o.trouserShade());
        };
        box(img, 0, 16, 4, 12, 4, leg);
        box(img, 16, 48, 4, 12, 4, leg);
        // The core: a dark crystal set in the forehead.
        box(img, 0, 32, 4, 3, 1, (f, x, y, w, h) -> f == Face.FRONT && (x + y) % 2 == 0 ? 0x3C3478 : 0x2A2456);
        return img;
    }

    /** An outer layer of lank hair: over the crown, the sides and the back, a fringe only along the top of the face. */
    static BufferedImage hair(long seed) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(seed);
        int hair = 0x4A4238, shade = 0x3A332B;
        box(img, 0, 0, 8, 8, 8, (f, x, y, w, h) -> switch (f) {
            case TOP -> noisy(r, hair, shade);
            case RIGHT, LEFT -> y < 4 || (y < 6 && r.nextBoolean()) ? noisy(r, hair, shade) : 0;
            case BACK -> y < 6 || (y < 7 && r.nextBoolean()) ? noisy(r, hair, shade) : 0;
            case FRONT -> y == 0 && r.nextInt(3) > 0 ? noisy(r, hair, shade) : 0;
            case BOTTOM -> 0;
        });
        return img;
    }

    /**
     * An outer layer of a hood framing the face (the front only along its rim, clear of the core) and a jacket worn open
     * over the shirt, its sleeves to the wrist and its hem over the top of the trousers.
     */
    static BufferedImage hoodedJacket(long seed) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(seed);
        int cloth = 0x4A5A4E, shade = 0x3C4A40;
        box(img, 0, 0, 8, 8, 8, (f, x, y, w, h) -> switch (f) {
            case TOP, RIGHT, LEFT, BACK -> noisy(r, cloth, shade);
            case FRONT -> y == 0 || x == 0 || x == w - 1 ? noisy(r, shade, 0x2F3A33) : 0;
            case BOTTOM -> 0;
        });
        box(img, 16, 16, 8, 12, 4, (f, x, y, w, h) -> switch (f) {
            case FRONT -> x < 2 || x >= w - 2 ? noisy(r, cloth, shade) : 0;
            case BOTTOM -> 0;
            default -> noisy(r, cloth, shade);
        });
        Painter sleeve = (f, x, y, w, h) -> f == Face.BOTTOM || y >= h - 2 ? 0 : noisy(r, cloth, shade);
        box(img, 40, 16, 4, 12, 4, sleeve);
        box(img, 32, 48, 4, 12, 4, sleeve);
        Painter hem = (f, x, y, w, h) -> f != Face.TOP && f != Face.BOTTOM && y < 2 ? noisy(r, cloth, shade) : 0;
        box(img, 0, 16, 4, 12, 4, hem);
        box(img, 16, 48, 4, 12, 4, hem);
        return img;
    }

    /**
     * A glow layer: drawn full-bright over the body, black where nothing glows. The core and its cracks, which run over
     * bare skin: the face, the chest where the shirt is torn, and the forearm below a short sleeve.
     */
    static BufferedImage glow(boolean shortSleeves) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        box(img, 0, 0, 8, 8, 8, (f, x, y, w, h) -> {
            if (f != Face.FRONT) return 0;
            if ((x == 4 && y == 3) || (x == 5 && y == 2)) return 0x5A4FB0;
            return 0;
        });
        box(img, 16, 16, 8, 12, 4, (f, x, y, w, h) -> f == Face.FRONT && x == 3 && y >= 2 && y <= 6 ? 0x3A3280 : 0);
        if (shortSleeves) {
            box(img, 40, 16, 4, 12, 4, (f, x, y, w, h) -> f == Face.FRONT && x == 1 + (y & 1) && y >= 5 && y <= 8 ? 0x4A40A0 : 0);
        }
        box(img, 0, 32, 4, 3, 1, (f, x, y, w, h) -> {
            if (f == Face.FRONT) return (x == 1 || x == 2) && y == 1 ? 0xE6E0FF : 0xA898FF;
            return 0x7060D0;
        });
        return img;
    }

    /** The same glow in white: the flash as the core shatters. */
    static BufferedImage whiten(BufferedImage img) {
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) if (img.getRGB(x, y) != 0) img.setRGB(x, y, 0xFFFFFFFF);
        }
        return img;
    }

    /** Paints every face of a box whose texture starts at {@code u, v}, the way the model's cube reads it. */
    static void box(BufferedImage img, int u, int v, int w, int h, int d, Painter p) {
        face(img, u + d, v, w, d, Face.TOP, p);
        face(img, u + d + w, v, w, d, Face.BOTTOM, p);
        face(img, u, v + d, d, h, Face.RIGHT, p);
        face(img, u + d, v + d, w, h, Face.FRONT, p);
        face(img, u + d + w, v + d, d, h, Face.LEFT, p);
        face(img, u + 2 * d + w, v + d, w, h, Face.BACK, p);
    }

    static void face(BufferedImage img, int u, int v, int w, int h, Face face, Painter p) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = p.paint(face, x, y, w, h);
                img.setRGB(u + x, v + y, rgb == 0 ? 0 : 0xFF000000 | rgb);
            }
        }
    }

    /** {@code base}, now and then {@code shade}, each a little off: cloth and skin that are not flat. */
    static int noisy(Random r, int base, int shade) {
        int c = r.nextInt(4) == 0 ? shade : base;
        int jitter = r.nextInt(9) - 4;
        int red = clamp(((c >> 16) & 0xFF) + jitter), green = clamp(((c >> 8) & 0xFF) + jitter), blue = clamp((c & 0xFF) + jitter);
        return (red << 16) | (green << 8) | blue;
    }

    static int clamp(int c) {
        return Math.max(0, Math.min(255, c));
    }

    static void write(BufferedImage img, File file) throws IOException {
        if (!ImageIO.write(img, "png", file)) throw new IOException("no PNG writer");
        System.out.println("wrote " + file);
    }
}
