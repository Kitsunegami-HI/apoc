package dev.apoc.mobs.anatomy;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.ApocMobs;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * The anatomies the data packs carry ({@code data/<namespace>/apoc_mobs/anatomy/}; /reload reads them again), by entity
 * type, and the attachment each anatomical entity keeps its booking in.
 */
public final class Anatomies {
    private static final Logger LOG = LogUtils.getLogger();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMobs.MODID);

    /** The booking: saved with the entity, not synced (this mod's own infected sync what clients need themselves). */
    public static final Supplier<AttachmentType<AnatomyState>> STATE = ATTACHMENTS.register("anatomy",
            () -> AttachmentType.builder(AnatomyState::new).serialize(AnatomyState.CODEC).build());

    private static Map<EntityType<?>, Anatomy> byType = Map.of();

    public static final CodecJsonLoader<Anatomy> LOADER = new CodecJsonLoader<>("apoc_mobs/anatomy", Anatomy.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Anatomy> anatomies) {
            Map<EntityType<?>, Anatomy> index = new HashMap<>();
            anatomies.forEach((id, anatomy) -> anatomy.entities().forEach(entity -> {
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(entity).orElse(null);
                if (type == null) {
                    LOG.warn("Anatomy {} names {}, which is not installed; skipped", id, entity);
                } else if (index.put(type, anatomy) != null) {
                    LOG.warn("Anatomy {} names {}, which another anatomy already has; {} wins", id, entity, id);
                }
            }));
            byType = Map.copyOf(index);
        }
    };

    private Anatomies() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(Anatomies::addLoader);
    }

    private static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** The anatomy of {@code type}, or null when it has none (it takes damage as vanilla does, nothing booked). */
    public static @Nullable Anatomy of(EntityType<?> type) {
        return byType.get(type);
    }

    /** {@code entity}'s booking, made on first use. */
    public static AnatomyState state(Entity entity) {
        return entity.getData(STATE);
    }
}
