package dev.apoc.medical.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.ApocMedical;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

/**
 * The keys other mods let a downed player use, from the resource packs: every file in
 * {@code assets/<namespace>/apoc_medical/downed_keys/}, added together. A file looks like
 * {@code {"keys": ["key.apoc_companion.command"]}}: key names ({@code KeyMapping#getName}) or whole key categories, as
 * in the client config's {@code keysWhileDowned}, and counted with it, so a mod's key works whatever an older config file
 * says. Not while out cold: then only chat, commands and the player list ({@link DownedKeys}). Client side; the server
 * still decides what a downed player may do.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DownedKeyFiles extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String DIRECTORY = "apoc_medical/downed_keys";

    /** One file's worth. */
    public record Entry(List<String> keys) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().fieldOf("keys").forGetter(Entry::keys)
        ).apply(i, Entry::new));
    }

    private static volatile Set<String> keys = Set.of();

    private DownedKeyFiles() {
        super(new Gson(), DIRECTORY);
    }

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new DownedKeyFiles());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Set<String> all = new HashSet<>();
        files.forEach((id, json) -> Entry.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> LOG.error("Skipping {} in assets/*/{}: {}", id, DIRECTORY, error))
                .ifPresent(e -> all.addAll(e.keys())));
        keys = Set.copyOf(all);
    }

    /** The key names and categories the resource packs let a downed player use. */
    public static Set<String> keys() {
        return keys;
    }
}
