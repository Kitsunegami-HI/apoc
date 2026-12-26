package dev.apoc.mobs;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/**
 * A data-pack folder whose every file says something of some entity types ({@code entities}), looked up by the type. A
 * type two files name goes by the one read last; a type that is not installed is passed over; either is logged.
 */
public final class ByEntity<T> extends CodecJsonLoader<T> {
    private static final Logger LOG = LogUtils.getLogger();

    private final String folder;
    private final Function<T, List<ResourceLocation>> entities;
    private Map<EntityType<?>, T> byType = Map.of();

    /** @param folder the folder under {@code data/<namespace>/} */
    public ByEntity(String folder, Codec<T> codec, Function<T, List<ResourceLocation>> entities) {
        super(folder, codec);
        this.folder = folder;
        this.entities = entities;
    }

    /** Has it read with the server's data. */
    public void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(this));
    }

    @Override
    protected void onLoaded(Map<ResourceLocation, T> loaded) {
        Map<EntityType<?>, T> index = new HashMap<>();
        loaded.forEach((id, value) -> entities.apply(value).forEach(entity -> {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(entity).orElse(null);
            if (type == null) {
                LOG.warn("{} in data/*/{} names {}, which is not installed; skipped", id, folder, entity);
            } else if (index.put(type, value) != null) {
                LOG.warn("{} in data/*/{} names {}, which another file already has; {} wins", id, folder, entity, id);
            }
        }));
        byType = Map.copyOf(index);
    }

    /** What is said of {@code type}, or null for nothing. */
    public @Nullable T of(EntityType<?> type) {
        return byType.get(type);
    }
}
