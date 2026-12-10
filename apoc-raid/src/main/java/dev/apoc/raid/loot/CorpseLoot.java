package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * What a monster's corpse holds besides what the monster dropped ({@link LootByValue}), from
 * {@code data/<namespace>/apoc_raid/corpse_loot/}. Only those that leave a corpse have any use for it.
 *
 * @param entity the monsters, an id or a {@code #tag}; of files that name the same one, the best counts
 * @param value  what it is worth, in times a plain container's
 * @param sorts  the sorts of thing ({@link LootPool})
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record CorpseLoot(ExtraCodecs.TagOrElementLocation entity, double value, List<String> sorts) {
    public static final Codec<CorpseLoot> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("entity").forGetter(CorpseLoot::entity),
            Codec.doubleRange(0, 1000).fieldOf("value").forGetter(CorpseLoot::value),
            Codec.STRING.listOf().fieldOf("sorts").forGetter(CorpseLoot::sorts)
    ).apply(i, CorpseLoot::new));

    public static final CodecJsonLoader<CorpseLoot> LOADER = new CodecJsonLoader<>("apoc_raid/corpse_loot", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    private boolean isOf(EntityType<?> type) {
        return entity.tag() ? type.is(TagKey.create(Registries.ENTITY_TYPE, entity.id())) : EntityType.getKey(type).equals(entity.id());
    }

    /** What is said of the corpses of {@code type}. */
    public static Optional<CorpseLoot> of(EntityType<?> type) {
        return LOADER.entries().values().stream().filter(loot -> loot.isOf(type)).max(Comparator.comparingDouble(CorpseLoot::value));
    }

    /** What the corpse of one of {@code type} at {@code pos}, in a region of {@code tier}, holds. */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, EntityType<?> type, int tier, RandomSource random) {
        return of(type).map(loot -> LootByValue.roll(level, pos, loot.value * LootByValue.budget(level, pos, tier), loot.sorts, random)).orElse(List.of());
    }
}
