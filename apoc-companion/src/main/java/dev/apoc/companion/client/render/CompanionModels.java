package dev.apoc.companion.client.render;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.geo.GeoJson;
import java.io.Reader;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/** Each outfit's model and clips, read from the resource packs (so a resource pack may redraw her) on every reload. */
public final class CompanionModels extends SimplePreparableReloadListener<Map<Outfit, CompanionModels.Loaded>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<Outfit, Loaded> loaded = Map.of();

    /** An outfit's rig and its clips by name. */
    public record Loaded(Rig rig, Map<String, Clip> clips) {}

    public static @Nullable Loaded of(Outfit outfit) {
        return loaded.get(outfit);
    }

    @Override
    protected Map<Outfit, Loaded> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<Outfit, Loaded> out = new EnumMap<>(Outfit.class);
        for (Outfit outfit : Outfit.values()) {
            try {
                Rig rig = new Rig(GeoJson.bake(read(resources, outfit.geometry())));
                Map<String, Clip> clips = resources.getResource(outfit.animations()).isPresent() ? Clip.read(read(resources, outfit.animations())) : Map.of();
                out.put(outfit, new Loaded(rig, clips));
            } catch (Exception e) {
                LOGGER.error("Could not load the companion's {} model", outfit.serialName(), e);
            }
        }
        return out;
    }

    @Override
    protected void apply(Map<Outfit, Loaded> prepared, ResourceManager resources, ProfilerFiller profiler) {
        loaded = Map.copyOf(prepared);
        ArmourFits.clear();
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation id) throws Exception {
        try (Reader reader = resources.openAsReader(id)) {
            return GsonHelper.parse(reader);
        }
    }
}
