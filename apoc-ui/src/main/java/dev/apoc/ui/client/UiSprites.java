package dev.apoc.ui.client;

import java.util.List;

/**
 * The sprites the widgets draw, each skin's own: {@code assets/<namespace>/textures/gui/sprites/skin/<skin>/<name>.png}
 * in the GUI atlas ({@link dev.apoc.ui.Skins}), nine-slice ones with a {@code .png.mcmeta} saying their border
 * (vanilla's {@code gui.scaling}). The names and sizes are those of art's style samples for #133, so a style drops in as
 * it is; a resource pack replaces pictures and mcmeta together. A skin without one of them draws the default skin's.
 * The README lists each sprite's size and border.
 */
public final class UiSprites {
    /** A screen's window. 32 × 32, border 8. */
    public static final UiSprite PANEL = sprite("panel");
    /** The strip at the top of a panel for the title. 32 × 16, border 4. */
    public static final UiSprite TITLE = sprite("title");
    /** The close button, 11 × 11. */
    public static final UiSprite CLOSE = sprite("close");
    public static final UiSprite CLOSE_HOVER = sprite("close_hover");
    public static final UiSprite CLOSE_PRESSED = sprite("close_pressed");
    /** Buttons. 32 × 16, border 4. */
    public static final UiSprite BUTTON = sprite("button");
    public static final UiSprite BUTTON_HOVER = sprite("button_hover");
    public static final UiSprite BUTTON_PRESSED = sprite("button_pressed");
    public static final UiSprite BUTTON_DISABLED = sprite("button_disabled");
    /** Tabs. 32 × 15, border 4. */
    public static final UiSprite TAB = sprite("tab");
    public static final UiSprite TAB_HOVER = sprite("tab_hover");
    public static final UiSprite TAB_SELECTED = sprite("tab_selected");
    /** A sunken area inside a panel: a list, a details pane. 16 × 16, border 4. */
    public static final UiSprite INSET = sprite("inset");
    /** List rows (each draws its own bottom divider). 32 × 20, border 3. */
    public static final UiSprite ROW = sprite("row");
    public static final UiSprite ROW_ALT = sprite("row_alt");
    public static final UiSprite ROW_HOVER = sprite("row_hover");
    public static final UiSprite ROW_SELECTED = sprite("row_selected");
    public static final UiSprite ROW_DISABLED = sprite("row_disabled");
    /** A scrollbar's track and thumb. 6 × 16, border 2. */
    public static final UiSprite SCROLL_TRACK = sprite("scroll_track");
    public static final UiSprite SCROLLER = sprite("scroller");
    /** Item slots, 18 × 18, and a large one for a featured item, 26 × 26. */
    public static final UiSprite SLOT = sprite("slot");
    public static final UiSprite SLOT_HOVER = sprite("slot_hover");
    public static final UiSprite SLOT_LARGE = sprite("slot_large");
    /** A progress bar: track 16 × 7 border 3, fill 16 × 7 border 2 (drawn over the same rectangle, cut to length). */
    public static final UiSprite PROGRESS_TRACK = sprite("progress_track");
    public static final UiSprite PROGRESS_FILL = sprite("progress_fill");
    /** A text field. 16 × 14, border 3. */
    public static final UiSprite FIELD = sprite("field");
    /** Behind tooltips over an apoc-ui screen. 16 × 16, border 4. */
    public static final UiSprite TOOLTIP = sprite("tooltip");

    /** Every sprite above, for checks. */
    public static final List<UiSprite> ALL = List.of(PANEL, TITLE, CLOSE, CLOSE_HOVER, CLOSE_PRESSED, BUTTON, BUTTON_HOVER,
            BUTTON_PRESSED, BUTTON_DISABLED, TAB, TAB_HOVER, TAB_SELECTED, INSET, ROW, ROW_ALT, ROW_HOVER, ROW_SELECTED, ROW_DISABLED,
            SCROLL_TRACK, SCROLLER, SLOT, SLOT_HOVER, SLOT_LARGE, PROGRESS_TRACK, PROGRESS_FILL, FIELD, TOOLTIP);

    private UiSprites() {}

    private static UiSprite sprite(String name) {
        return new UiSprite(name);
    }
}
