package dev.apoc.companion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.render.CompanionModels;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The list that opens under a "change outfit" button: the outfits she has ({@link CompanionModels#outfits}), as hers are
 * called, the one she has on marked. A click on one puts it on her; any click, or Esc, shuts the list. It lies over the
 * rest of its screen, over the button where there is no room under it: the screen draws it after its widgets, and hands
 * it the mouse and Esc before them.
 */
public final class OutfitList {
    /** A row's height, the space between the frame and the rows, and before and after a name. */
    private static final int ROW = 14, FRAME = 4, PAD = 5;
    /** How far it is drawn over the screen: over the items in its slots and their counts (300), under one carried and tooltips. */
    private static final int RAISED = 340;

    /** What it was opened with; null while it is shut. */
    private @Nullable Open open;
    /** A press it took: its release is its own too, not the slot's under it. */
    private boolean pressed;

    private record Open(Rect box, String who, List<Outfit> outfits, Supplier<Outfit> worn, Consumer<Outfit> pick) {
        Rect row(int i) {
            return box.inset(FRAME).withoutTop(i * ROW).top(ROW);
        }
    }

    /**
     * Opens under {@code button} for {@code character}, who wears {@code worn}; over it, from {@code above} rightwards, where
     * there is no room under it. Shuts if it is open.
     */
    public void toggle(Rect button, int above, ResourceLocation character, Supplier<Outfit> worn, Consumer<Outfit> pick) {
        if (open != null) {
            open = null;
            return;
        }
        String who = character.getPath();
        List<Outfit> outfits = CompanionModels.outfits(character);
        int width = button.width();
        for (Outfit o : outfits) width = Math.max(width, UiDraw.font().width(o.label(who)) + 2 * (FRAME + PAD));
        int height = outfits.size() * ROW + 2 * FRAME;
        Window screen = Minecraft.getInstance().getWindow();
        boolean under = button.bottom() + height <= screen.getGuiScaledHeight();
        int x = Math.max(0, Math.min(under ? button.x() : above, screen.getGuiScaledWidth() - width));
        int y = under ? button.bottom() : Math.max(0, button.y() - height);
        open = new Open(new Rect(x, y, width, height), who, outfits, worn, pick);
    }

    public void shut() {
        open = null;
    }

    public boolean isOver(double x, double y) {
        return open != null && open.box.contains(x, y);
    }

    public void render(GuiGraphics g, int mouseX, int mouseY) {
        if (open == null) return;
        UiSkin skin = UiSkin.get();
        g.pose().pushPose();
        g.pose().translate(0, 0, RAISED);
        UiDraw.panel(g, open.box);
        Outfit worn = open.worn.get();
        for (int i = 0; i < open.outfits.size(); i++) {
            Outfit outfit = open.outfits.get(i);
            Rect row = open.row(i);
            Component name = outfit.label(open.who);
            UiDraw.sprite(g, outfit == worn ? UiSprites.ROW_SELECTED : row.contains(mouseX, mouseY) ? UiSprites.ROW_HOVER
                    : i % 2 == 1 ? UiSprites.ROW_ALT : UiSprites.ROW, row);
            UiDraw.textIn(g, name, row.inset(PAD, 0), skin.colour(UiSkin.BODY));
        }
        g.pose().popPose();
    }

    /** Whether it took the click: any while it is open. */
    public boolean mouseClicked(double x, double y, int button) {
        if (open == null) return false;
        Open was = open;
        open = null;
        pressed = true;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
        for (int i = 0; i < was.outfits.size(); i++) {
            if (was.row(i).contains(x, y)) was.pick.accept(was.outfits.get(i));
        }
        return true;
    }

    /** Whether the release is that of a click it took. */
    public boolean mouseReleased() {
        boolean was = pressed;
        pressed = false;
        return was;
    }

    /** Whether it took the key: Esc while it is open. */
    public boolean keyPressed(int key) {
        if (open == null || key != InputConstants.KEY_ESCAPE) return false;
        open = null;
        return true;
    }
}
