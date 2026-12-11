package dev.apoc.viewtuner;

import com.google.gson.JsonParseException;
import java.io.IOException;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** The panel, on the left; the game goes on behind it as it looks with what is set. */
public final class TunerScreen extends Screen {
    static final int GAP = 2, HIGH = 16, ROW = 18;
    /** Where the list was scrolled to when the panel was closed. */
    private static double scrolled;

    private Rows rows;
    private int wide;

    public TunerScreen() {
        super(text("title"));
    }

    static Component text(String key, Object... with) {
        return Component.translatable("apoc_viewtuner." + key, with);
    }

    @Override
    protected void init() {
        wide = Mth.clamp(width * 2 / 5, 156, 210);
        int full = wide - 2 * GAP;
        addRenderableWidget(CycleButton.<String>builder(name -> text("view." + (name.isEmpty() ? "none" : name)))
                .withValues(Tuning.VIEWS).withInitialValue(Tuning.chosen())
                .create(GAP, GAP, full, HIGH, text("view"), (button, name) -> {
                    Tuning.choose(name);
                    rows.setScrollAmount(0);
                    rows.fill();
                }));
        addRenderableWidget(CycleButton.onOffBuilder(Tuning.night())
                .create(GAP, GAP + ROW, full, HIGH, text("night"), (button, on) -> Tuning.night(on)));
        int above = height - 2 * ROW, third = (full - 2 * GAP) / 3;
        rows = addRenderableWidget(new Rows(wide, above - GAP - 2 * ROW - GAP, GAP + 2 * ROW));
        rows.fill();
        rows.setScrollAmount(scrolled);
        button(0, above, third, "restore", b -> restore());
        button(1, above, third, "copy", b -> copy());
        button(2, above, third, "paste", b -> paste());
        button(0, above + ROW, third, "export", b -> export());
        button(1, above + ROW, third, "compare", b -> Tuning.comparing(true));
        button(2, above + ROW, third, "close", b -> onClose());
    }

    private void button(int column, int y, int wide, String key, Button.OnPress press) {
        addRenderableWidget(Button.builder(text(key), press).bounds(GAP + column * (wide + GAP), y, wide, HIGH)
                .tooltip(Tooltip.create(text(key + ".tip"))).build());
    }

    /** What the buttons are about: the view that is on, or with none the dark. */
    private static String subject() {
        return Tuning.sheet(Tuning.chosen()) == null ? Tuning.DARKNESS : Tuning.chosen();
    }

    private static Component subjectName() {
        return text(subject().equals(Tuning.DARKNESS) ? "group.night" : "view." + subject());
    }

    private void restore() {
        Tuning.restore(subject());
        rows.fill();
    }

    private void copy() {
        minecraft.keyboardHandler.setClipboard(Tuning.sheet(subject()).text());
        say(text("copied"), subjectName());
    }

    private void paste() {
        try {
            Sheet sheet = Sheet.read(minecraft.keyboardHandler.getClipboard());
            String to = sheet.dark() ? Tuning.DARKNESS : subject();
            if (!sheet.dark() && to.equals(Tuning.DARKNESS)) {
                say(text("paste.failed"), text("paste.no_view"));
                return;
            }
            Tuning.replace(to, sheet);
            rows.fill();
            say(text("pasted"), sheet.dark() ? text("group.night") : subjectName());
        } catch (JsonParseException e) {
            say(text("paste.failed"), text("paste.unreadable"));
        }
    }

    private void export() {
        try {
            say(text("exported"), Component.literal(Tuning.export(subject()).toString()));
        } catch (IOException e) {
            say(text("export.failed"), Component.literal(e.toString()));
        }
    }

    /** Top right, as the chat is under the panel; and in the chat, for later. */
    private void say(Component what, Component more) {
        minecraft.getToasts().addToast(SystemToast.multiline(minecraft, SystemToast.SystemToastId.PERIODIC_NOTIFICATION, what, more));
        minecraft.gui.getChat().addMessage(Component.empty().append(what).append(" ").append(more));
    }

    /** No blur, nothing darkened: what is behind is what it is about. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, wide, height, 0xD0101014);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (ViewTuner.PANEL.matches(key, scan)) {
            onClose();
            return true;
        }
        if (ViewTuner.COMPARE.matches(key, scan)) {
            Tuning.comparing(true);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        Tuning.comparing(false);
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        Tuning.comparing(false);
        return super.mouseReleased(x, y, button);
    }

    @Override
    public void removed() {
        scrolled = rows.getScrollAmount();
        Tuning.comparing(false);
        Tuning.save();
    }
}
