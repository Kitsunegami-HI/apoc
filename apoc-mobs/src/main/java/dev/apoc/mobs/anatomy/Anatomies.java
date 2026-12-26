package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ByEntity;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The anatomies the data packs carry ({@code data/<namespace>/apoc_mobs/anatomy/}; /reload reads them again), by entity
 * type, and the attachment each anatomical entity keeps its booking in.
 */
public final class Anatomies {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMobs.MODID);

    /** The booking: saved with the entity, not synced (this mod's own infected sync what clients need themselves). */
    public static final Supplier<AttachmentType<AnatomyState>> STATE = ATTACHMENTS.register("anatomy",
            () -> AttachmentType.builder(AnatomyState::new).serialize(AnatomyState.CODEC).build());

    public static final ByEntity<Anatomy> LOADER = new ByEntity<>("apoc_mobs/anatomy", Anatomy.CODEC, Anatomy::entities);

    private Anatomies() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        LOADER.register();
    }

    /** The anatomy of {@code type}, or null when it has none (it takes damage as vanilla does, nothing booked). */
    public static @Nullable Anatomy of(EntityType<?> type) {
        return LOADER.of(type);
    }

    /** {@code entity}'s booking, made on first use. */
    public static AnatomyState state(Entity entity) {
        return entity.getData(STATE);
    }
}
