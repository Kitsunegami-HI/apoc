package dev.apoc.medical.client;

import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.net.BodyState;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * The seven parts one under another: each one's name, how much of it is left and the marks of its wounds. A click picks
 * the part, as on the {@link BodyFigure}.
 */
final class PartList extends AbstractWidget {
    /** Space at the ends of a row and between what is in it; the bar's height; the marks a row has room for. */
    private static final int PAD = 6, GAP = 5, BAR = 5, MARKS = 3;
    private static final int MARK = 7, MARK_STEP = 8;
    /** The bar at its longest and shortest. */
    private static final int BAR_LONG = 48, BAR_SHORT = 18;

    private final Supplier<BodyState> state;
    private final Supplier<Part> picked;
    private final Consumer<Part> pick;

    PartList(Rect r, Supplier<BodyState> state, Supplier<Part> picked, Consumer<Part> pick) {
        super(r.x(), r.y(), r.width(), r.height(), Component.empty());
        this.state = state;
        this.picked = picked;
        this.pick = pick;
    }

    private static int nameWidth() {
        int widest = 0;
        for (Part p : Part.ALL) widest = Math.max(widest, UiDraw.font().width(BodyFigure.name(p)));
        return widest;
    }

    /** How wide to make it: with the longest bar, or a shorter one if that is more than {@code room}. */
    static int width(int room) {
        int rest = PAD + nameWidth() + GAP + GAP + MARKS * MARK_STEP + PAD / 2;
        return rest + Math.max(BAR_SHORT, Math.min(BAR_LONG, room - rest));
    }

    private Rect rowOf(Part part) {
        int height = getHeight() / Part.COUNT;
        return new Rect(getX(), getY() + part.ordinal() * height, getWidth(), height);
    }

    private @Nullable Part partAt(double x, double y) {
        for (Part p : Part.ALL) if (rowOf(p).contains(x, y)) return p;
        return null;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        BodyState body = state.get();
        Part hovered = isHovered() ? partAt(mouseX, mouseY) : null;
        int names = nameWidth();
        for (Part p : Part.ALL) {
            Rect row = rowOf(p);
            UiDraw.sprite(g, p == picked.get() ? UiSprites.ROW_SELECTED : p == hovered ? UiSprites.ROW_HOVER : UiSprites.ROW, row);
            Rect in = row.inset(PAD, 0, PAD / 2, 1);
            BodyState.PartState part = body == null ? null : body.parts().get(p.ordinal());
            boolean well = part == null || part.hp() >= part.max() && part.wounds().isEmpty();
            UiDraw.textIn(g, BodyFigure.name(p), in.left(names), skin.colour(well && p != picked.get() ? UiSkin.MUTED : UiSkin.BODY));
            if (part == null) continue;
            health(g, in.withoutLeft(names + GAP).withoutRight(MARKS * MARK_STEP + GAP).middle(BAR), part, p == Part.CHEST && body.down().lethal());
            List<HudMath.Mark> marks = HudMath.marks(part, MARKS);
            for (int i = 0; i < marks.size(); i++) {
                HudMath.Mark m = marks.get(i);
                BodyHud.mark(g, Minecraft.getInstance().getGuiSprites(), m.injury(), m.treated(),
                        in.right() - (MARKS - i) * MARK_STEP, in.centreY() - MARK / 2);
            }
        }
    }

    /** A part's health as a bar in the colour the HUD gives it, lit along the top. */
    static void health(GuiGraphics g, Rect bar, BodyState.PartState part, boolean lethal) {
        UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, bar);
        Rect in = bar.inset(1);
        Rect left = in.left(Math.round(in.width() * Math.max(0, Math.min(1, part.hp() / Math.max(part.max(), 1e-3f)))));
        int colour = HudMath.partColor(part, lethal, MedicalClientConfig.bodyHudColorBlind());
        UiDraw.fill(g, left, colour);
        UiDraw.fill(g, left.top(1), HudMath.lerp(colour, 0xFFFFFFFF, 0.4f));
        UiDraw.fill(g, left.bottom(1), HudMath.lerp(colour, 0xFF000000, 0.15f));
    }

    @Override
    public void onClick(double x, double y) {
        Part part = partAt(x, y);
        if (part != null) pick.accept(part);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
