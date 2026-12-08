package dev.apoc.lib.attach;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** The attachment types every apoc mod shares; registered once, here. */
public final class ApocAttachments {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocLib.MODID);

    /** On entities: where they came from. Kept with the entity; an unmarked entity is {@link SpawnOrigin#UNKNOWN}. */
    public static final Supplier<AttachmentType<SpawnOrigin>> SPAWN_ORIGIN = TYPES.register("spawn_origin",
            () -> AttachmentType.builder(() -> SpawnOrigin.UNKNOWN)
                    .serialize(SpawnOrigin.CODEC, o -> o.kind() != SpawnOrigin.Kind.UNKNOWN)
                    .build());

    /** On entities: the dimension changes they are allowed. Not kept through death. */
    public static final Supplier<AttachmentType<List<TravelPermit>>> TRAVEL_PERMITS = TYPES.register("travel_permit",
            () -> AttachmentType.<List<TravelPermit>>builder(() -> List.of())
                    .serialize(TravelPermit.CODEC.listOf(), l -> !l.isEmpty())
                    .build());

    private ApocAttachments() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }
}
