package dev.apoc.guns.client;

import dev.apoc.guns.bench.BenchMenu;
import dev.apoc.guns.bench.Lever;
import dev.apoc.guns.bench.Pressing;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiHost;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** The reloading bench: the rounds, their calibres, what they are made of, the round so far, and the lever. */
public final class BenchScreen extends AbstractContainerScreen<BenchMenu> implements UiHost {
    private static final Rect ROUNDS = new Rect(0, 0, 72, 92), CALIBRES = new Rect(75, 0, 118, 92), MAKES = new Rect(196, 26, 100, 60);
    private static final Rect ROUND = new Rect(172, 98, 124, 36), TRACK = new Rect(172, 138, 124, 9), LEVER = new Rect(172, 151, 124, 22);
    private static final int BRASS = 0xFFC9963C, PRIMER = 0xFFB8BCC4, POWDER = 0xFF4A4A48, LEAD = 0xFFB5613A, GOOD = 0x9060C060, BAD = 0x90D04040;

    private final UiLayer ui = new UiLayer();
    private final Panel panel;
    private ScrollList<BenchMenu.Choice> rounds;
    private ScrollList<BenchMenu.Box> calibres;
    private BenchMenu.Choice shown;
    private boolean held;

    public BenchScreen(BenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = BenchMenu.WIDTH;
        imageHeight = BenchMenu.HEIGHT;
        panel = new Panel(new Rect(0, 0, 0, 0), title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    @Override
    protected void init() {
        super.init();
        // As apoc-raid's screens: the slots lie where the menu has them, and the panel goes around them.
        Rect any = new Rect(0, 0, 1000, 1000);
        Rect content = panel.bounds(any).content();
        int right = any.right() - content.right(), bottom = any.bottom() - content.bottom();
        topPos += (content.y() - bottom) / 2;
        panel.bounds(new Rect(leftPos - content.x(), topPos - content.y(), content.x() + imageWidth + right, content.y() + imageHeight + bottom));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        rounds = addRenderableWidget(new ScrollList<BenchMenu.Choice>(here(ROUNDS)))
                .columns(List.of(ScrollList.Column.text(Component.empty(), 1, BenchScreen::name)))
                .header(false).dimmed(choice -> !choice.open())
                .tooltip(choice -> choice.open() ? List.of() : List.of(Component.translatable("gui.apoc_guns.bench.locked")))
                .emptyText(Component.translatable("gui.apoc_guns.bench.nothing"))
                .onSelect(choice -> press(BenchMenu.ROUND + menu.choices().indexOf(choice)))
                .rows(menu.choices());
        calibres = addRenderableWidget(new ScrollList<BenchMenu.Box>(here(CALIBRES)))
                .columns(List.of(ScrollList.Column.text(Component.empty(), 1, box -> Component.translatable("gui.apoc_guns.run", Loads.name(box.ammo()), box.count()))))
                .header(false)
                .onSelect(box -> press(BenchMenu.CALIBRE + menu.choice().boxes().indexOf(box)));
        shown = null;
    }

    private static Component name(BenchMenu.Choice choice) {
        Component name = RoundTypes.name(choice.round());
        return choice.open() ? name : Component.literal(name.getString()).withColor(UiSkin.get().colour(UiSkin.MUTED));
    }

    private Rect here(Rect rect) {
        return rect.moved(leftPos, topPos);
    }

    private void press(int button) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (shown == menu.choice()) return;
        shown = menu.choice();
        calibres.rows(shown == null ? List.of() : shown.boxes());
    }

    // --- the lever

    private void hold(boolean hold) {
        if (hold == held) return;
        held = hold;
        press(hold ? BenchMenu.HOLD : BenchMenu.LET_GO);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && here(LEVER).contains(x, y)) {
            hold(true);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) hold(false);
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key != GLFW.GLFW_KEY_SPACE) return super.keyPressed(key, scan, modifiers);
        hold(true);
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE) hold(false);
        return super.keyReleased(key, scan, modifiers);
    }

    // --- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (menu.getCarried().isEmpty() && hoveredSlot != null) {
            if (hoveredSlot.hasItem()) ui.itemTooltip(hoveredSlot.getItem(), List.of());
            else if (hoveredSlot.index < Lever.STROKES) ui.tooltip(wanted(hoveredSlot.index));
        }
        ui.render(g, mouseX, mouseY);
    }

    /** What goes into the part slot {@code i}. */
    private List<Component> wanted(int i) {
        List<Component> lines = new ArrayList<>(List.of(Component.translatable("gui.apoc_guns.bench.part." + i)));
        if (menu.choice() == null) return lines;
        Pressing.Part part = menu.choice().parts().get(i);
        for (ItemStack stack : part.of().getItems()) lines.add(Component.translatable("gui.apoc_guns.run", stack.getHoverName(), part.count()).withColor(UiSkin.get().tooltipColour(UiSkin.MUTED)));
        return lines;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, UiSkin.get().colour(UiSkin.BACKDROP));
        renderBg(g, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        panel.render(g, mouseX, mouseY, partialTick);
        for (Slot slot : menu.slots) {
            UiDraw.sprite(g, slot == hoveredSlot ? UiSprites.SLOT_HOVER : UiSprites.SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, BenchMenu.SLOT, BenchMenu.SLOT);
            if (slot.index >= Lever.STROKES || slot.hasItem() || menu.choice() == null) continue;
            ItemStack[] items = menu.choice().parts().get(slot.index).of().getItems();
            if (items.length == 0) continue;
            g.renderFakeItem(items[0], leftPos + slot.x, topPos + slot.y);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200); // over the item, dimming it
            g.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0xA0202024);
            g.pose().popPose();
        }
        round(g, here(ROUND));
        Rect track = here(TRACK);
        UiDraw.sprite(g, UiSprites.PROGRESS_TRACK, track);
        Rect in = track.inset(1);
        zone(g, in, Lever.GOOD, Lever.HARD, GOOD);
        if (menu.stroke() == Lever.PRIMER) zone(g, in, Lever.HARD, Lever.LENGTH, BAD);
        int needle = in.x() + Math.round((in.width() - 2) * Math.min(1, (menu.at() + (menu.at() > 0 ? partialTick : 0)) / Lever.LENGTH));
        g.fill(needle, in.y(), needle + 2, in.bottom(), skin.colour(UiSkin.TITLE));
        Rect lever = here(LEVER);
        boolean ready = menu.ready();
        UiDraw.sprite(g, !ready ? UiSprites.BUTTON_DISABLED : held ? UiSprites.BUTTON_PRESSED : lever.contains(mouseX, mouseY) ? UiSprites.BUTTON_HOVER : UiSprites.BUTTON, lever);
        Component label = Component.translatable(ready ? "gui.apoc_guns.bench.stroke." + Math.min(menu.stroke(), Lever.STROKES - 1) : "gui.apoc_guns.bench.lever");
        UiDraw.textIn(g, label, lever.inset(4, 0), skin.colour(ready ? UiSkin.BUTTON_TEXT : UiSkin.BUTTON_TEXT_DISABLED), UiDraw.Align.CENTRE);
        if (menu.choice() == null) return;
        Rect makes = here(MAKES);
        UiDraw.textIn(g, name(menu.choice()), makes.top(10), skin.colour(UiSkin.BODY));
        if (menu.box() == null) return;
        UiDraw.textIn(g, Loads.name(menu.box().ammo()), makes.withoutTop(12).top(10), skin.colour(UiSkin.BODY));
        UiDraw.textIn(g, Component.translatable("gui.apoc_guns.bench.makes", Lever.made(menu.box().count(), menu.well())), makes.withoutTop(28).top(10), skin.colour(menu.well() > 0 ? UiSkin.POSITIVE : UiSkin.BODY));
    }

    private static void zone(GuiGraphics g, Rect track, int from, int to, int colour) {
        g.fill(track.x() + track.width() * from / Lever.LENGTH, track.y(), track.x() + track.width() * to / Lever.LENGTH, track.bottom(), colour);
    }

    /** The round, cut open: what is in it so far, and what is being put in coming up. */
    private void round(GuiGraphics g, Rect in) {
        UiDraw.inset(g, in);
        int x = in.x() + 12, y = in.y() + 9, h = in.height() - 18;
        part(g, 0, x, y, 70, h, BRASS);
        part(g, 2, x + 9, y + 3, 57, h - 6, POWDER);
        part(g, 1, x, y + h / 2 - 3, 6, 6, PRIMER);
        part(g, 3, x + 68, y + 2, 32, h - 4, LEAD);
    }

    private void part(GuiGraphics g, int stroke, int x, int y, int width, int height, int colour) {
        float there = menu.stroke() > stroke ? 1 : menu.stroke() == stroke ? menu.at() / (float) Lever.LENGTH : 0;
        g.fill(x, y, x + width, y + height, 0xFF202226);
        if (there > 0) g.fill(x + 1, y + 1, x + width - 1, y + height - 1, colour & 0xFFFFFF | Math.round(255 * Math.max(0.15F, there)) << 24);
        g.renderOutline(x, y, width, height, 0xFF0C0D10);
    }

    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
