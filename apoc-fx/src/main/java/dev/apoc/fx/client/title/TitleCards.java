package dev.apoc.fx.client.title;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.ApocFx;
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
 * The title cards of the resource packs: {@code assets/<namespace>/apoc_fx/titles/<file>.json}, each file several cards by
 * name; the id of one is {@code <namespace>:<file>/<name>}. Read again with every resource reload (F3+T). A card that does
 * not parse is logged and left out.
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TitleCards extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Codec<Map<String, JsonElement>> FILE = Codec.unboundedMap(Codec.STRING,
            Codec.PASSTHROUGH.xmap(d -> d.convert(JsonOps.INSTANCE).getValue(), j -> new com.mojang.serialization.Dynamic<>(JsonOps.INSTANCE, j)));

    private static Map<ResourceLocation, TitleCard> cards = Map.of();
    private static final Set<ResourceLocation> MISSING = new HashSet<>();

    private TitleCards() {
        super(new Gson(), "apoc_fx/titles");
    }

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new TitleCards());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, TitleCard> read = new HashMap<>();
        files.forEach((file, json) -> read.putAll(read(file, json)));
        cards = Map.copyOf(read);
        MISSING.clear();
        TitleFont.reload(resources);
        PictureSizes.clear();
        LOG.info("apoc-fx: {} title cards", cards.size());
    }

    /** The cards of one file, by id. */
    static Map<ResourceLocation, TitleCard> read(ResourceLocation file, JsonElement json) {
        Map<ResourceLocation, TitleCard> read = new HashMap<>();
        FILE.parse(JsonOps.INSTANCE, json).resultOrPartial(error -> LOG.error("title cards {}: {}", file, error)).ifPresent(all -> all.forEach((name, one) -> {
            ResourceLocation id = ResourceLocation.tryBuild(file.getNamespace(), file.getPath() + "/" + name);
            if (id == null) LOG.error("title cards {}: no id can end in \"{}\"", file, name);
            else TitleCard.CODEC.parse(JsonOps.INSTANCE, one).resultOrPartial(error -> LOG.error("title card {}: {}", id, error)).ifPresent(card -> read.put(id, card));
        }));
        return read;
    }

    /** The card of that id, or null (logged once) if no pack has it. */
    public static @Nullable TitleCard get(ResourceLocation id) {
        TitleCard card = cards.get(id);
        if (card == null && MISSING.add(id)) LOG.warn("no title card {}", id);
        return card;
    }
}
