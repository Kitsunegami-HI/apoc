package dev.apoc.instance.story;

import dev.apoc.instance.ApocInstance;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** The {@link Story stories} there are, read again with {@code /reload}. */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Stories extends CodecJsonLoader<Story> {
    private static volatile Map<ResourceLocation, Story> stories = Map.of();

    private Stories() {
        super("apoc_instance/story", Story.CODEC);
    }

    @SubscribeEvent
    static void onReload(AddReloadListenerEvent event) {
        event.addListener(new Stories());
    }

    @Override
    protected void onLoaded(Map<ResourceLocation, Story> entries) {
        stories = entries;
    }

    public static Optional<Story> of(ResourceLocation id) {
        return Optional.ofNullable(stories.get(id));
    }
}
