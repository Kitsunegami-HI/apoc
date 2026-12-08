package dev.apoc.lib.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import org.slf4j.Logger;

/**
 * A data-pack folder of JSON files read with a codec, the way every apoc mod loads its data (design: coupling rule 2).
 * Files carry {@code neoforge:conditions} as recipes do: one whose conditions fail (such as a monster pool entry for a
 * mod that is not installed) is skipped without a word. A file that does not parse is logged and skipped; the others
 * still load. /reload reads the folder again.
 *
 * <p>Register an instance in {@code AddReloadListenerEvent}. Data a client needs is the owner's to send, in
 * {@code OnDatapackSyncEvent}.
 */
public abstract class CodecJsonLoader<T> extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().create();

    private final String directory;
    private final Codec<Optional<T>> codec;
    private Map<ResourceLocation, T> entries = Map.of();

    /** @param directory the folder under {@code data/<namespace>/}, such as {@code apoc_raid/region_profile} */
    protected CodecJsonLoader(String directory, Codec<T> codec) {
        super(GSON, directory);
        this.directory = directory;
        this.codec = ConditionalOps.createConditionalCodec(codec);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        ConditionalOps<JsonElement> ops = makeConditionalOps();
        Map<ResourceLocation, T> loaded = new LinkedHashMap<>();
        int skipped = 0;
        for (Map.Entry<ResourceLocation, JsonElement> file : files.entrySet()) {
            DataResult<Optional<T>> parsed = codec.parse(ops, file.getValue());
            if (parsed.isError()) {
                LOG.error("Skipping {} in data/*/{}: {}", file.getKey(), directory, parsed.error().get().message());
                continue;
            }
            Optional<T> value = parsed.getOrThrow();
            if (value.isPresent()) loaded.put(file.getKey(), value.get());
            else skipped++;
        }
        entries = Map.copyOf(loaded);
        LOG.debug("Loaded {} from data/*/{} ({} left out by their conditions)", entries.size(), directory, skipped);
        onLoaded(entries);
    }

    /** Called after each load with what loaded; for owners that index or send it. */
    protected void onLoaded(Map<ResourceLocation, T> entries) {}

    public Map<ResourceLocation, T> entries() {
        return entries;
    }

    public Optional<T> get(ResourceLocation id) {
        return Optional.ofNullable(entries.get(id));
    }
}
