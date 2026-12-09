package dev.apoc.ui.client;

import dev.apoc.ui.SkinSpec;

/**
 * The skin in use: the colours and sizes from every resource pack's {@code assets/apoc_ui/ui_style.json}, over the
 * library's own values ({@link SkinSpec#STANDARD}). Replaced on each resource reload. The sprites are in
 * {@link UiSprites}.
 *
 * <p>A mod may keep colours and sizes of its own in the skin, so packs restyle them too: it reads them with a default,
 * as in {@code skin.colour("apoc_medical.wound_severe", 0xFFC04040)} (section {@code apoc_medical}, key {@code wound_severe}), and names them in its own README.
 */
public final class UiSkin {
    // Colours the library uses (all in the shipped ui_style.json): text, lines, fills.
    public static final String TITLE = "text.title";
    public static final String BODY = "text.body";
    public static final String MUTED = "text.muted";
    public static final String HEADER = "text.header";
    public static final String POSITIVE = "text.positive";
    public static final String NEGATIVE = "text.negative";
    public static final String WARNING = "text.warning";
    /** Prices, and prices the player cannot pay; limits left, and limits used up (shop screens). */
    public static final String PRICE = "text.price";
    public static final String PRICE_SHORT = "text.price_short";
    public static final String LIMIT = "text.limit";
    public static final String LIMIT_OUT = "text.limit_out";
    public static final String BUTTON_TEXT = "text.button";
    public static final String BUTTON_TEXT_HOVER = "text.button_hover";
    public static final String BUTTON_TEXT_DISABLED = "text.button_disabled";
    public static final String TAB_TEXT = "text.tab";
    public static final String TAB_TEXT_SELECTED = "text.tab_selected";
    public static final String TOOLTIP_TITLE = "text.tooltip_title";
    public static final String DIVIDER = "lines.divider";
    /** The line through something that cannot be had (a sold-out offer's name). */
    public static final String STRIKE = "lines.strike";
    /** The outline of what has the keyboard or is picked. */
    public static final String FOCUS = "lines.focus";
    public static final String BACKDROP = "fills.backdrop";
    public static final String SLOT_DIM = "fills.slot_dim";
    public static final String DROP_HINT = "fills.drop_hint";
    public static final String DROP_OK = "fills.drop_ok";
    public static final String DROP_DENIED = "fills.drop_denied";

    // Sizes the library uses.
    public static final String FRAME = "spacing.frame";
    public static final String PADDING = "spacing.padding";
    public static final String GAP = "spacing.gap";
    public static final String TITLE_HEIGHT = "spacing.title_height";
    public static final String TAB_HEIGHT = "spacing.tab_height";
    public static final String ROW_HEIGHT = "spacing.row_height";
    public static final String HEADER_HEIGHT = "spacing.header_height";
    public static final String BUTTON_HEIGHT = "spacing.button_height";
    public static final String SLOT = "spacing.slot";
    public static final String SCROLLBAR = "spacing.scrollbar";
    /** How far a pressed button's label moves down. */
    public static final String PRESSED_DY = "spacing.pressed_dy";
    public static final String CLOSE_SIZE = "spacing.close_size";
    public static final String FIELD_HEIGHT = "spacing.field_height";
    public static final String PROGRESS_HEIGHT = "spacing.progress_height";
    public static final String ICON_GAP = "spacing.icon_gap";
    public static final String TRANSITION_MS = "timing.transition_ms";
    public static final String DELTA_MS = "timing.delta_ms";

    /** What a missing colour looks like, so it is noticed. */
    static final int MISSING_COLOUR = 0xFFFF00FF;

    private static volatile UiSkin current = new UiSkin(SkinSpec.STANDARD);

    private final SkinSpec spec;

    private UiSkin(SkinSpec spec) {
        this.spec = spec;
    }

    public static UiSkin get() {
        return current;
    }

    /** Uses {@code spec} over the library's own values; the reload listener calls this, and tests may. */
    public static void set(SkinSpec spec) {
        current = new UiSkin(spec.over(SkinSpec.STANDARD));
    }

    public SkinSpec spec() {
        return spec;
    }

    /** A colour (ARGB) by key; magenta if no skin names it. */
    public int colour(String key) {
        return colour(key, MISSING_COLOUR);
    }

    public int colour(String key, int fallback) {
        Integer c = spec.colours().get(key);
        return c != null ? c : fallback;
    }

    /** A size by key; 0 if no skin names it. */
    public int metric(String key) {
        return metric(key, 0);
    }

    public int metric(String key, int fallback) {
        Integer m = spec.metrics().get(key);
        return m != null ? m : fallback;
    }

    public boolean textShadow() {
        return spec.shadow().orElse(false);
    }

    public int padding() {
        return metric(PADDING);
    }

    public int gap() {
        return metric(GAP);
    }

    public int rowHeight() {
        return Math.max(10, metric(ROW_HEIGHT));
    }

    public int slotSize() {
        return Math.max(16, metric(SLOT));
    }

    public int buttonHeight() {
        return Math.max(10, metric(BUTTON_HEIGHT));
    }
}
