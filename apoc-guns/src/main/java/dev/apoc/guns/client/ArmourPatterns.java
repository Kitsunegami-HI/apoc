package dev.apoc.guns.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Pattern;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Which camouflage patterns each armour piece has, as the resource packs say ({@code assets/apoc_guns/patterns/<item>.json}:
 * {@code {"patterns": ["desert", "snow"]}}): what its item model's overrides and worn sheets are for. A pattern not
 * listed is drawn plain.
 */
final class ArmourPatterns extends SimplePreparableReloadListener<Map<ResourceLocation, List<String>>> {
    private static final Logger LOG = LogUtils.getLogger();
    static final ArmourPatterns INSTANCE = new ArmourPatterns();

    private ArmourPatterns() {}

    @Override
    protected Map<ResourceLocation, List<String>> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, List<String>> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> entry : resources.listResources("patterns",
                id -> id.getNamespace().equals(ApocGuns.MODID) && id.getPath().endsWith(".json")).entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath().substring("patterns/".length(), file.getPath().length() - ".json".length());
            try (Reader reader = entry.getValue().openAsReader()) {
                List<String> patterns = new ArrayList<>();
                for (JsonElement e : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("patterns")) {
                    patterns.add(e.getAsString());
                }
                out.put(ResourceLocation.fromNamespaceAndPath(file.getNamespace(), path), List.copyOf(patterns));
            } catch (Exception e) {
                LOG.warn("Skipping the armour pattern list {}: {}", file, e.toString());
            }
        }
        return out;
    }

    @Override
    protected void apply(Map<ResourceLocation, List<String>> prepared, ResourceManager resources, ProfilerFiller profiler) {
        Pattern.setKnown(prepared);
    }
}
