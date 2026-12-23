package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Things of one sort that containers may hold ({@link LootByValue}), from {@code data/<namespace>/apoc_raid/loot_pool/}:
 * the ammunition, the food. Any number of files may add to a sort; one for another mod's things carries
 * {@code neoforge:conditions}.
 *
 * @param theme      the places it is for ({@link LootValues} says which is which); of a sort that a place's theme has
 *                   nothing of, there is what there is at {@link #MILITARY} ones
 * @param structures of those, only these structures, ids and {@code #tags}; none: all of them
 * @param sort       what sort they are, as the kinds of container name them ({@link ContainerType#sorts})
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record LootPool(ResourceLocation theme, List<ExtraCodecs.TagOrElementLocation> structures, String sort, List<Entry> items) {
    /** What places are like that nothing else is said of. */
    public static final ResourceLocation MILITARY = ApocRaid.id("military");
    /** Homes, shops and offices: the towns. */
    public static final ResourceLocation CIVIL = ApocRaid.id("civil");

    /**
     * @param item   one of it
     * @param max    the most of it that lie together
     * @param weight how likely it is, next to the others
     * @param worth  what one is worth where nobody knows better ({@link LootByValue#worth}): without apoc-trade, say
     */
    public record Entry(ItemStack item, int max, double weight, Optional<Double> worth) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.withAlternative(ItemStack.SINGLE_ITEM_CODEC, BuiltInRegistries.ITEM.byNameCodec(), ItemStack::new).fieldOf("item").forGetter(Entry::item),
                Codec.intRange(1, 64).optionalFieldOf("max", 1).forGetter(Entry::max),
                Codec.doubleRange(0.001, 1000).optionalFieldOf("weight", 10.0).forGetter(Entry::weight),
                Codec.doubleRange(0.01, 1e6).optionalFieldOf("worth").forGetter(Entry::worth)
        ).apply(i, Entry::new));

        /** The most of it that go in a slot. Not worked out as the data loads: a gun mod's ammunition does not know it yet. */
        int most() {
            return Math.min(max, item.copy().getMaxStackSize());
        }
    }

    public static final Codec<LootPool> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("theme", MILITARY).forGetter(LootPool::theme),
            ExtraCodecs.TAG_OR_ELEMENT_ID.listOf().optionalFieldOf("structures", List.of()).forGetter(LootPool::structures),
            Codec.STRING.fieldOf("sort").forGetter(LootPool::sort),
            Entry.CODEC.listOf().fieldOf("items").forGetter(LootPool::items)
    ).apply(i, LootPool::new));

    public static final CodecJsonLoader<LootPool> LOADER = new CodecJsonLoader<>("apoc_raid/loot_pool", CODEC) {};

    /** Everything of these {@code sorts} that there may be at {@code pos}. */
    public static List<Entry> at(ServerLevel level, BlockPos pos, List<String> sorts) {
        return at(level, pos, LootValues.at(level, pos).theme(), sorts);
    }

    /** The same if it were a place of {@code theme}. */
    public static List<Entry> at(ServerLevel level, BlockPos pos, ResourceLocation theme, List<String> sorts) {
        List<Holder<Structure>> in = LootValues.structures(level, pos);
        return sorts.stream().flatMap(sort -> {
            List<LootPool> own = of(theme, sort, in);
            return (own.isEmpty() ? of(MILITARY, sort, in) : own).stream();
        }).flatMap(pool -> pool.items.stream()).toList();
    }

    private static List<LootPool> of(ResourceLocation theme, String sort, List<Holder<Structure>> in) {
        return LOADER.entries().values().stream().filter(pool -> pool.theme.equals(theme) && pool.sort.equals(sort) && among(pool.structures, in)).toList();
    }

    /** Whether one of the structures {@code in} is among {@code structures}, ids and {@code #tags}, or those name none. */
    static boolean among(List<ExtraCodecs.TagOrElementLocation> structures, List<Holder<Structure>> in) {
        return structures.isEmpty() || structures.stream().anyMatch(wanted -> in.stream().anyMatch(structure ->
                wanted.tag() ? structure.is(TagKey.create(Registries.STRUCTURE, wanted.id())) : structure.is(wanted.id())));
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
