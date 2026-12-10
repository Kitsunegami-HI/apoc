package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Things of one sort that containers may hold ({@link LootByValue}), from {@code data/<namespace>/apoc_raid/loot_pool/}:
 * the ammunition, the food. Any number of files may add to a sort; one for another mod's things carries
 * {@code neoforge:conditions}.
 *
 * @param theme the places it is for ({@link LootValues} says which is which)
 * @param sort  what sort they are, as the kinds of container name them ({@link ContainerType#sorts})
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record LootPool(ResourceLocation theme, String sort, List<Entry> items) {
    /** What places are like that nothing else is said of. */
    public static final ResourceLocation MILITARY = ApocRaid.id("military");

    /**
     * @param item   one of it
     * @param max    the most of it that lie together
     * @param weight how likely it is, next to the others
     * @param worth  what one is worth where nobody knows better ({@link LootByValue#worth}): without apoc-trade, say
     */
    public record Entry(ItemStack item, int max, int weight, Optional<Double> worth) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.withAlternative(ItemStack.SINGLE_ITEM_CODEC, BuiltInRegistries.ITEM.byNameCodec(), ItemStack::new).fieldOf("item").forGetter(Entry::item),
                Codec.intRange(1, 64).optionalFieldOf("max", 1).forGetter(Entry::max),
                Codec.intRange(1, 1000).optionalFieldOf("weight", 10).forGetter(Entry::weight),
                Codec.doubleRange(0.01, 1e6).optionalFieldOf("worth").forGetter(Entry::worth)
        ).apply(i, Entry::new));

        public Entry {
            max = Math.min(max, item.getMaxStackSize());
        }
    }

    public static final Codec<LootPool> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("theme", MILITARY).forGetter(LootPool::theme),
            Codec.STRING.fieldOf("sort").forGetter(LootPool::sort),
            Entry.CODEC.listOf().fieldOf("items").forGetter(LootPool::items)
    ).apply(i, LootPool::new));

    public static final CodecJsonLoader<LootPool> LOADER = new CodecJsonLoader<>("apoc_raid/loot_pool", CODEC) {};

    /** Everything of these {@code sorts} that places of this {@code theme} may hold. */
    static List<Entry> of(ResourceLocation theme, List<String> sorts) {
        return LOADER.entries().values().stream().filter(pool -> pool.theme.equals(theme) && sorts.contains(pool.sort))
                .flatMap(pool -> pool.items.stream()).toList();
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
