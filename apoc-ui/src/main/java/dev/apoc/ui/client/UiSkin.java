package dev.apoc.ui.client;

import com.mojang.logging.LogUtils;
import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * A skin: colours, sizes and sprites, by name. There are several, by id ({@link Skins}); a screen or a panel says which
 * it draws in ({@link UiScreen#skin(ResourceLocation)}, {@link Panel#skin(ResourceLocation)}), and the widgets use the
 * skin in effect ({@link #get}). Each skin is its style json from every resource pack (bottom of the pack list first)
 * over the default skin, the default over the library's own values ({@link SkinSpec#STANDARD}); the sprites are the
 * skin's own where a pack has them, else the default's. All of it is read again on each resource reload.
 *
 * <p>A mod may keep colours and sizes of its own in a skin, so packs restyle them too: it reads them with a default,
 * as in {@code skin.colour("apoc_medical.wound_severe", 0xFFC04040)} (section {@code apoc_medical}, key
 * {@code wound_severe}), and names them in its own README. Likewise sprites of its own: {@code skin.sprite("body")} is
 * {@code skin/<skin>/body} in the atlas, or the default skin's.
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

    private static volatile Map<ResourceLocation, UiSkin> skins = Map.of(Skins.DEFAULT, new UiSkin(Skins.DEFAULT, SkinSpec.STANDARD, null, Set.of()));
    /** Unknown ids already reported since the skins were last loaded. */
    private static final Set<ResourceLocation> reported = ConcurrentHashMap.newKeySet();
    /** The skins set for a stretch of code ({@link #use}), innermost first. Render thread only. */
    private static final Deque<UiSkin> scopes = new ArrayDeque<>();
    /** The skin of the screen showing, if it is an apoc-ui screen; set by the client hooks (nothing in unit tests). */
    private static Supplier<UiSkin> screenSkin = () -> null;

    private final ResourceLocation id;
    private final SkinSpec spec;
    /** Where sprites this skin lacks come from: the default skin; null for the default itself. */
    @Nullable
    private final UiSkin below;
    /** Every skin sprite the packs have. */
    private final Set<ResourceLocation> sprites;
    private final Map<String, ResourceLocation> byName = new ConcurrentHashMap<>();
    private final Map<ResourceLocation, ResourceLocation> byKey = new ConcurrentHashMap<>();

    private UiSkin(ResourceLocation id, SkinSpec spec, @Nullable UiSkin below, Set<ResourceLocation> sprites) {
        this.id = id;
        this.spec = spec;
        this.below = below;
        this.sprites = sprites;
    }

    /**
     * The skin in effect: the one set for the code running now ({@link #use}), else the skin of the apoc-ui screen
     * showing, else the default. Widgets draw, size themselves and take input in it.
     */
    public static UiSkin get() {
        UiSkin scoped = scopes.peek();
        if (scoped != null) return scoped;
        UiSkin screen = screenSkin.get();
        return screen != null ? screen : byDefault();
    }

    /** The default skin, {@link Skins#DEFAULT}. */
    public static UiSkin byDefault() {
        return skins.get(Skins.DEFAULT);
    }

    /**
     * The skin named {@code id}; the default for null, and for an id no resource pack has (reported once in the log,
     * until the skins are next loaded).
     */
    public static UiSkin of(@Nullable ResourceLocation id) {
        if (id == null) return byDefault();
        UiSkin skin = skins.get(id);
        if (skin != null) return skin;
        if (reported.add(id)) LOG.warn("apoc-ui: no skin {} (no pack has {}); using {}", id, Skins.styleFile(id), Skins.DEFAULT);
        return byDefault();
    }

    /** The unknown ids reported since the skins were last loaded (tests). */
    static Set<ResourceLocation> reportedUnknown() {
        return Set.copyOf(reported);
    }

    /** Whether a resource pack has skin {@code id}. */
    public static boolean exists(ResourceLocation id) {
        return skins.containsKey(id);
    }

    /** The ids of every skin the packs have. */
    public static Set<ResourceLocation> ids() {
        return skins.keySet();
    }

    /**
     * Sets {@code skin} as the one in effect until the scope closes; use with try:
     * {@code try (UiSkin.Scope s = UiSkin.use(skin)) { ... }}.
     */
    public static Scope use(UiSkin skin) {
        return use(skin, null);
    }

    static Scope use(UiSkin skin, @Nullable Runnable then) {
        int depth = scopes.size();
        scopes.push(skin);
        return new Scope(depth, then);
    }

    /** Where the client hooks say which skin the screen showing has. */
    static void screenSkin(Supplier<UiSkin> skin) {
        screenSkin = skin;
    }

    /**
     * Uses the skins read from the packs: each over the default (whatever a skin leaves out comes from the default
     * skin), the default over the library's own values ({@link SkinSpec#STANDARD}). {@code sprites} is every skin sprite
     * the packs have. The reload listener calls this, and tests may.
     */
    public static void load(Map<ResourceLocation, SkinSpec> specs, Set<ResourceLocation> sprites) {
        Set<ResourceLocation> have = Set.copyOf(sprites);
        UiSkin base = new UiSkin(Skins.DEFAULT, specs.getOrDefault(Skins.DEFAULT, SkinSpec.EMPTY).withTooltips().over(SkinSpec.STANDARD), null, have);
        Map<ResourceLocation, UiSkin> loaded = new LinkedHashMap<>();
        loaded.put(Skins.DEFAULT, base);
        specs.forEach((id, spec) -> {
            if (!id.equals(Skins.DEFAULT)) loaded.put(id, new UiSkin(id, spec.withTooltips().over(base.spec), base, have));
        });
        skins = Collections.unmodifiableMap(loaded);
        reported.clear();
    }

    /** @deprecated {@link #load} the skins; this keeps only the default one. */
    @Deprecated
    public static void set(SkinSpec spec) {
        load(Map.of(Skins.DEFAULT, spec), Set.of());
    }

    /** The skin's id. */
    public ResourceLocation id() {
        return id;
    }

    /**
     * The id (in the GUI atlas) of this skin's sprite {@code name}: its own if a pack has it, else the default skin's
     * (and if neither has it, its own, which draws as the missing texture).
     */
    public ResourceLocation sprite(String name) {
        return byName.computeIfAbsent(name, n -> {
            ResourceLocation own = Skins.sprite(id, n);
            if (below == null || sprites.contains(own)) return own;
            ResourceLocation fallback = below.sprite(n);
            return sprites.contains(fallback) ? fallback : own;
        });
    }

    /** What to draw for {@code sprite}: for one of {@link UiSprites}, this skin's; any other id is itself. */
    public ResourceLocation sprite(ResourceLocation sprite) {
        return byKey.computeIfAbsent(sprite, s -> {
            String name = UiSprites.name(s);
            return name != null ? sprite(name) : s;
        });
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
     * A colour for text in a tooltip, which may be dark where panels are light: the skin's {@code tooltip.<name>} for
     * {@code text.<name>}, or that colour itself where the skin has none. A mod's own key is looked up the same way,
     * whole ({@code tooltip.<section.key>}).
     */
    public int tooltipColour(String key) {
        return tooltipColour(key, MISSING_COLOUR);
    }

    public int tooltipColour(String key, int fallback) {
        String name = key.startsWith(SkinSpec.TEXT) ? key.substring(SkinSpec.TEXT.length()) : key;
        return colour(SkinSpec.TOOLTIP + name, colour(key, fallback));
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

    /** A stretch of code with a skin set ({@link #use}); closing it puts back what was in effect before. */
    public static final class Scope implements AutoCloseable {
        private final int depth;
        @Nullable
        private final Runnable then;

        private Scope(int depth, @Nullable Runnable then) {
            this.depth = depth;
            this.then = then;
        }

        @Override
        public void close() {
            while (scopes.size() > depth) scopes.pop();
            if (then != null) then.run();
        }
    }
}
