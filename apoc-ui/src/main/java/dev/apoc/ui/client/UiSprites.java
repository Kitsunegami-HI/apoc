package dev.apoc.ui.client;

import dev.apoc.ui.ApocUi;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * The sprites the widgets draw, which every skin has its own of. These ids are keys, not places in the atlas:
 * {@link UiDraw} draws the one of the skin in effect ({@link UiSkin#sprite(ResourceLocation)}), from
 * {@code assets/<namespace>/textures/gui/sprites/skin/<skin>/<name>.png} ({@link dev.apoc.ui.Skins}), nine-slice ones with
 * a {@code .png.mcmeta} saying their border (vanilla's {@code gui.scaling}). The names and sizes are those of art's
 * style samples for #133, so a style drops in as it is; a resource pack replaces pictures and mcmeta together. A skin
 * without one of them draws the default skin's. The README lists each sprite's size and border.
 */
public final class UiSprites {
    /** A screen's window. 32 × 32, border 8. */
    public static final ResourceLocation PANEL = sprite("panel");
    /** The strip at the top of a panel for the title. 32 × 16, border 4. */
    public static final ResourceLocation TITLE = sprite("title");
    /** The close button, 11 × 11. */
    public static final ResourceLocation CLOSE = sprite("close");
    public static final ResourceLocation CLOSE_HOVER = sprite("close_hover");
    public static final ResourceLocation CLOSE_PRESSED = sprite("close_pressed");
    /** Buttons. 32 × 16, border 4. */
    public static final ResourceLocation BUTTON = sprite("button");
    public static final ResourceLocation BUTTON_HOVER = sprite("button_hover");
    public static final ResourceLocation BUTTON_PRESSED = sprite("button_pressed");
    public static final ResourceLocation BUTTON_DISABLED = sprite("button_disabled");
    /** Tabs. 32 × 15, border 4. */
    public static final ResourceLocation TAB = sprite("tab");
    public static final ResourceLocation TAB_HOVER = sprite("tab_hover");
    public static final ResourceLocation TAB_SELECTED = sprite("tab_selected");
    /** A sunken area inside a panel: a list, a details pane. 16 × 16, border 4. */
    public static final ResourceLocation INSET = sprite("inset");
    /** List rows (each draws its own bottom divider). 32 × 20, border 3. */
    public static final ResourceLocation ROW = sprite("row");
    public static final ResourceLocation ROW_ALT = sprite("row_alt");
    public static final ResourceLocation ROW_HOVER = sprite("row_hover");
    public static final ResourceLocation ROW_SELECTED = sprite("row_selected");
    public static final ResourceLocation ROW_DISABLED = sprite("row_disabled");
    /** A scrollbar's track and thumb. 6 × 16, border 2. */
    public static final ResourceLocation SCROLL_TRACK = sprite("scroll_track");
    public static final ResourceLocation SCROLLER = sprite("scroller");
    /** Item slots, 18 × 18, and a large one for a featured item, 26 × 26. */
    public static final ResourceLocation SLOT = sprite("slot");
    public static final ResourceLocation SLOT_HOVER = sprite("slot_hover");
    public static final ResourceLocation SLOT_LARGE = sprite("slot_large");
    /** A progress bar: track 16 × 7 border 3, fill 16 × 7 border 2 (drawn over the same rectangle, cut to length). */
    public static final ResourceLocation PROGRESS_TRACK = sprite("progress_track");
    public static final ResourceLocation PROGRESS_FILL = sprite("progress_fill");
    /** A text field. 16 × 14, border 3. */
    public static final ResourceLocation FIELD = sprite("field");
    /** Behind tooltips over an apoc-ui screen. 16 × 16, border 4. */
    public static final ResourceLocation TOOLTIP = sprite("tooltip");

    /** Every sprite above, for checks. */
    public static final List<ResourceLocation> ALL = List.of(PANEL, TITLE, CLOSE, CLOSE_HOVER, CLOSE_PRESSED, BUTTON, BUTTON_HOVER,
            BUTTON_PRESSED, BUTTON_DISABLED, TAB, TAB_HOVER, TAB_SELECTED, INSET, ROW, ROW_ALT, ROW_HOVER, ROW_SELECTED, ROW_DISABLED,
            SCROLL_TRACK, SCROLLER, SLOT, SLOT_HOVER, SLOT_LARGE, PROGRESS_TRACK, PROGRESS_FILL, FIELD, TOOLTIP);

    private static final String PREFIX = "ui/";

    private UiSprites() {}

    /** The name of a sprite above, such as {@code panel}; null for any other id. */
    @Nullable
    public static String name(ResourceLocation sprite) {
        if (!sprite.getNamespace().equals(ApocUi.MODID) || !sprite.getPath().startsWith(PREFIX)) return null;
        return sprite.getPath().substring(PREFIX.length());
    }

    private static ResourceLocation sprite(String name) {
        return ApocUi.id("ui/" + name);
    }
}
