package dev.apoc.instance;

import dev.apoc.lib.data.CodecJsonLoader;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** The kinds of instance there are ({@link InstanceKind}), read again with {@code /reload}. */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class InstanceKinds extends CodecJsonLoader<InstanceKind> {
    private static volatile Map<ResourceLocation, InstanceKind> kinds = Map.of();

    private InstanceKinds() {
        super("apoc_instance/instance", InstanceKind.CODEC);
    }

    @SubscribeEvent
    static void onReload(AddReloadListenerEvent event) {
        event.addListener(new InstanceKinds());
    }

    @Override
    protected void onLoaded(Map<ResourceLocation, InstanceKind> entries) {
        kinds = new TreeMap<>(entries);
    }

    public static Optional<InstanceKind> of(ResourceLocation id) {
        return Optional.ofNullable(kinds.get(id));
    }

    public static Collection<ResourceLocation> ids() {
        return kinds.keySet();
    }
}
