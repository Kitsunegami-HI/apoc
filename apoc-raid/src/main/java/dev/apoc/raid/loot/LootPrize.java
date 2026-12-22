package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * Something that turns up by chance behind certain locks, over and above what a container's budget buys ({@link
 * LootByValue}), and dear as it may be: from {@code data/<namespace>/apoc_raid/loot_prize/}.
 *
 * @param locks      behind a lock of one of these categories
 * @param structures in only these structures, ids and {@code #tags}; none: anywhere
 * @param theme      in only the places of this theme ({@link LootValues}); none: of any
 * @param sort       in containers of a kind that holds this sort
 * @param chance     in so many of them
 * @param items      one of these, by their weights
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record LootPrize(List<ResourceLocation> locks, List<ExtraCodecs.TagOrElementLocation> structures, Optional<ResourceLocation> theme,
                        String sort, double chance, List<LootPool.Entry> items) {
    public static final Codec<LootPrize> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().optionalFieldOf("locks", List.of()).forGetter(LootPrize::locks),
            ExtraCodecs.TAG_OR_ELEMENT_ID.listOf().optionalFieldOf("structures", List.of()).forGetter(LootPrize::structures),
            ResourceLocation.CODEC.optionalFieldOf("theme").forGetter(LootPrize::theme),
            Codec.STRING.fieldOf("sort").forGetter(LootPrize::sort),
            Codec.doubleRange(0, 1).fieldOf("chance").forGetter(LootPrize::chance),
            LootPool.Entry.CODEC.listOf().fieldOf("items").forGetter(LootPrize::items)
    ).apply(i, LootPrize::new));

    public static final CodecJsonLoader<LootPrize> LOADER = new CodecJsonLoader<>("apoc_raid/loot_prize", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Those there may be in a container of these {@code sorts}, behind {@code locked}, in a place of {@code theme}, in the structures {@code in}. Empty locks apply anywhere. */
    static List<LootPrize> of(List<String> sorts, Set<ResourceLocation> locked, ResourceLocation theme, List<Holder<Structure>> in) {
        return LOADER.entries().values().stream()
                .filter(prize -> sorts.contains(prize.sort) && LootPool.among(prize.structures, in)
                        && (prize.theme.isEmpty() || prize.theme.get().equals(theme))
                        && (prize.locks.isEmpty() || prize.locks.stream().anyMatch(locked::contains)))
                .toList();
    }
}
