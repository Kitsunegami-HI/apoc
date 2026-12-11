package dev.apoc.viewtuner;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.client.view.Darkness;
import dev.apoc.fx.client.view.View;
import dev.apoc.fx.client.view.ViewFiles;
import dev.apoc.fx.client.view.Views;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** What is on, and what has been set for each view. Kept in {@code <game directory>/apoc_viewtuner}. */
public final class Tuning {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String NONE = "", DARKNESS = "darkness";
    /** Which can be put on, worst goggles first. */
    public static final List<String> VIEWS = List.of(NONE, "old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor", "thermal", "torch", "headlamp",
            "weapon_light");

    private static final Map<String, Sheet> EDITED = new HashMap<>();
    private static String chosen = NONE;
    private static boolean night, comparing, loaded, applied;
    private static @Nullable View view;
    private static @Nullable Darkness dark;

    private Tuning() {}

    public static String chosen() {
        return chosen;
    }

    public static void choose(String name) {
        chosen = name;
        changed();
    }

    public static boolean night() {
        return night;
    }

    public static void night(boolean on) {
        night = on;
    }

    /** While this is so, the picture is as it would be with nothing on. */
    public static void comparing(boolean is) {
        comparing = is;
    }

    /** What is set for this view, or for {@link #DARKNESS}; null for none, or one that apoc-fx does not have. */
    public static @Nullable Sheet sheet(String name) {
        Sheet sheet = EDITED.get(name);
        if (sheet == null) {
            sheet = preset(name);
            if (sheet != null) EDITED.put(name, sheet);
        }
        return sheet;
    }

    /** As apoc-fx has it. */
    private static @Nullable Sheet preset(String name) {
        if (name.equals(DARKNESS)) return Sheet.of(ViewFiles.darkness());
        View of = name.equals(NONE) ? null : ViewFiles.get(ApocFx.id(name));
        return of == null ? null : Sheet.of(of);
    }

    public static void replace(String name, Sheet sheet) {
        EDITED.put(name, sheet);
        changed();
    }

    public static void restore(String name) {
        EDITED.remove(name);
        changed();
    }

    /** Something on a sheet was changed. */
    public static void changed() {
        view = null;
        dark = null;
    }

    /** Each client tick. With nothing on, whatever else shows a view is let be. */
    static void tick() {
        if (Minecraft.getInstance().level == null) return;
        if (!loaded) load();
        Sheet sheet = sheet(chosen);
        if (!comparing && (night || sheet != null)) {
            if (view == null && sheet != null) view = sheet.view();
            if (dark == null) dark = sheet(DARKNESS).darkness();
            Views.show(view);
            if (night) Views.darkness(dark);
            else Views.darkness(false);
            applied = true;
        } else if (applied) {
            Views.hide();
            Views.darkness(false);
            applied = false;
        }
    }

    private static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().resolve("apoc_viewtuner");
    }

    /** Writes what is set for it to a file as apoc-fx has them. */
    public static Path export(String name) throws IOException {
        Path file = folder().resolve(name + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, sheet(name).text());
        return file;
    }

    /** For the next time: what is on, and every sheet that is not as apoc-fx has it. */
    public static void save() {
        JsonObject json = new JsonObject(), sheets = new JsonObject();
        json.addProperty("chosen", chosen);
        json.addProperty("night", night);
        EDITED.forEach((name, sheet) -> {
            if (!sheet.equals(preset(name))) sheets.add(name, sheet.json());
        });
        json.add("sheets", sheets);
        try {
            Files.createDirectories(folder());
            Files.writeString(folder().resolve("session.json"), new GsonBuilder().setPrettyPrinting().create().toJson(json));
        } catch (IOException e) {
            LOG.error("viewtuner: nothing saved", e);
        }
    }

    private static void load() {
        loaded = true;
        Path file = folder().resolve("session.json");
        if (!Files.exists(file)) return;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            String name = GsonHelper.getAsString(json, "chosen", NONE);
            chosen = VIEWS.contains(name) ? name : NONE;
            night = GsonHelper.getAsBoolean(json, "night", false);
            for (Map.Entry<String, JsonElement> sheet : GsonHelper.getAsJsonObject(json, "sheets", new JsonObject()).entrySet()) {
                EDITED.put(sheet.getKey(), Sheet.read(sheet.getValue()));
            }
        } catch (IOException | RuntimeException e) {
            LOG.error("viewtuner: {} cannot be read", file, e);
        }
        changed();
    }
}
