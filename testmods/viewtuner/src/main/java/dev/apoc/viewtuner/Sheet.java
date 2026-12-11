package dev.apoc.viewtuner;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import dev.apoc.fx.client.view.Darkness;
import dev.apoc.fx.client.view.Dial;
import dev.apoc.fx.client.view.View;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** What is set on the panel for one view, or for the dark: everything that its file may say. */
public final class Sheet {
    private static final Set<String> OF_DARKNESS = Set.of(Darkness.STRENGTH.name(), Darkness.THRESHOLD.name(), Darkness.FLOOR.name());

    private final View.@Nullable Kind kind;
    private final Map<Dial, Float> numbers = new LinkedHashMap<>();
    private int circles = 1, color = 0xFFFFFF;

    private Sheet(View.@Nullable Kind kind, List<Dial> dials) {
        this.kind = kind;
        for (Dial d : dials) numbers.put(d, d.standard());
    }

    public static Sheet of(View view) {
        Sheet sheet = new Sheet(view.kind(), View.DIALS);
        JsonObject json = encode(View.CODEC, view);
        for (Dial d : View.DIALS) if (json.has(d.group())) sheet.read(json.getAsJsonObject(d.group()), d);
        sheet.circles = view.shape().circles();
        sheet.color = view.picture().color();
        return sheet;
    }

    public static Sheet of(Darkness dark) {
        Sheet sheet = new Sheet(null, Darkness.DIALS);
        JsonObject json = encode(Darkness.CODEC, dark);
        for (Dial d : Darkness.DIALS) sheet.read(json, d);
        return sheet;
    }

    /** From a view's file or the dark's. */
    public static Sheet read(String text) throws JsonParseException {
        return read(JsonParser.parseString(text));
    }

    static Sheet read(JsonElement json) throws JsonParseException {
        if (json.isJsonObject() && json.getAsJsonObject().has("kind")) return of(View.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(JsonParseException::new));
        if (json.isJsonObject() && json.getAsJsonObject().keySet().stream().anyMatch(OF_DARKNESS::contains)) {
            return of(Darkness.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(JsonParseException::new));
        }
        throw new JsonParseException("neither a view nor the dark");
    }

    private static <T> JsonObject encode(Codec<T> codec, T of) {
        return codec.encodeStart(JsonOps.INSTANCE, of).getOrThrow().getAsJsonObject();
    }

    private void read(JsonObject group, Dial d) {
        if (group.has(d.name())) set(d, group.get(d.name()).getAsFloat());
    }

    /** Whether it is the dark's. */
    public boolean dark() {
        return kind == null;
    }

    public float get(Dial d) {
        return numbers.get(d);
    }

    public void set(Dial d, float value) {
        numbers.put(d, rounded(d, value).floatValue());
    }

    public int circles() {
        return circles;
    }

    public void circles(int n) {
        circles = n;
    }

    public int color() {
        return color;
    }

    public void color(int rgb) {
        color = rgb & 0xFFFFFF;
    }

    /** As it is written: no more places than make a difference. */
    static BigDecimal rounded(Dial d, float value) {
        return new BigDecimal(new BigDecimal(Float.toString(value)).setScale(d.decimals(), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
    }

    public View view() {
        return View.CODEC.parse(JsonOps.INSTANCE, json()).getOrThrow();
    }

    public Darkness darkness() {
        return Darkness.CODEC.parse(JsonOps.INSTANCE, json()).getOrThrow();
    }

    /** As the file has it. */
    JsonObject json() {
        JsonObject json = new JsonObject();
        if (kind != null) json.addProperty("kind", kind.getSerializedName());
        numbers.forEach((d, value) -> {
            JsonObject in = json;
            if (kind != null) {
                if (!json.has(d.group())) {
                    JsonObject group = new JsonObject();
                    json.add(d.group(), group);
                    if (d.group().equals("shape")) group.addProperty("circles", circles);
                }
                in = json.getAsJsonObject(d.group());
            }
            in.addProperty(d.name(), rounded(d, value));
            if (d.equals(View.PHOSPHOR)) in.add("color", AtmosphereProfile.COLOR.encodeStart(JsonOps.INSTANCE, color).getOrThrow());
        });
        return json;
    }

    public String text() {
        return new GsonBuilder().setPrettyPrinting().create().toJson(json()) + "\n";
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Sheet s && json().equals(s.json());
    }

    @Override
    public int hashCode() {
        return json().hashCode();
    }
}
