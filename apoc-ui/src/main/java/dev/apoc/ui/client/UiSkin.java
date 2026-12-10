package dev.apoc.ui.client;

import com.mojang.logging.LogUtils;
import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * A skin: colours, sizes and sprites. There are several, by id ({@link Skins}); a screen says which it draws in
 * ({@link UiHost#skin}), and its widgets use that ({@link #get}). Each is its style json from every resource pack (bottom
 * of the pack list first) over the default skin, the default over the library's own values ({@link SkinSpec#STANDARD}),
 * with the default skin's sprite where it has none. All of them are read again on each resource reload.
 *
 * <p>A mod may keep colours and sizes of its own in a skin, so packs restyle them too: it reads them with a default,
 * as in {@code skin.colour("apoc_medical.wound_severe", 0xFFC04040)} (section {@code apoc_medical}, key
 * {@code wound_severe}), and names them in its own README.
 */
public final class UiSkin {
    // Colours the library uses (all in the shipped copper.json): text, lines, fills.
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

    private static final Logger LOG = LogUtils.getLogger();
    private static Map<ResourceLocation, UiSkin> skins = Map.of(Skins.DEFAULT, new UiSkin(SkinSpec.STANDARD, Map.of()));
    /** Unknown ids logged since the skins were last loaded. */
    private static final Set<ResourceLocation> unknown = new HashSet<>();

    private final SkinSpec spec;
    /** What to draw for each of {@link UiSprites}. */
    private final Map<ResourceLocation, ResourceLocation> sprites;

    private UiSkin(SkinSpec spec, Map<ResourceLocation, ResourceLocation> sprites) {
        this.spec = spec;
        this.sprites = sprites;
    }

    /** The skin of the screen showing, if it is an apoc-ui one; else the default. */
    public static UiSkin get() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof UiHost host ? host.skin() : of(null);
    }

    /** The skin {@code id}; the default one for null, or for an id no resource pack has (logged once per reload). */
    public static UiSkin of(@Nullable ResourceLocation id) {
        UiSkin skin = skins.get(id == null ? Skins.DEFAULT : id);
        if (skin != null) return skin;
        if (unknown.add(id)) LOG.warn("No apoc-ui skin {} (no resource pack has {}); using {}", id, Skins.styleFile(id), Skins.DEFAULT);
        return skins.get(Skins.DEFAULT);
    }

    /** The reload listener's: each skin's style, and every skin sprite the packs have. */
    static void load(Map<ResourceLocation, SkinSpec> styles, Set<ResourceLocation> pictures) {
        SkinSpec base = styles.getOrDefault(Skins.DEFAULT, SkinSpec.EMPTY).over(SkinSpec.STANDARD);
        Map<ResourceLocation, UiSkin> loaded = new HashMap<>();
        styles.forEach((id, style) -> loaded.put(id, new UiSkin(style.over(base), spritesOf(id, pictures))));
        loaded.put(Skins.DEFAULT, new UiSkin(base, spritesOf(Skins.DEFAULT, pictures)));
        skins = loaded;
        unknown.clear();
    }

    private static Map<ResourceLocation, ResourceLocation> spritesOf(ResourceLocation skin, Set<ResourceLocation> pictures) {
        Map<ResourceLocation, ResourceLocation> out = new HashMap<>();
        for (ResourceLocation sprite : UiSprites.ALL) {
            String name = UiSprites.name(sprite);
            ResourceLocation own = Skins.sprite(skin, name);
            out.put(sprite, pictures.contains(own) ? own : Skins.sprite(Skins.DEFAULT, name));
        }
        return out;
    }

    /** The unknown ids logged since the skins were last loaded, for tests. */
    static Set<ResourceLocation> unknown() {
        return Set.copyOf(unknown);
    }

    /** What to draw for {@code sprite}: this skin's, for one of {@link UiSprites}; any other is itself. */
    ResourceLocation sprite(ResourceLocation sprite) {
        return sprites.getOrDefault(sprite, sprite);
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

    /**
     * A {@code text} colour as it is in tooltips, which may be dark where panels are light: the skin's
     * {@code tooltip.<name>} for {@code text.<name>}, or that colour itself if it has none.
     */
    public int tooltipColour(String key) {
        return colour(key.replaceFirst("^text\\.", "tooltip."), colour(key));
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
