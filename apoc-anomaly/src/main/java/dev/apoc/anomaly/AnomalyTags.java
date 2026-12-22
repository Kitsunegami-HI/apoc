package dev.apoc.anomaly;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** apoc-anomaly's own tags. */
public final class AnomalyTags {
    /** What no anomaly feels, though it lives. */
    public static final TagKey<EntityType<?>> UNFELT = entity("unfelt");
    /** What anomalies feel though it does not live: what is thrown to try them. */
    public static final TagKey<EntityType<?>> SETS_OFF = entity("sets_off");

    /** Who knows an anomaly when they see one, and walks round it; so does anyone tagged {@link #WARY_TAG}. */
    public static final TagKey<EntityType<?>> WARY = entity("wary");

    /** On a single creature ({@code Tags}): one that lives by an anomaly and knows it. */
    public static final String WARY_TAG = "apoc_anomaly.wary";

    private AnomalyTags() {}

    public static boolean wary(Entity who) {
        return who.getType().is(WARY) || who.getTags().contains(WARY_TAG);
    }

    private static TagKey<EntityType<?>> entity(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, ApocAnomaly.id(name));
    }
}
