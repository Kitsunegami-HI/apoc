package dev.apoc.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a skin's style json says ({@code assets/<namespace>/apoc_ui/skin/<path>.json}, see {@link Skins}; the format of
 * art's style samples for #133): named colours and named sizes in sections, and whether text has a shadow. The look
 * itself is the skin's sprites ({@code textures/gui/sprites/skin/<path>/}); a resource pack replaces either or both.
 *
 * <pre>{@code
 * {
 *   "name": "placeholder",
 *   "shadow": false,
 *   "text":    { "body": "#E6E0D2", "title": "#F0C890" },
 *   "tooltip": { "body": "#E6E0D2" },
 *   "lines":   { "divider": "#3A3C42" },
 *   "fills":   { "backdrop": "#A0101114" },
 *   "spacing": { "padding": 8, "row_height": 20 },
 *   "timing":  { "transition_ms": 450 }
 * }
 * }</pre>
 *
 * Every section is an object; an entry that is a string is a colour ({@code #RRGGBB} opaque, or {@code #AARRGGBB}), one
 * that is a number is a size (whole, 0 to {@link #MAX_METRIC}). Keys are read as {@code section.key}, such as
 * {@code text.body}. Every pack's file counts, from the bottom of the pack list up, so a pack may list only what it
 * changes. Unknown sections and keys are kept, so a mod can keep colours and sizes of its own in the skin (read with a
 * default of its own). A bad entry is skipped and reported; the rest still loads.
 *
 * <p>{@code tooltip} is optional: the colours of {@code text} as they look in a tooltip, under the same names, for a skin
 * whose tooltips are dark and panels light (or the other way round). One it leaves out is its {@code text} colour.
 *
 * <p>Common code (no client classes), so a server-side test can check the files the library ships.
 */
public record SkinSpec(Optional<String> name, Optional<Boolean> shadow, Map<String, Integer> colours, Map<String, Integer> metrics) {
    /** The largest size accepted (timings are in milliseconds). */
    public static final int MAX_METRIC = 10_000;

    /** The colours the library's widgets use, with the values used when no skin says otherwise. */
    public static final Map<String, Integer> STANDARD_COLOURS = ordered(
            "text.title", 0xFFF0C890,
            "text.body", 0xFFE6E0D2,
            "text.muted", 0xFF8E8C86,
            "text.header", 0xFF8E8C86,
            "text.positive", 0xFF8CD08C,
            "text.negative", 0xFFE07060,
            "text.warning", 0xFFE8B34A,
            "text.price", 0xFFF0C060,
            "text.price_short", 0xFFE06050,
            "text.limit", 0xFF9CC0A8,
            "text.limit_out", 0xFFE06050,
            "text.button", 0xFFF2ECDD,
            "text.button_hover", 0xFFFFFFFF,
            "text.button_disabled", 0xFF77726A,
            "text.tab", 0xFFA39C8E,
            "text.tab_selected", 0xFFF0C890,
            "text.tooltip_title", 0xFFF0C890,
            "lines.divider", 0xFF3A3C42,
            "lines.strike", 0xFFE06050,
            "lines.focus", 0xFFD98A4E,
            "fills.backdrop", 0xA0101114,
            "fills.slot_dim", 0xB0101114,
            "fills.drop_hint", 0x308CD08C,
            "fills.drop_ok", 0x608CD08C,
            "fills.drop_denied", 0x60E07060);

    /** The sizes the library's widgets use, with the values used when no skin says otherwise. */
    public static final Map<String, Integer> STANDARD_METRICS = ordered(
            "spacing.frame", 4,
            "spacing.padding", 8,
            "spacing.gap", 4,
            "spacing.title_height", 16,
            "spacing.tab_height", 15,
            "spacing.row_height", 20,
            "spacing.header_height", 12,
            "spacing.button_height", 16,
            "spacing.slot", 18,
            "spacing.scrollbar", 6,
            "spacing.pressed_dy", 1,
            "spacing.close_size", 11,
            "spacing.field_height", 14,
            "spacing.progress_height", 7,
            "spacing.icon_gap", 4,
            "timing.transition_ms", 450,
            "timing.delta_ms", 1400);

    public static final SkinSpec STANDARD = new SkinSpec(Optional.of("standard"), Optional.of(false), STANDARD_COLOURS, STANDARD_METRICS);
    public static final SkinSpec EMPTY = new SkinSpec(Optional.empty(), Optional.empty(), Map.of(), Map.of());

    public SkinSpec {
        colours = Collections.unmodifiableMap(new LinkedHashMap<>(colours));
        metrics = Collections.unmodifiableMap(new LinkedHashMap<>(metrics));
    }

    /** This skin laid over {@code below}: what it says wins, the rest comes from below. */
    public SkinSpec over(SkinSpec below) {
        Map<String, Integer> c = new LinkedHashMap<>(below.colours);
        c.putAll(colours);
        Map<String, Integer> m = new LinkedHashMap<>(below.metrics);
        m.putAll(metrics);
        return new SkinSpec(name.isPresent() ? name : below.name, shadow.isPresent() ? shadow : below.shadow, c, m);
    }

    /** The section of text colours, and the optional one of the same colours in tooltips. */
    public static final String TEXT = "text.", TOOLTIP = "tooltip.";

    /**
     * This skin with a {@code tooltip} colour for each {@code text} colour it gives, so laid over another skin its text
     * colours are not hidden in tooltips by the other's {@code tooltip} ones.
     */
    public SkinSpec withTooltips() {
        Map<String, Integer> c = new LinkedHashMap<>(colours);
        colours.forEach((key, colour) -> {
            if (key.startsWith(TEXT)) c.putIfAbsent(TOOLTIP + key.substring(TEXT.length()), colour);
        });
        return new SkinSpec(name, shadow, c, metrics);
    }

    /** What of the library's own ({@code shadow}, and each standard colour and size) this skin does not give. */
    public List<String> leftOut() {
        List<String> out = new ArrayList<>();
        if (shadow.isEmpty()) out.add("shadow");
        for (String key : STANDARD_COLOURS.keySet()) if (!colours.containsKey(key)) out.add(key);
        for (String key : STANDARD_METRICS.keySet()) if (!metrics.containsKey(key)) out.add(key);
        return out;
    }

    /** A skin read from json, and what was wrong with it (entries skipped). */
    public record Parsed(SkinSpec spec, List<String> problems) {}

    public static Parsed parse(JsonElement json) {
        List<String> problems = new ArrayList<>();
        if (!json.isJsonObject()) {
            problems.add("the style is not a json object");
            return new Parsed(EMPTY, problems);
        }
        Optional<String> name = Optional.empty();
        Optional<Boolean> shadow = Optional.empty();
        Map<String, Integer> colours = new LinkedHashMap<>();
        Map<String, Integer> metrics = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> top : json.getAsJsonObject().entrySet()) {
            String section = top.getKey();
            JsonElement value = top.getValue();
            if (section.equals("name")) {
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) name = Optional.of(value.getAsString());
                else problems.add("name: not a string: " + value);
                continue;
            }
            if (section.equals("shadow")) {
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) shadow = Optional.of(value.getAsBoolean());
                else problems.add("shadow: not true or false: " + value);
                continue;
            }
            if (!value.isJsonObject()) {
                problems.add(section + ": not a section (json object): " + value);
                continue;
            }
            for (Map.Entry<String, JsonElement> e : ((JsonObject) value).entrySet()) {
                String key = section + "." + e.getKey();
                JsonElement v = e.getValue();
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    Optional<Integer> colour = parseColour(v.getAsString());
                    if (colour.isPresent()) colours.put(key, colour.get());
                    else problems.add(key + ": not #RRGGBB or #AARRGGBB: " + v);
                } else if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) {
                    Optional<Integer> metric = parseMetric(v.getAsJsonPrimitive());
                    if (metric.isPresent()) metrics.put(key, metric.get());
                    else problems.add(key + ": not a whole number from 0 to " + MAX_METRIC + ": " + v);
                } else {
                    problems.add(key + ": neither a colour nor a number: " + v);
                }
            }
        }
        return new Parsed(new SkinSpec(name, shadow, colours, metrics), problems);
    }

    /** {@code #RRGGBB} as an opaque colour, {@code #AARRGGBB} as given; anything else is empty. */
    public static Optional<Integer> parseColour(String text) {
        if (text.length() != 7 && text.length() != 9 || text.charAt(0) != '#') return Optional.empty();
        long value = 0;
        for (int i = 1; i < text.length(); i++) {
            int digit = Character.digit(text.charAt(i), 16);
            if (digit < 0) return Optional.empty();
            value = value << 4 | digit;
        }
        if (text.length() == 7) value |= 0xFF000000L;
        return Optional.of((int) value);
    }

    public static String formatColour(int argb) {
        return (argb >>> 24) == 0xFF ? String.format("#%06X", argb & 0xFFFFFF) : String.format("#%08X", argb);
    }

    private static Optional<Integer> parseMetric(JsonPrimitive p) {
        double d = p.getAsDouble();
        if (d != Math.rint(d) || d < 0 || d > MAX_METRIC) return Optional.empty();
        return Optional.of((int) d);
    }

    private static Map<String, Integer> ordered(Object... pairs) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], (Integer) pairs[i + 1]);
        return Collections.unmodifiableMap(map);
    }
}
