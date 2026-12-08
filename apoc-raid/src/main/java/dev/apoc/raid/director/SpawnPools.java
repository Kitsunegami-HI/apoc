package dev.apoc.raid.director;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/** The spawn pools the data packs carry ({@code data/<namespace>/apoc_raid/spawn_pool/}); /reload reads them again. */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SpawnPools {
    private static final Logger LOG = LogUtils.getLogger();

    public static final CodecJsonLoader<SpawnPool> LOADER = new CodecJsonLoader<>("apoc_raid/spawn_pool", SpawnPool.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, SpawnPool> pools) {
            pools.forEach((id, pool) -> pool.entries().stream()
                    .filter(e -> e.type().isEmpty())
                    .forEach(e -> LOG.warn("Spawn pool {} names {}, which is not installed; the entry is skipped", id, e.entity())));
        }
    };

    private SpawnPools() {}

    public static List<SpawnPool> all() {
        return List.copyOf(LOADER.entries().values());
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
