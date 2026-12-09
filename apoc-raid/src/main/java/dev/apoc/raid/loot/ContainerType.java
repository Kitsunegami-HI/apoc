package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.RegionQuery;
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
 * @param lootTable  rolled when the container is opened and has not been rolled in the region's current epoch; its
 *                   conditions may ask about the region ({@code apoc_raid:region})
 * @param rows       rows of nine slots, 1-6
 * @param searchTime multiplies the time each slot takes to search (a safe is slow, wreckage quick)
 * @param tierBonus  added to the region's tier for the roll's {@code apoc_raid:region} conditions (kept within 1-5): the
 *                   better grades of container (#86) find what a higher tier would, from the same loot table
 */
public record ContainerType(ResourceKey<LootTable> lootTable, int rows, float searchTime, int tierBonus) {
    public static final Codec<ContainerType> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.LOOT_TABLE).fieldOf("loot_table").forGetter(ContainerType::lootTable),
            Codec.intRange(1, 6).optionalFieldOf("rows", 3).forGetter(ContainerType::rows),
            Codec.floatRange(0.1f, 10f).optionalFieldOf("search_time", 1f).forGetter(ContainerType::searchTime),
            Codec.intRange(-4, 4).optionalFieldOf("tier_bonus", 0).forGetter(ContainerType::tierBonus)
    ).apply(i, ContainerType::new));

    /** {@code region} as this kind rolls in it: its tier moved by {@link #tierBonus}, kept within 1-5. */
    public RegionQuery.Info rollingIn(RegionQuery.Info region) {
        if (tierBonus == 0) return region;
        int tier = Math.clamp(region.tier() + tierBonus, 1, 5);
        return new RegionQuery.Info(region.miasma(), region.depletion(), tier, region.regionType(), region.surge(), region.safeZone(), region.epoch());
    }

    /** The kind's name: {@code apoc_raid.container_type.<namespace>.<path, dots for slashes>} in the language files. */
    public static Component name(ResourceLocation type) {
        return Component.translatable("apoc_raid.container_type." + type.getNamespace() + "." + type.getPath().replace('/', '.'));
    }
}
