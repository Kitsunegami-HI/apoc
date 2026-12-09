package dev.apoc.fx.client.atmosphere;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.atmosphere.AtmosphereProfile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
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
 * The atmosphere profiles from the resource packs: {@code assets/<namespace>/apoc_fx/atmosphere/<path>.json}, id
 * {@code <namespace>:<path>}. Read again with every resource reload (F3+T). A file that does not parse is logged and
 * left out; a profile the server names that no pack has draws nothing (logged once).
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AtmosphereProfiles extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String DIRECTORY = "apoc_fx/atmosphere";

    private static Map<ResourceLocation, AtmosphereProfile> profiles = Map.of();
    private static final Set<ResourceLocation> MISSING = new HashSet<>();

    private AtmosphereProfiles() {
        super(new Gson(), DIRECTORY);
    }

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new AtmosphereProfiles());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, AtmosphereProfile> read = new HashMap<>();
        files.forEach((id, json) -> AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> LOG.error("atmosphere profile {}: {}", id, error))
                .ifPresent(p -> read.put(id, p)));
        profiles = Map.copyOf(read);
        MISSING.clear();
        LOG.info("apoc-fx: {} atmosphere profiles", profiles.size());
    }

    /** The profile with this id, or null (logged the first time) if no resource pack has it. */
    public static @Nullable AtmosphereProfile get(ResourceLocation id) {
        AtmosphereProfile p = profiles.get(id);
        if (p == null && MISSING.add(id)) LOG.warn("apoc-fx: no atmosphere profile {} in the resource packs; it draws nothing", id);
        return p;
    }
}
