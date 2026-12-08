package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * One kind of loot container, from {@code data/<namespace>/apoc_raid/container_type/<name>.json}: what it rolls and
 * how it searches. The block is the same for every kind; its block entity names the kind ({@code "type"}).
 *
 * @param lootTable  rolled when the container is opened and has not been rolled in the region's current epoch; its
 *                   conditions may ask about the region ({@code apoc_raid:region})
 * @param rows       rows of nine slots, 1-6
 * @param searchTime multiplies the time each slot takes to search (a safe is slow, wreckage quick)
 */
public record ContainerType(ResourceKey<LootTable> lootTable, int rows, float searchTime) {
    public static final Codec<ContainerType> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.LOOT_TABLE).fieldOf("loot_table").forGetter(ContainerType::lootTable),
            Codec.intRange(1, 6).optionalFieldOf("rows", 3).forGetter(ContainerType::rows),
            Codec.floatRange(0.1f, 10f).optionalFieldOf("search_time", 1f).forGetter(ContainerType::searchTime)
    ).apply(i, ContainerType::new));

    /** The kind's name: {@code apoc_raid.container_type.<namespace>.<path, dots for slashes>} in the language files. */
    public static Component name(ResourceLocation type) {
        return Component.translatable("apoc_raid.container_type." + type.getNamespace() + "." + type.getPath().replace('/', '.'));
    }
}
