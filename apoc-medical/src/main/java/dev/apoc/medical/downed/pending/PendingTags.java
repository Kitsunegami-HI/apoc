package dev.apoc.medical.downed.pending;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/**
 * Stand-ins for lib contracts that are asked for but not released yet. Delete each once the lib has it.
 */
public final class PendingTags {
    private PendingTags() {}

    /**
     * Entities a downed player may still right-click. Contract request #21: it becomes
     * {@code ApocTags.Entities.INTERACTABLE_WHILE_DOWNED}, under the same name, so data filling it needs no change.
     */
    public static final TagKey<EntityType<?>> ENTITY_INTERACTABLE_WHILE_DOWNED =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("apoc", "interactable_while_downed"));
}
