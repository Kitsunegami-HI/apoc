package dev.apoc.gear.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Pattern;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/**
 * Which patterns each piece has, as the resource packs say ({@code assets/<namespace>/patterns/<item>.json}:
 * {@code {"patterns": ["skull"]}}): what its item model's overrides and worn sheets are for. A pattern a pack does not
 * list is drawn plain.
 */
final class Patterns extends SimplePreparableReloadListener<Map<ResourceLocation, List<String>>> {
    private static final Logger LOG = LogUtils.getLogger();
    static final Patterns INSTANCE = new Patterns();
    private static volatile Map<ResourceLocation, List<String>> known = Map.of();

    private Patterns() {}

    /** The item property {@code apoc_gear:pattern}: 0 plain (or a pattern not listed), else its place in the list from 1. */
    static float index(ItemStack stack) {
        String pattern = Pattern.of(stack);
        if (pattern == null) return 0;
        int i = known.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()), List.of()).indexOf(pattern);
        return i + 1;
    }

    /** {@code stack}'s pattern if its item lists it, else null (plain). */
    static String listed(ItemStack stack) {
        return index(stack) > 0 ? Pattern.of(stack) : null;
    }

    @Override
    protected Map<ResourceLocation, List<String>> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, List<String>> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> entry : resources.listResources("patterns", id -> id.getPath().endsWith(".json")).entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath().substring("patterns/".length(), file.getPath().length() - ".json".length());
            try (Reader reader = entry.getValue().openAsReader()) {
                List<String> patterns = new ArrayList<>();
                for (JsonElement e : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("patterns")) patterns.add(e.getAsString());
                out.put(ResourceLocation.fromNamespaceAndPath(file.getNamespace(), path), List.copyOf(patterns));
            } catch (Exception e) {
                LOG.warn("Skipping the pattern list {}: {}", file, e.toString());
            }
        }
        return out;
    }

    @Override
    protected void apply(Map<ResourceLocation, List<String>> prepared, ResourceManager resources, ProfilerFiller profiler) {
        known = Map.copyOf(prepared);
    }

    static ResourceLocation property() {
        return ApocGear.id("pattern");
    }
}
