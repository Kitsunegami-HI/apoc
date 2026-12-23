package dev.apoc.companion.client.hub;

import dev.apoc.companion.client.OutfitList;
import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The integrated screen (design doc: companions, the integrated screen; the lead: 做一个集成的UI，里面有各种基本状态，组队，
 * 同伴这里的全在里面), on its key ({@link HubKey}), in apoc-ui's skin. Three tabs: the player's status, from the panels the
 * other mods add as it opens (lib 1.25.0 {@link StatusPanelsEvent}: so it needs none of them); his squad; his companions.
 * What the last two show the server sends when it opens and each second while it is open ({@link HubClient}). It pauses
 * nothing; Esc, the inventory key or its own key shut it. The last button's outcome shows at the bottom for a while.
 */
public final class HubScreen extends UiScreen {
    /** The window's size where there is room; it fits 320 × 240 too. */
    static final int WIDTH = 420, HEIGHT = 280;
    /** Ticks between two asks for the view. */
    static final int ASK_TICKS = 20;
    /** How long a button's outcome shows (ms), the last of it fading. */
    static final long NOTICE_MS = 4000, NOTICE_FADE_MS = 600;

    public enum Tab {
        STATUS, SQUAD, COMPANIONS;

        Component title() {
            return Component.translatable("apoc_companion.hub.tab." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** The tab shown last, opened again next time. */
    private static Tab last = Tab.STATUS;

    private final List<StatusPanel> panels;
    private final SquadPane squad = new SquadPane(this);
    private final CompanionsPane companions = new CompanionsPane(this);
    private Tab tab = last;
    private @Nullable Tab laidOut;
    private int ticks;
    private @Nullable Rect noticeBox;
    /** The companions tab's list of outfits, over everything while it is open. */
    private final OutfitList outfits = new OutfitList();
    /** Where the mouse is, also while the list keeps it from what is under it. */
    private int pointerX, pointerY;

    public HubScreen() {
        super(Component.translatable("apoc_companion.hub.title"));
        panels = NeoForge.EVENT_BUS.post(new StatusPanelsEvent()).panels();
        HubClient.ask();
    }

    /** Opened on {@code tab}. */
    public HubScreen(Tab tab) {
        this();
        this.tab = tab;
        last = tab;
    }

    /** Development scenes only: the squad tab's list of whom to invite, or a row of it picked. */
    public void stageInviting() {
        squad.stageInviting();
    }

    public void stagePick(java.util.UUID id) {
        squad.stagePick(id);
    }

    @Override
    protected void init() {
        outfits.shut();
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect content = panel.content();
        int tabHeight = skin.metric(UiSkin.TAB_HEIGHT), line = UiDraw.font().lineHeight + 1;
        TabBar bar = addRenderableWidget(new TabBar(content.top(tabHeight)));
        bar.tabs(java.util.Arrays.stream(Tab.values()).map(Tab::title).toList()).select(tab.ordinal()).onSelect(i -> {
            tab = Tab.values()[i];
            last = tab;
            // The new tab is laid out next frame, not while the tab bar takes the click.
            minecraft.tell(this::rebuildWidgets);
        });
        noticeBox = content.bottom(line);
        Rect area = content.withoutTop(tabHeight + skin.gap()).withoutBottom(line + skin.gap());
        laidOut = tab;
        switch (tab) {
            case STATUS -> addRenderableWidget(new StatusPane(area, panels));
            case SQUAD -> squad.layout(area);
            case COMPANIONS -> companions.layout(area);
        }
        addDrawn((g, mouseX, mouseY, partialTick) -> drawNotice(g));
        addDrawn((g, mouseX, mouseY, partialTick) -> outfits.render(g, pointerX, pointerY));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pointerX = mouseX;
        pointerY = mouseY;
        boolean listed = outfits.isOver(mouseX, mouseY);
        super.render(g, listed ? -1 : mouseX, listed ? -1 : mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return outfits.mouseClicked(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return outfits.mouseReleased() || super.mouseReleased(x, y, button);
    }

    /** A new view from the server. */
    void viewChanged() {
        if (laidOut == Tab.SQUAD) squad.update();
        else if (laidOut == Tab.COMPANIONS) companions.update();
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % ASK_TICKS == 0) HubClient.ask();
        if (laidOut == Tab.STATUS) panels.forEach(StatusPanel::tick);
    }

    @Override
    public void removed() {
        super.removed();
        panels.forEach(StatusPanel::close);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (outfits.keyPressed(key)) return true;
        if (!typing() && HubKey.KEY.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** The last button's outcome, while it is fresh: green done, red not. */
    private void drawNotice(GuiGraphics g) {
        Component notice = HubClient.notice();
        if (notice == null || noticeBox == null) return;
        long age = Util.getMillis() - HubClient.noticeAt();
        if (age > NOTICE_MS) return;
        int alpha = age < NOTICE_MS - NOTICE_FADE_MS ? 255 : (int) (255 * (NOTICE_MS - age) / NOTICE_FADE_MS);
        if (alpha < 8) return;
        int colour = UiSkin.get().colour(HubClient.noticeDone() ? UiSkin.POSITIVE : UiSkin.NEGATIVE) & 0x00FFFFFF | alpha << 24;
        FormattedCharSequence line = UiDraw.ellipsize(UiDraw.font(), notice, noticeBox.width());
        UiDraw.text(g, line, noticeBox.centreX() - UiDraw.font().width(line) / 2, noticeBox.y(), colour);
    }

    // For the panes.

    <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return addRenderableWidget(widget);
    }

    OutfitList outfits() {
        return outfits;
    }

    int pointerX() {
        return pointerX;
    }

    int pointerY() {
        return pointerY;
    }

    void draw(Renderable drawn) {
        addDrawn(drawn);
    }

    /** Lays the tab out again (a pane that changes its widgets: the squad's invitation list). */
    void relayout() {
        minecraft.tell(this::rebuildWidgets);
    }
}
