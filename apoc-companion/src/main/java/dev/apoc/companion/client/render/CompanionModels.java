package dev.apoc.companion.client.render;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.ragdoll.RagdollSetup;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Skeleton;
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

/**
 * Each outfit's model, clips and ragdoll, read from the resource packs (so a resource pack may redraw her, or change how
 * she falls) on every reload.
 */
public final class CompanionModels extends SimplePreparableReloadListener<Map<Outfit, CompanionModels.Loaded>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<Outfit, Loaded> loaded = Map.of();

    /** An outfit's rig, its clips by name, and its ragdoll (null if its data would not load: she lies as her clips have her). */
    public record Loaded(Rig rig, Map<String, Clip> clips, @Nullable RagdollSetup ragdoll) {}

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
                out.put(outfit, new Loaded(rig, clips, ragdoll(resources, outfit, rig)));
            } catch (Exception e) {
                LOGGER.error("Could not load the companion's {} model", outfit.serialName(), e);
            }
        }
        return out;
    }

    /**
     * Her ragdoll (the companion spec, section 12): {@code ragdoll/<model>.json}, else {@code ragdoll/default.json}; on the
     * lead's skeleton {@code ragdoll/skeleton/<model>.json} if it fits the model, else one worked out from her bones.
     */
    static @Nullable RagdollSetup ragdoll(ResourceManager resources, Outfit outfit, Rig rig) {
        ResourceLocation own = ApocCompanion.id("ragdoll/" + outfit.model() + ".json"), skeleton = ApocCompanion.id("ragdoll/skeleton/" + outfit.model() + ".json");
        try {
            RagdollConfig config = RagdollConfig.read(read(resources, resources.getResource(own).isPresent() ? own : ApocCompanion.id("ragdoll/default.json")));
            Skeleton file = null;
            if (resources.getResource(skeleton).isPresent()) {
                try (Reader reader = resources.openAsReader(skeleton)) {
                    file = Skeleton.read(com.google.gson.JsonParser.parseReader(reader));
                }
            }
            RagdollSetup setup = RagdollSetup.of(rig, config, file);
            if (file != null && setup.derived) LOGGER.warn("The companion's {} ragdoll skeleton does not fit her model; worked out from her bones instead", outfit.serialName());
            return setup;
        } catch (Exception e) {
            LOGGER.error("Could not load the companion's {} ragdoll; she lies as her clips have her", outfit.serialName(), e);
            return null;
        }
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
