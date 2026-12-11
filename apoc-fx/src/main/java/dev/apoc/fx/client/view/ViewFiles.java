package dev.apoc.fx.client.view;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

/** The {@link View}s and the {@link Darkness} in the resource packs, read again with every resource reload (F3+T). */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ViewFiles extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String DIRECTORY = "apoc_fx/view";
    public static final ResourceLocation DARKNESS = ApocFx.id("apoc_fx/darkness.json");

    private static Map<ResourceLocation, View> views = Map.of();
    private static Darkness darkness = Darkness.STANDARD;
    private static final Set<ResourceLocation> MISSING = new HashSet<>();

    private ViewFiles() {
        super(new Gson(), DIRECTORY);
    }

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new ViewFiles());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, View> read = new HashMap<>();
        files.forEach((id, json) -> View.CODEC.parse(JsonOps.INSTANCE, json).resultOrPartial(error -> LOG.error("view {}: {}", id, error))
                .ifPresent(v -> read.put(id, v)));
        views = Map.copyOf(read);
        darkness = resources.getResource(DARKNESS).map(ViewFiles::darkness).orElse(Darkness.STANDARD);
        MISSING.clear();
        LOG.info("apoc-fx: {} views", views.size());
    }

    private static Darkness darkness(Resource file) {
        try (Reader in = file.openAsReader()) {
            return Darkness.CODEC.parse(JsonOps.INSTANCE, GsonHelper.parse(in)).resultOrPartial(error -> LOG.error("{}: {}", DARKNESS, error))
                    .orElse(Darkness.STANDARD);
        } catch (IOException | JsonParseException e) {
            LOG.error("{}", DARKNESS, e);
            return Darkness.STANDARD;
        }
    }

    /** The view with this id, or null (logged the first time) if no resource pack has it. */
    public static @Nullable View get(ResourceLocation id) {
        View v = views.get(id);
        if (v == null && MISSING.add(id)) LOG.warn("apoc-fx: no view {} in the resource packs; it shows nothing", id);
        return v;
    }

    public static Darkness darkness() {
        return darkness;
    }
}
