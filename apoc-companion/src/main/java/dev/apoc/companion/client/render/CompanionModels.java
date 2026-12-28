package dev.apoc.companion.client.render;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.motion.MotionProfile;
import dev.apoc.companion.client.ragdoll.RagdollSetup;
import dev.apoc.companion.client.wet.ShoreAction;
import dev.apoc.companion.client.wet.WetMask;
import dev.apoc.companion.client.wet.WetProfile;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Skeleton;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Every character's model in each outfit ({@link Outfit#model(ResourceLocation)}: {@code geo/<character>_<outfit>.geo.json}
 * in her id's namespace), with its clips and ragdoll, read from the resource packs (so a resource pack may redraw her,
 * add one, or change how she falls) on every reload.
 */
public final class CompanionModels extends SimplePreparableReloadListener<Map<ResourceLocation, CompanionModels.Loaded>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<ResourceLocation, Loaded> loaded = Map.of();

    /** A model's rig, its clips by name, and its ragdoll (null if its data would not load: she lies as her clips have her). */
    public record Loaded(Rig rig, Map<String, Clip> clips, @Nullable RagdollSetup ragdoll, MotionProfile motion, @Nullable WetProfile wet,
                         @Nullable ShoreAction shore) {}

    /** The model {@code model} ({@link Outfit#model(ResourceLocation)}), if it was read. */
    public static @Nullable Loaded of(ResourceLocation model) {
        return loaded.get(model);
    }

    /** Keep her own field model if the selected outfit is missing; only then fall back to the trader. */
    public static @Nullable Loaded of(CompanionEntity her) {
        return loaded.get(drawn(her));
    }

    /** The model {@code her} is drawn as ({@link #of(CompanionEntity)}'s): for her texture. */
    public static ResourceLocation drawn(CompanionEntity her) {
        if (loaded.containsKey(her.model())) return her.model();
        ResourceLocation field = Outfit.FIELD.model(her.character());
        return loaded.containsKey(field) ? field : her.outfit().model(Persona.SENRYOU);
    }

    /** The outfits {@code character} has: those with a model of hers; 千两's for one with no models of her own, who is drawn as her. */
    public static List<Outfit> outfits(ResourceLocation character) {
        List<Outfit> own = Stream.of(Outfit.values()).filter(o -> loaded.containsKey(o.model(character))).toList();
        return own.isEmpty() && !character.equals(Persona.SENRYOU) ? outfits(Persona.SENRYOU) : own;
    }

    @Override
    protected Map<ResourceLocation, Loaded> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, Loaded> out = new HashMap<>();
        Map<String, Clip> common = new HashMap<>();
        for (String id : new String[]{"meal", "together"}) {
            ResourceLocation file = ApocCompanion.id("animations/common/" + id + ".animation.json");
            try {
                if (resources.getResource(file).isPresent()) common.putAll(Clip.read(read(resources, file)));
            } catch (Exception e) {
                LOGGER.warn("Ignoring invalid common animation {}", file, e);
            }
        }
        for (ResourceLocation file : resources.listResources("geo", CompanionModels::companionGeometry).keySet()) {
            String name = file.getPath().substring("geo/".length(), file.getPath().length() - ".geo.json".length());
            ResourceLocation model = file.withPath(name), animations = Outfit.animations(model);
            try {
                Rig rig = new Rig(GeoJson.bake(read(resources, file)));
                Map<String, Clip> clips = resources.getResource(animations).isPresent() ? Clip.read(read(resources, animations)) : Map.of();
                // Per-outfit clips win over the shared gesture.
                Map<String, Clip> merged = new HashMap<>(common);
                merged.putAll(clips);
                clips = Map.copyOf(merged);
                WetProfile wet = wet(resources, model, rig);
                out.put(model, new Loaded(rig, clips, ragdoll(resources, model, rig), motion(resources, model, rig),
                        wet, wet == null ? null : shore(resources, model, rig, clips, wet)));
            } catch (Exception e) {
                LOGGER.error("Could not load the companion model {}", model, e);
            }
        }
        return out;
    }

    private static @Nullable ShoreAction shore(ResourceManager resources, ResourceLocation model, Rig rig,
                                                Map<String, Clip> clips, WetProfile wet) {
        ResourceLocation file = model.withPath("shore/" + wet.response.name().toLowerCase(java.util.Locale.ROOT) + ".animation.json");
        try {
            if (resources.getResource(file).isPresent()) return ShoreAction.read(read(resources, file), rig, clips);
        } catch (Exception e) {
            LOGGER.warn("Ignoring shore action {} for {}", file, model, e);
        }
        return null;
    }

    private static @Nullable WetProfile wet(ResourceManager resources, ResourceLocation model, Rig rig) {
        ResourceLocation file = model.withPath("wetness/" + model.getPath() + ".json");
        try {
            if (resources.getResource(file).isEmpty()) return null;
            var data = read(resources, file);
            if (!data.has("mixed")) return WetProfile.read(rig, data, null);
            try (var stream = resources.open(Outfit.texture(model)); NativeImage image = NativeImage.read(stream)) {
                // NativeImage stores ABGR. Only the precomputed tiles survive the reload.
                WetMask mask = new WetMask(image.getWidth(), image.getHeight(),
                        (x, y) -> Integer.reverseBytes(image.getPixelRGBA(x, y)) >>> 8);
                return WetProfile.read(rig, data, mask);
            }
        } catch (Exception e) {
            LOGGER.warn("Ignoring invalid wetness profile {}", file, e);
        }
        return null;
    }

    private static MotionProfile motion(ResourceManager resources, ResourceLocation model, Rig rig) {
        ResourceLocation file = model.withPath("secondary_motion/" + model.getPath() + ".json");
        try {
            if (resources.getResource(file).isPresent()) return MotionProfile.read(rig, read(resources, file));
        } catch (Exception e) {
            LOGGER.warn("Ignoring invalid secondary motion profile {}", file, e);
        }
        return MotionProfile.OFF;
    }

    /** Whether {@code file} is a companion's geometry: {@code geo/<character>_<outfit>.geo.json}, for one of the outfits. */
    private static boolean companionGeometry(ResourceLocation file) {
        String path = file.getPath();
        if (!path.endsWith(".geo.json") || path.indexOf('/', "geo/".length()) >= 0) return false;
        String name = path.substring("geo/".length(), path.length() - ".geo.json".length());
        for (Outfit outfit : Outfit.values()) if (name.endsWith("_" + outfit.serialName()) && name.length() > outfit.serialName().length() + 1) return true;
        return false;
    }

    /**
     * Her ragdoll (the companion spec, section 12): {@code ragdoll/<model>.json}, else {@code ragdoll/default.json}; on the
     * lead's skeleton {@code ragdoll/skeleton/<model>.json} if it fits the model, else one worked out from her bones.
     */
    static @Nullable RagdollSetup ragdoll(ResourceManager resources, ResourceLocation model, Rig rig) {
        ResourceLocation own = model.withPath("ragdoll/" + model.getPath() + ".json"), skeleton = model.withPath("ragdoll/skeleton/" + model.getPath() + ".json");
        try {
            RagdollConfig config = RagdollConfig.read(read(resources, resources.getResource(own).isPresent() ? own : ApocCompanion.id("ragdoll/default.json")));
            Skeleton file = null;
            if (resources.getResource(skeleton).isPresent()) {
                try (Reader reader = resources.openAsReader(skeleton)) {
                    file = Skeleton.read(com.google.gson.JsonParser.parseReader(reader));
                }
            }
            RagdollSetup setup = RagdollSetup.of(rig, config, file);
            if (file != null && setup.derived) LOGGER.warn("The companion model {}'s ragdoll skeleton does not fit it; worked out from her bones instead", model);
            return setup;
        } catch (Exception e) {
            LOGGER.error("Could not load the companion model {}'s ragdoll; she lies as her clips have her", model, e);
            return null;
        }
    }

    @Override
    protected void apply(Map<ResourceLocation, Loaded> prepared, ResourceManager resources, ProfilerFiller profiler) {
        loaded = Map.copyOf(prepared);
        ArmourFits.clear();
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation id) throws Exception {
        try (Reader reader = resources.openAsReader(id)) {
            return GsonHelper.parse(reader);
        }
    }
}
