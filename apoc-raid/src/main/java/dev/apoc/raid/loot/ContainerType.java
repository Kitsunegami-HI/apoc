package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * One kind of loot container, from {@code data/<namespace>/apoc_raid/container_type/<name>.json}: what it rolls and
 * how it searches. Its block entity names the kind ({@code "type"}); what the container looks like is its block and
 * {@code look} ({@link ContainerLook}), apart from the kind.
 *
 * @param value      what it holds is worth this many times as much as a plain container's ({@link LootByValue}); 0: it
 *                   holds nothing but what its loot table has
 * @param sorts      the sorts of thing it holds ({@link LootPool})
 * @param theme      what sort of place those are of ({@link LootPool}), wherever it stands; empty: the place's own
 * @param lootTable  what it holds besides, rolled as it is opened and has not been in the region's current epoch; its
 *                   conditions may ask about the region ({@code apoc_raid:region})
 * @param rows       rows of nine slots, 1-6
 * @param searchTime multiplies the time each slot takes to search (a safe is slow, wreckage quick)
 */
public record ContainerType(double value, List<String> sorts, Optional<ResourceLocation> theme, ResourceKey<LootTable> lootTable, int rows, float searchTime) {
    public static final Codec<ContainerType> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1000).optionalFieldOf("value", 0.0).forGetter(ContainerType::value),
            Codec.STRING.listOf().optionalFieldOf("sorts", List.of()).forGetter(ContainerType::sorts),
            ResourceLocation.CODEC.optionalFieldOf("theme").forGetter(ContainerType::theme),
            ResourceKey.codec(Registries.LOOT_TABLE).fieldOf("loot_table").forGetter(ContainerType::lootTable),
            Codec.intRange(1, 6).optionalFieldOf("rows", 3).forGetter(ContainerType::rows),
            Codec.floatRange(0.1f, 10f).optionalFieldOf("search_time", 1f).forGetter(ContainerType::searchTime)
    ).apply(i, ContainerType::new));

    /** The kind's name: {@code apoc_raid.container_type.<namespace>.<path, dots for slashes>} in the language files. */
    public static Component name(ResourceLocation type) {
        return Component.translatable("apoc_raid.container_type." + type.getNamespace() + "." + type.getPath().replace('/', '.'));
    }
}
