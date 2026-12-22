package dev.apoc.raid.supply;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.loot.LootPrize;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * What survivors' supplies are, one kind to a crate: food, medicine, weapons. From
 * {@code data/<namespace>/apoc_raid/supply_theme/}.
 *
 * @param weight     how likely this one is, next to the others
 * @param rows       how many rows of slots the crate has
 * @param searchTime how long searching it takes, next to a crate anywhere
 * @param rolls      what is bought for it
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record SupplyTheme(double weight, int rows, float searchTime, List<Roll> rolls) {
    /**
     * Some of what is in it.
     *
     * @param times  this many times over, each drawn anew
     * @param chance the chance of each
     * @param from   out of one of these, by their weights
     */
    public record Roll(int times, double chance, List<Choice> from) {
        static final Codec<Roll> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 16).optionalFieldOf("times", 1).forGetter(Roll::times),
                Codec.doubleRange(0, 1).optionalFieldOf("chance", 1.0).forGetter(Roll::chance),
                Choice.CODEC.listOf().fieldOf("from").forGetter(Roll::from)
        ).apply(i, Roll::new));
    }

    /**
     * Something it may be bought from: what containers hold ({@link LootPool}), or things named here.
     *
     * @param weight   next to the roll's others
     * @param budget   what is spent, half as much up to half as much again ({@link LootByValue#spend})
     * @param pools    loot pools, wherever else they are for; one that is not there (its mod is missing) counts for nothing
     * @param items    more things, as in a loot pool
     * @param fallback only for when none of the others has anything
     */
    public record Choice(double weight, double budget, List<ResourceLocation> pools, List<LootPool.Entry> items, boolean fallback) {
        static final Codec<Choice> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(0.001, 1000).optionalFieldOf("weight", 1.0).forGetter(Choice::weight),
                Codec.doubleRange(1, 1e6).fieldOf("budget").forGetter(Choice::budget),
                ResourceLocation.CODEC.listOf().optionalFieldOf("pools", List.of()).forGetter(Choice::pools),
                LootPool.Entry.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Choice::items),
                Codec.BOOL.optionalFieldOf("fallback", false).forGetter(Choice::fallback)
        ).apply(i, Choice::new));

        /** What there is of it here. Nothing mythic: that is the jackpot's. */
        List<LootPool.Entry> entries() {
            Map<ResourceLocation, LootPool> all = LootPool.LOADER.entries();
            List<LootPool.Entry> entries = new ArrayList<>(items);
            for (ResourceLocation pool : pools) if (all.containsKey(pool)) entries.addAll(all.get(pool).items());
            entries.removeIf(e -> Quality.of(e.item()) == Quality.MYTHIC);
            return entries;
        }
    }

    public static final Codec<SupplyTheme> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1000).optionalFieldOf("weight", 10.0).forGetter(SupplyTheme::weight),
            Codec.intRange(1, 6).optionalFieldOf("rows", 3).forGetter(SupplyTheme::rows),
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("search_time", 1f).forGetter(SupplyTheme::searchTime),
            Roll.CODEC.listOf().fieldOf("rolls").forGetter(SupplyTheme::rolls)
    ).apply(i, SupplyTheme::new));

    public static final CodecJsonLoader<SupplyTheme> LOADER = new CodecJsonLoader<>("apoc_raid/supply_theme", CODEC) {};
    /** The prize ({@link LootPrize}) whose items the jackpot is one of. */
    public static final ResourceLocation JACKPOT = ApocRaid.id("mythic_jackpot");

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** One of the themes, by their weights; empty if there are none. */
    public static Optional<ResourceLocation> pick(RandomSource random) {
        List<Map.Entry<ResourceLocation, SupplyTheme>> all = LOADER.entries().entrySet().stream().filter(e -> e.getValue().weight() > 0).toList();
        double at = random.nextDouble() * all.stream().mapToDouble(e -> e.getValue().weight()).sum();
        for (Map.Entry<ResourceLocation, SupplyTheme> one : all) if ((at -= one.getValue().weight()) < 0) return Optional.of(one.getKey());
        return all.isEmpty() ? Optional.empty() : Optional.of(all.getLast().getKey());
    }

    /** What the theme {@code id} is called. */
    public static Component name(ResourceLocation id) {
        return Component.translatable("supply_theme." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
    }

    /** What one crate of it holds, in any order: at most as many things as it has slots. */
    public List<ItemStack> fill(double jackpot, RandomSource random) {
        List<ItemStack> all = new ArrayList<>();
        LootPrize mythic = LootPrize.LOADER.entries().get(JACKPOT);
        if (mythic != null && random.nextDouble() < jackpot) LootByValue.prize(mythic.items(), random).ifPresent(all::add);
        for (Roll roll : rolls) {
            for (int i = 0; i < roll.times(); i++) {
                if (random.nextDouble() < roll.chance()) all.addAll(buy(roll, random));
            }
        }
        return all.size() > rows * 9 ? all.subList(0, rows * 9) : all;
    }

    private static List<ItemStack> buy(Roll roll, RandomSource random) {
        List<Choice> there = roll.from().stream().filter(c -> !c.fallback() && !c.entries().isEmpty()).toList();
        if (there.isEmpty()) there = roll.from().stream().filter(c -> c.fallback() && !c.entries().isEmpty()).toList();
        double at = random.nextDouble() * there.stream().mapToDouble(Choice::weight).sum();
        for (Choice choice : there) if ((at -= choice.weight()) < 0) return LootByValue.buy(choice.budget(), choice.entries(), random);
        return List.of();
    }
}
