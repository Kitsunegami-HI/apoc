package dev.apoc.fx.client.title;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.FxClock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

/**
 * The title cards on the screen. Those of the HUD come one after another: the next waits until the last is gone, and while a
 * screen is open, a shot or a cover hides the HUD, or nobody could read it, time stands still for them. They are only
 * something to see: no key, no click and no look of the player is touched. Those over everything show at once.
 *
 * <p>A card's characters come one after another out of a blur, move apart a little as long as it stays, and go back into it
 * in no order. One of the HUD hangs a little behind as the player looks about.
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class Titles {
    /** Ticks: one character's coming, from one to the next, at the most from the first to the last; going; between two cards. */
    private static final float IN = 18, NEXT = 1.7F, SPREAD_MOST = 34, OUT = 16, OUT_SPREAD = 12, BETWEEN = 16;
    /** How much wider the room between characters is at the end. */
    private static final float WIDENS = 0.35F;
    /** How much bigger what is written downwards is: it has the height of the screen to itself. */
    private static final float DOWNWARDS = 1.22F;
    private static final int INK = 0xF6EFE0, SHADE = 0x07060B, SPARK = 0xC9A6FF;
    /** In front of the cover ({@code FxClientEvents}), within the GUI's depth. */
    private static final float OVER_Z = 9500;
    /** The middle of a character over its line, and the top of its square, in shares of its size. */
    private static final float MIDDLE = 0.38F, TOP = 0.88F, LATIN_MIDDLE = 0.33F;
    /** How far a card hangs behind for every degree turned, and at most, in shares of the screen's height; how fast it catches up. */
    private static final float LAG = 0.0011F, LAG_MOST = 0.014F, CATCH_UP = 5;

    private static final class Playing {
        final TitleCard card;
        private double start = FxClock.now();
        private @Nullable Double stopped;

        Playing(TitleCard card) {
            this.card = card;
        }

        double age() {
            return stopped != null ? stopped : FxClock.now() - start;
        }

        void stop(boolean stop) {
            if (stop && stopped == null) stopped = age();
            else if (!stop && stopped != null) {
                start = FxClock.now() - stopped;
                stopped = null;
            }
        }

        boolean over() {
            return age() >= total(card);
        }
    }

    private static final Deque<TitleCard> WAITING = new ArrayDeque<>();
    private static final List<Playing> OVER = new ArrayList<>();
    private static @Nullable Playing hud;
    /** Where the player looked, catching up with where they look. */
    private static float yaw, pitch;
    private static long lastFrame;

    private Titles() {}

    public static void play(ResourceLocation id) {
        TitleCard card = TitleCards.get(id);
        if (card == null) return;
        if (card.over()) OVER.add(new Playing(card));
        else WAITING.add(card);
    }

    public static void clear() {
        WAITING.clear();
        OVER.clear();
        hud = null;
    }

    /** Ticks a card takes, from nothing to nothing. */
    public static float total(TitleCard card) {
        return coming(card) + card.seconds() * 20 + OUT + OUT_SPREAD;
    }

    private static float coming(TitleCard card) {
        return IN + Math.min(SPREAD_MOST, NEXT * count(card));
    }

    private static int count(TitleCard card) {
        int n = 0;
        for (TitleCard.Line line : card.lines()) n += line.style().isEmpty() ? 6 : line.text().length();
        return n;
    }

    /** At the end of a tick; {@code shows} is whether the HUD does. */
    public static void tick(boolean shows) {
        boolean stands = !shows || Minecraft.getInstance().screen != null;
        if (hud != null) {
            hud.stop(stands);
            if (hud.age() >= total(hud.card) + BETWEEN) hud = null;
        }
        if (hud == null && !stands && !WAITING.isEmpty()) hud = new Playing(WAITING.poll());
        OVER.removeIf(Playing::over);
        if (hud == null && OVER.isEmpty() && WAITING.isEmpty()) TitleFont.free();
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        // Under all there is to read or to aim with.
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ApocFx.id("titles"), (g, delta) -> {
            if (hud != null && !hud.over() && !Minecraft.getInstance().options.hideGui) draw(g, hud.card, (float) hud.age(), behind());
        });
    }

    /** Draws those over everything, after the cover. */
    public static void drawOver(GuiGraphics g) {
        if (OVER.isEmpty()) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, OVER_Z);
        for (Playing one : OVER) if (!one.over()) draw(g, one.card, (float) one.age(), new float[2]);
        g.pose().popPose();
    }

    /** Draws a card as it is {@code age} ticks after it began ({@link #total}), for a screen that shows some of its own. */
    public static void draw(GuiGraphics g, ResourceLocation id, float age) {
        TitleCard card = TitleCards.get(id);
        if (card != null && age > 0 && age < total(card)) draw(g, card, age, new float[2]);
    }

    /** Ticks the card of that id takes; 0 if no pack has it. */
    public static float total(ResourceLocation id) {
        TitleCard card = TitleCards.get(id);
        return card == null ? 0 : total(card);
    }

    /** How far the HUD's cards hang behind the look of this frame, in shares of the screen's height: to the right and down. */
    private static float[] behind() {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        long now = System.nanoTime();
        float passed = (now - lastFrame) / 1e9F, left = passed > 0.5F ? 0 : (float) Math.exp(-passed * CATCH_UP);
        lastFrame = now;
        yaw = camera.getYRot() + Mth.wrapDegrees(yaw - camera.getYRot()) * left;
        pitch = camera.getXRot() + (pitch - camera.getXRot()) * left;
        return new float[] {hang(Mth.wrapDegrees(yaw - camera.getYRot())), hang(pitch - camera.getXRot())};
    }

    private static float hang(float degrees) {
        return LAG_MOST * (float) Math.tanh(degrees * LAG / LAG_MOST);
    }

    // ---- where everything goes, in the window's own pixels ----

    /** A character or a picture: its four corners, from the top left one clockwise, and the same of its soft one. */
    private record Mark(float[] sharp, @Nullable float[] soft, TitleFont.Cell cell, TitleFont.Cell softCell, int order, float strength) {}

    private record Picture(ResourceLocation image, float x, float y, float w, float h, int order) {}

    /** A hair's line, from its middle {@code half} both ways, down or across. */
    private record Hair(float x, float y, float half, boolean down, int order) {}

    private static final class Layout {
        final List<Mark> marks = new ArrayList<>();
        final List<Picture> pictures = new ArrayList<>();
        final List<Hair> hairs = new ArrayList<>();
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        int order;

        void reach(float x0, float y0, float x1, float y1) {
            left = Math.min(left, x0);
            top = Math.min(top, y0);
            right = Math.max(right, x1);
            bottom = Math.max(bottom, y1);
        }
    }

    /** One character of a line. */
    private record Letter(int c, int size, float strength, TitleFont.Glyph glyph) {
        /** Written upright in a line that goes down; what is not Chinese or Japanese lies on its side there. */
        boolean upright() {
            return c >= 0x2E80;
        }

        float advance(boolean vertical) {
            return vertical && upright() && glyph.sharp() != null ? size : glyph.advance();
        }
    }

    private static List<Letter> letters(TitleCard.Line line, float em) {
        TitleCard.Style style = line.style().orElseThrow();
        List<Letter> letters = new ArrayList<>();
        boolean small = false;
        for (int c : line.text().codePoints().toArray()) {
            if (c == '{' || c == '}') {
                small = c == '{';
                continue;
            }
            int size = Math.max(9, Math.round(em * (small ? 0.52F : 1)));
            TitleFont.Glyph glyph = TitleFont.glyph(c, size);
            if (glyph != null) letters.add(new Letter(c, size, style.strength * (small ? 0.75F : 1), glyph));
        }
        return letters;
    }

    private static float length(List<Letter> letters, float room, boolean vertical) {
        float sum = 0;
        for (Letter letter : letters) sum += letter.advance(vertical) + room;
        return letters.isEmpty() ? 0 : sum - room;
    }

    private static Layout layout(TitleCard card, int w, int h, float wider) {
        Layout out = new Layout();
        record Set(TitleCard.Line line, List<Letter> letters, float thick, float before, float room, float length) {}
        List<Set> lines = new ArrayList<>();
        float thick = 0;
        for (TitleCard.Line line : card.lines()) {
            Set set;
            if (line.image().isPresent()) {
                float high = line.size() * h;
                set = new Set(line, List.of(), high, 0.02F * h, 0, high * ratio(line.image().get()));
            } else if (line.rule()) {
                set = new Set(line, List.of(), 1, 0.022F * h, 0, line.size() * h);
            } else {
                TitleCard.Style style = line.style().orElseThrow();
                float size = Math.max(9, style.size * h * line.size() * (card.vertical() ? DOWNWARDS : 1));
                List<Letter> letters = letters(line, size);
                float room = size * style.tracking * (1 + wider);
                set = new Set(line, letters, size, size * style.before, room, length(letters, room, card.vertical()));
            }
            lines.add(set);
            thick += set.thick + (lines.size() > 1 ? set.before : 0);
        }
        float x = card.at().x() * w, middle = card.at().y() * h;
        // Across the lines: down the screen, or from the right to the left.
        float across = card.vertical() ? switch (card.align()) {
            case LEFT -> x + thick;
            case CENTER -> x + thick / 2;
            case RIGHT -> x;
        } : middle - thick / 2;
        for (int i = 0; i < lines.size(); i++) {
            Set set = lines.get(i);
            float gap = i == 0 ? 0 : set.before;
            if (card.vertical()) {
                across -= gap;
                if (set.line.rule()) {
                    out.hairs.add(new Hair(across - set.thick / 2, middle, set.length / 2, true, out.order));
                    out.order += 6;
                } else {
                    column(out, set.letters, across - set.thick / 2, middle - set.length / 2, set.room);
                }
                out.reach(across - set.thick, middle - set.length / 2, across, middle + set.length / 2);
                across -= set.thick;
            } else {
                across += gap;
                float from = switch (card.align()) {
                    case LEFT -> x;
                    case CENTER -> x - set.length / 2;
                    case RIGHT -> x - set.length;
                };
                if (set.line.image().isPresent()) {
                    out.pictures.add(new Picture(set.line.image().get(), from, across, set.length, set.thick, out.order));
                    out.order += 6;
                } else if (set.line.rule()) {
                    out.hairs.add(new Hair(from + set.length / 2, across + set.thick / 2, set.length / 2, false, out.order));
                    out.order += 6;
                } else {
                    row(out, set.letters, from, across + set.thick / 2, set.room);
                }
                out.reach(from, across, from + set.length, across + set.thick);
                across += set.thick;
            }
        }
        return out;
    }

    private static void row(Layout out, List<Letter> letters, float pen, float middle, float room) {
        for (Letter letter : letters) {
            TitleFont.Glyph glyph = letter.glyph;
            if (glyph.sharp() != null) {
                float base = middle + MIDDLE * letter.size;
                out.marks.add(new Mark(upright(glyph.sharp(), pen, base), upright(glyph.soft(), pen, base), glyph.sharp(), glyph.soft(), out.order, letter.strength));
            }
            out.order++;
            pen += letter.advance(false) + room;
        }
    }

    private static void column(Layout out, List<Letter> letters, float middle, float pen, float room) {
        for (Letter letter : letters) {
            TitleFont.Glyph glyph = letter.glyph;
            if (glyph.sharp() != null) {
                float[] sharp, soft;
                if (letter.upright()) {
                    float from = middle - glyph.advance() / 2, base = pen + TOP * letter.size;
                    sharp = upright(glyph.sharp(), from, base);
                    soft = upright(glyph.soft(), from, base);
                } else {
                    float base = middle - LATIN_MIDDLE * letter.size;
                    sharp = onItsSide(glyph.sharp(), base, pen);
                    soft = onItsSide(glyph.soft(), base, pen);
                }
                out.marks.add(new Mark(sharp, soft, glyph.sharp(), glyph.soft(), out.order, letter.strength));
            }
            out.order++;
            pen += letter.advance(true) + room;
        }
    }

    private static float[] upright(TitleFont.Cell cell, float pen, float base) {
        float x0 = pen + cell.left(), y0 = base + cell.top(), x1 = x0 + cell.w(), y1 = y0 + cell.h();
        return new float[] {x0, y0, x1, y0, x1, y1, x0, y1};
    }

    /** Turned a quarter clockwise: its line goes down at {@code base}, its top is on the right. */
    private static float[] onItsSide(TitleFont.Cell cell, float base, float pen) {
        float x0 = base - cell.top(), y0 = pen + cell.left(), x1 = x0 - cell.h(), y1 = y0 + cell.w();
        return new float[] {x0, y0, x0, y1, x1, y1, x1, y0};
    }

    // ---- drawing ----

    private static void draw(GuiGraphics g, TitleCard card, float age, float[] behind) {
        Window window = Minecraft.getInstance().getWindow();
        int w = window.getWidth(), h = window.getHeight();
        float total = total(card), coming = coming(card), going = total - OUT - OUT_SPREAD;
        float wider = WIDENS * age / total;
        int edition = TitleFont.edition();
        Layout layout = layout(card, w, h, wider);
        // The sheet was full, and begun again in the middle of it.
        if (edition != TitleFont.edition()) layout = layout(card, w, h, wider);

        g.flush();
        g.pose().pushPose();
        float scale = (float) (1 / window.getGuiScale());
        g.pose().scale(scale, scale, 1);
        g.pose().translate(behind[0] * h, behind[1] * h, 0);
        Matrix4f pose = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        float step = (coming - IN) / Math.max(1, layout.order);
        if (!card.over()) dim(pose, layout, h, smooth(age / coming) * (1 - smooth((age - going) / (OUT + OUT_SPREAD))));
        side(pose, card, layout, h, age, coming, going);
        for (Hair hair : layout.hairs) hair(pose, hair, h, age - step * hair.order, IN * 1.8F, age - going);
        for (Picture picture : layout.pictures) picture(pose, picture, age - step * picture.order, age - going);
        if (!layout.marks.isEmpty()) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TitleFont.texture());
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int pass = 0; pass < 2; pass++) for (Mark mark : layout.marks) {
                float in = smooth((age - step * mark.order) / IN), out = smooth((age - going - OUT_SPREAD * scatter(mark.order)) / OUT);
                float there = in * (1 - out), rise = (1 - in) * 0.012F * h - out * 0.006F * h;
                if (there <= 0) continue;
                if (pass == 0) {
                    for (int k = 0; k < 3; k++) quad(buffer, pose, mark.soft, mark.softCell, rise, SHADE, 0.8F * there);
                } else {
                    // Out of a blur, and back: the soft one first, the sharp one late.
                    float focus = smooth(there * 1.6F - 0.6F);
                    quad(buffer, pose, mark.soft, mark.softCell, rise, mixed(SPARK, INK, there), (1 - focus) * Math.min(1, there * 2) * mark.strength);
                    quad(buffer, pose, mark.sharp, mark.cell, rise, INK, focus * mark.strength);
                }
            }
            end(buffer);
        }
        RenderSystem.enableDepthTest();
        g.pose().popPose();
    }

    /** It gets a little darker behind a card of the HUD, with no edge to it: snow and fog are as light as the letters. */
    private static void dim(Matrix4f pose, Layout layout, int h, float much) {
        if (much <= 0 || layout.right < layout.left) return;
        float out = 0.11F * h;
        float[] x = {layout.left - out, layout.left, layout.right, layout.right + out}, y = {layout.top - out, layout.top, layout.bottom, layout.bottom + out};
        int dark = argb(SHADE, 0.30F * much), none = argb(SHADE, 0);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            // Each corner square is cut from its inner corner outwards, or it would be a step brighter along the cut.
            boolean other = (i == 0) != (j == 0);
            int[][] corners = {{i, j}, {i, j + 1}, {i + 1, j + 1}, {i + 1, j}};
            for (int k : other ? new int[] {0, 1, 3, 1, 2, 3} : new int[] {0, 1, 2, 0, 2, 3}) {
                int a = corners[k][0], b = corners[k][1];
                buffer.addVertex(pose, x[a], y[b], 0).setColor((a == 1 || a == 2) && (b == 1 || b == 2) ? dark : none);
            }
        }
        end(buffer);
    }

    /** A hair's line along the outer side of a card of the HUD. */
    private static void side(Matrix4f pose, TitleCard card, Layout layout, int h, float age, float coming, float going) {
        if (card.over() || layout.marks.isEmpty()) return;
        float out = 0.014F * h;
        hair(pose, new Hair(card.align() == TitleCard.Align.RIGHT ? layout.right + out : layout.left - out, (layout.top + layout.bottom) / 2,
                (layout.bottom - layout.top) / 2 + 0.006F * h, true, 0), h, age, coming * 0.8F, age - going);
    }

    /** It grows from its middle in {@code ticks}, a spark at each end, and shrinks. */
    private static void hair(Matrix4f pose, Hair hair, int h, float age, float ticks, float going) {
        float half = hair.half * smooth(age / ticks) * (1 - smooth(going / (OUT + OUT_SPREAD)));
        if (half <= 0) return;
        float wide = Math.max(1, Math.round(h / 900F)), spark = Mth.clamp(1 - Math.max(0, age - ticks * 0.7F) / (ticks * 0.75F), 0, 1), tail = Math.min(half, 0.03F * h);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bar(buffer, pose, hair, -wide, 2 * wide, -half, half, argb(SHADE, 0.35F), argb(SHADE, 0.35F));
        bar(buffer, pose, hair, 0, wide, -half, half, argb(INK, 0.7F), argb(INK, 0.7F));
        bar(buffer, pose, hair, -wide, 2 * wide, -half, tail - half, argb(SPARK, spark), argb(SPARK, 0));
        bar(buffer, pose, hair, -wide, 2 * wide, half - tail, half, argb(SPARK, 0), argb(SPARK, spark));
        end(buffer);
    }

    /** A strip of it, from {@code a0} to {@code a1} across it and from {@code b0} to {@code b1} along it, from one colour to another. */
    private static void bar(BufferBuilder buffer, Matrix4f pose, Hair hair, float a0, float a1, float b0, float b1, int from, int to) {
        float x = hair.x, y = hair.y;
        if (hair.down) {
            buffer.addVertex(pose, x + a0, y + b0, 0).setColor(from);
            buffer.addVertex(pose, x + a0, y + b1, 0).setColor(to);
            buffer.addVertex(pose, x + a1, y + b1, 0).setColor(to);
            buffer.addVertex(pose, x + a1, y + b0, 0).setColor(from);
        } else {
            buffer.addVertex(pose, x + b0, y + a0, 0).setColor(from);
            buffer.addVertex(pose, x + b0, y + a1, 0).setColor(from);
            buffer.addVertex(pose, x + b1, y + a1, 0).setColor(to);
            buffer.addVertex(pose, x + b1, y + a0, 0).setColor(to);
        }
    }

    /** A picture comes from its left to its right, and goes all at once. */
    private static void picture(Matrix4f pose, Picture picture, float age, float going) {
        float in = Mth.clamp(age / (IN * 1.8F), 0, 1), out = smooth(going / (OUT + OUT_SPREAD));
        if (in <= 0 || out >= 1) return;
        var texture = Minecraft.getInstance().getTextureManager().getTexture(picture.image);
        texture.setFilter(true, false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture.getId());
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int strips = 32;
        for (int i = 0; i < strips; i++) {
            float u0 = i / (float) strips, u1 = (i + 1) / (float) strips;
            int a = argb(0xFFFFFF, edge(in, u0) * (1 - out)), b = argb(0xFFFFFF, edge(in, u1) * (1 - out));
            float x0 = picture.x + picture.w * u0, x1 = picture.x + picture.w * u1, y0 = picture.y, y1 = picture.y + picture.h;
            buffer.addVertex(pose, x0, y0, 0).setUv(u0, 0).setColor(a);
            buffer.addVertex(pose, x0, y1, 0).setUv(u0, 1).setColor(a);
            buffer.addVertex(pose, x1, y1, 0).setUv(u1, 1).setColor(b);
            buffer.addVertex(pose, x1, y0, 0).setUv(u1, 0).setColor(b);
        }
        end(buffer);
    }

    /** How much of a picture shows at {@code u}, {@code in} of the way through its coming: a soft edge goes over it. */
    private static float edge(float in, float u) {
        return smooth((in * 1.5F - u) / 0.5F);
    }

    /** The width of a picture to its height. */
    private static float ratio(ResourceLocation image) {
        return PictureSizes.ratio(image);
    }

    private static void quad(BufferBuilder buffer, Matrix4f pose, float[] at, TitleFont.Cell cell, float down, int rgb, float alpha) {
        int colour = argb(rgb, alpha);
        if (colour >>> 24 == 0) return;
        float u0 = TitleFont.u(cell.u()), v0 = TitleFont.u(cell.v()), u1 = TitleFont.u(cell.u() + cell.w()), v1 = TitleFont.u(cell.v() + cell.h());
        // Against the clock, as the GUI's are.
        buffer.addVertex(pose, at[0], at[1] + down, 0).setUv(u0, v0).setColor(colour);
        buffer.addVertex(pose, at[6], at[7] + down, 0).setUv(u0, v1).setColor(colour);
        buffer.addVertex(pose, at[4], at[5] + down, 0).setUv(u1, v1).setColor(colour);
        buffer.addVertex(pose, at[2], at[3] + down, 0).setUv(u1, v0).setColor(colour);
    }

    private static void end(BufferBuilder buffer) {
        MeshData mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static int argb(int rgb, float alpha) {
        return Mth.clamp(Math.round(alpha * 255), 0, 255) << 24 | rgb;
    }

    private static int mixed(int from, int to, float much) {
        return net.minecraft.util.FastColor.ARGB32.lerp(Mth.clamp(much, 0, 1), from, to) & 0xFFFFFF;
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 0 to 1, different for neighbours, the same each time. */
    private static float scatter(int order) {
        return Mth.frac(order * 0.61803399F);
    }
}
