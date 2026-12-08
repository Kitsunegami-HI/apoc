package dev.apoc.raid.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/**
 * A region type (city, military, frozen...): an entry of the public data-pack registry {@code apoc:region_type}, which
 * apoc-raid owns and the lib names ({@link ApocRegistries#REGION_TYPES}), so other mods can refer to a type by key or
 * tag. Files: {@code data/<namespace>/apoc/region_type/<name>.json}; sent to clients as they join; changes need the world
 * to be reloaded. What a type does in play (which biomes, tier, base miasma, safe zone) is in the region profiles, which
 * {@code /reload} reads again ({@link RegionProfile}).
 *
 * @param name what players see; by default the translation key {@code region_type.<namespace>.<name>}
 */
public record RegionType(Optional<Component> name) {
    public static final ResourceKey<Registry<RegionType>> KEY = ApocRegistries.dataRegistry(ApocRegistries.REGION_TYPES);

    public static final Codec<RegionType> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(RegionType::name)
    ).apply(i, RegionType::new));

    /** What players see for the type {@code id}. */
    public Component displayName(ResourceLocation id) {
        return name.orElseGet(() -> Component.translatable(Util.makeDescriptionId("region_type", id)));
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(KEY, CODEC, CODEC));
    }
}
