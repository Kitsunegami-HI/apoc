package dev.apoc.fx.client.title;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

/**
 * The characters of the title cards, a serif no pixel font has: drawn from the outlines at exactly the size they are on the
 * screen, whatever the GUI scale, into one texture, each once sharp and once soft. The soft one is its shadow, and what it
 * comes out of and goes back into. The font is ours, cut down to what the cards use ({@code tools/titles/title_font.py}).
 */
final class TitleFont {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FILE = ApocFx.id("apoc_fx/title_font/serif.ttf");
    /** The texture's side, in pixels; begun again when it is full. */
    private static final int SIDE = 2048;
    /** How far a soft one spreads, in shares of its size. */
    private static final float SOFT = 0.11F;
    private static final int WIDE_SPACE = 0x3000;

    private static @Nullable ByteBuffer file;
    private static @Nullable STBTTFontinfo font;
    private static final Map<Long, Glyph> GLYPHS = new HashMap<>();
    private static final Set<Integer> MISSING = new HashSet<>();
    private static @Nullable DynamicTexture sheet;
    private static int x, y, row;
    /** Goes up each time the sheet is begun again: the places given out before are no good any more. */
    private static int edition;

    private TitleFont() {}

    /** A place on the sheet, in pixels, and where its top left corner goes: from the pen, along the line and up from it. */
    record Cell(int u, int v, int w, int h, float left, float top) {}

    /**
     * @param advance how far the pen goes on, in pixels
     * @param sharp   null for a space
     */
    record Glyph(float advance, @Nullable Cell sharp, @Nullable Cell soft) {}

    static void reload(ResourceManager resources) {
        clear();
        MISSING.clear();
        font = null;
        if (file != null) MemoryUtil.memFree(file);
        file = null;
        try (InputStream in = resources.open(FILE)) {
            byte[] bytes = in.readAllBytes();
            file = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
            STBTTFontinfo info = STBTTFontinfo.create();
            if (STBTruetype.stbtt_InitFont(info, file)) font = info;
            else LOG.error("{} is no font", FILE);
        } catch (java.io.IOException e) {
            LOG.error("no {}", FILE, e);
        }
    }

    /** Forgets what is drawn. */
    private static void clear() {
        GLYPHS.clear();
        x = y = row = 0;
        edition++;
    }

    /** Gives the sheet back, when no card is left to draw. */
    static void free() {
        if (sheet == null) return;
        clear();
        sheet.close();
        sheet = null;
    }

    static int edition() {
        return edition;
    }

    /** The sheet, to draw with. Ask for the glyphs first. */
    static int texture() {
        return sheet == null ? 0 : sheet.getId();
    }

    static float u(int pixel) {
        return pixel / (float) SIDE;
    }

    /** {@code c}, {@code size} pixels to the em; null if the font has it not, or there is none. */
    static @Nullable Glyph glyph(int c, int size) {
        if (font == null) return null;
        Glyph glyph = GLYPHS.get((long) size << 32 | c);
        return glyph != null ? glyph : draw(c, size);
    }

    private static @Nullable Glyph draw(int c, int size) {
        if (c == ' ') return new Glyph(size * 0.3F, null, null);
        if (c == WIDE_SPACE) return new Glyph(size * 0.7F, null, null);
        if (STBTruetype.stbtt_FindGlyphIndex(font, c) == 0) {
            if (MISSING.add(c)) LOG.warn("the title font has no {} ({}): run tools/titles/title_font.py", Character.toString(c), Integer.toHexString(c));
            return null;
        }
        float scale = STBTruetype.stbtt_ScaleForMappingEmToPixels(font, size);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer advance = stack.mallocInt(1), w = stack.mallocInt(1), h = stack.mallocInt(1), left = stack.mallocInt(1), top = stack.mallocInt(1);
            STBTruetype.stbtt_GetCodepointHMetrics(font, c, advance, null);
            ByteBuffer shape = STBTruetype.stbtt_GetCodepointBitmap(font, scale, scale, c, w, h, left, top);
            Glyph glyph;
            if (shape == null) {
                glyph = new Glyph(advance.get(0) * scale, null, null);
            } else {
                int wide = w.get(0), high = h.get(0), pad = Math.max(2, Math.round(size * SOFT * 1.5F)), wide2 = wide + 2 * pad, high2 = high + 2 * pad;
                int[] sharp = new int[wide * high], soft = new int[wide2 * high2];
                for (int i = 0; i < sharp.length; i++) {
                    sharp[i] = shape.get(i) & 0xFF;
                    soft[(i / wide + pad) * wide2 + i % wide + pad] = sharp[i];
                }
                STBTruetype.stbtt_FreeBitmap(shape);
                for (int pass = 0; pass < 3; pass++) blur(soft, wide2, high2, Math.max(1, Math.round(size * SOFT / 2)));
                glyph = new Glyph(advance.get(0) * scale, put(sharp, wide, high, left.get(0), top.get(0)), put(soft, wide2, high2, left.get(0) - pad, top.get(0) - pad));
            }
            GLYPHS.put((long) size << 32 | c, glyph);
            return glyph;
        }
    }

    /** One box blur, across and then down. */
    private static void blur(int[] pixels, int w, int h, int reach) {
        int[] across = new int[pixels.length];
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int sum = 0;
            for (int k = Math.max(0, i - reach); k <= Math.min(w - 1, i + reach); k++) sum += pixels[j * w + k];
            across[j * w + i] = sum / (2 * reach + 1);
        }
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int sum = 0;
            for (int k = Math.max(0, j - reach); k <= Math.min(h - 1, j + reach); k++) sum += across[k * w + i];
            pixels[j * w + i] = sum / (2 * reach + 1);
        }
    }

    /** Finds room on the sheet and puts it there. */
    private static Cell put(int[] alpha, int w, int h, float left, float top) {
        if (sheet == null) {
            sheet = new DynamicTexture(SIDE, SIDE, true);
            sheet.setFilter(true, false);
        }
        NativeImage image = sheet.getPixels();
        if (x + w + 1 > SIDE) {
            x = 0;
            y += row;
            row = 0;
        }
        if (y + h + 1 > SIDE) clear();
        // One pixel of nothing round each, white as all of it is: nothing bleeds in, no dark rim.
        for (int j = 0; j <= h; j++) for (int i = 0; i <= w; i++) {
            image.setPixelRGBA(x + i, y + j, (i < w && j < h ? alpha[j * w + i] : 0) << 24 | 0xFFFFFF);
        }
        sheet.bind();
        image.upload(0, x, y, x, y, Math.min(w + 1, SIDE - x), Math.min(h + 1, SIDE - y), true, false, false, false);
        Cell cell = new Cell(x, y, w, h, left, top);
        x += w + 1;
        row = Math.max(row, h + 1);
        return cell;
    }
}
