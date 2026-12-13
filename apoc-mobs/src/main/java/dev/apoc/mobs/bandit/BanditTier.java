package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import dev.apoc.mobs.ApocMobs;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weight;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * How good a bandit is: {@code data/<namespace>/apoc_mobs/bandit_tier/<path>.json}. What it fights with is in
 * {@link BanditArms}, as that hangs on what mods are installed.
 *
 * @param health how much it has
 * @param spread how far its shots stray to either side, in degrees: two in three within it. Half as far up and down
 * @param raise  how many ticks it takes to bring its gun up, before the first round
 * @param burst  how many rounds it fires at a time
 * @param pause  how many ticks it waits between
 * @param range  how far off it opens fire, in blocks
 * @param armor  what it may be wearing
 * @param gun    how much its gun has left, of a new one's, if a mod wears guns ({@link dev.apoc.lib.service.GunWear})
 */
public record BanditTier(float health, float spread, int raise, Range burst, Range pause, float range, List<Outfit> armor, Share gun) {
    public static final Codec<BanditTier> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("health", 20F).forGetter(BanditTier::health),
            Codec.floatRange(0, 45).fieldOf("spread").forGetter(BanditTier::spread),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("raise", 10).forGetter(BanditTier::raise),
            Range.CODEC.fieldOf("burst").forGetter(BanditTier::burst),
            Range.CODEC.fieldOf("pause").forGetter(BanditTier::pause),
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("range", 28F).forGetter(BanditTier::range),
            // An outfit may carry neoforge:conditions, so one of another mod's armour is left out without it.
            ConditionalOps.decodeListWithElementConditions(Outfit.CODEC).optionalFieldOf("armor", List.of()).forGetter(BanditTier::armor),
            Share.CODEC.optionalFieldOf("gun", Share.ALL).forGetter(BanditTier::gun)
    ).apply(i, BanditTier::new));

    public static final CodecJsonLoader<BanditTier> LOADER = new CodecJsonLoader<>("apoc_mobs/bandit_tier", CODEC) {};

    /** The tier of those that are not said to be of another. */
    public static final ResourceLocation THUG = ApocMobs.id("thug");
    /** What one is whose tier is not in the data. */
    private static final BanditTier UNKNOWN = new BanditTier(20, 2.4F, 10, new Range(2, 3), new Range(30, 50), 28, List.of(), Share.ALL);

    public static BanditTier of(ResourceLocation id) {
        return LOADER.get(id).orElse(UNKNOWN);
    }

    /** What one wears: an outfit at random, by weight. */
    Map<EquipmentSlot, ItemStack> outfit(RandomSource random) {
        return WeightedRandom.getRandomItem(random, armor).map(Outfit::worn).orElse(Map.of());
    }

    /** From one number to another, both included: {@code [2, 4]}. */
    public record Range(int min, int max) {
        static final Codec<Range> CODEC = ExtraCodecs.POSITIVE_INT.listOf(2, 2).comapFlatMap(
                l -> l.get(0) <= l.get(1) ? DataResult.success(new Range(l.get(0), l.get(1))) : DataResult.error(() -> l + " is backwards"),
                r -> List.of(r.min, r.max));

        int sample(RandomSource random) {
            return random.nextIntBetweenInclusive(min, max);
        }
    }

    /** From one share of something to another: {@code [0.2, 0.5]}. */
    public record Share(double min, double max) {
        static final Share ALL = new Share(1, 1);
        static final Codec<Share> CODEC = Codec.doubleRange(0, 1).listOf(2, 2).comapFlatMap(
                l -> l.get(0) <= l.get(1) ? DataResult.success(new Share(l.get(0), l.get(1))) : DataResult.error(() -> l + " is backwards"),
                s -> List.of(s.min, s.max));

        double sample(RandomSource random) {
            return Mth.lerp(random.nextDouble(), min, max);
        }
    }

    /** Armour worn together. */
    public record Outfit(Weight weight, Map<EquipmentSlot, ItemStack> worn) implements WeightedEntry {
        /** An item by its id, or with components. */
        static final Codec<ItemStack> ITEM = Codec.withAlternative(ItemStack.SINGLE_ITEM_CODEC, ItemStack.SIMPLE_ITEM_CODEC);
        static final Codec<Weight> WEIGHT = Codec.intRange(0, 1_000_000).xmap(Weight::of, Weight::asInt);
        static final Codec<Outfit> CODEC = RecordCodecBuilder.create(i -> i.group(
                WEIGHT.optionalFieldOf("weight", Weight.of(1)).forGetter(Outfit::weight),
                ITEM.optionalFieldOf("head").forGetter(o -> o.in(EquipmentSlot.HEAD)),
                ITEM.optionalFieldOf("chest").forGetter(o -> o.in(EquipmentSlot.CHEST)),
                ITEM.optionalFieldOf("legs").forGetter(o -> o.in(EquipmentSlot.LEGS)),
                ITEM.optionalFieldOf("feet").forGetter(o -> o.in(EquipmentSlot.FEET))
        ).apply(i, (weight, head, chest, legs, feet) -> {
            Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
            head.ifPresent(item -> worn.put(EquipmentSlot.HEAD, item));
            chest.ifPresent(item -> worn.put(EquipmentSlot.CHEST, item));
            legs.ifPresent(item -> worn.put(EquipmentSlot.LEGS, item));
            feet.ifPresent(item -> worn.put(EquipmentSlot.FEET, item));
            return new Outfit(weight, worn);
        }));

        private Optional<ItemStack> in(EquipmentSlot slot) {
            return Optional.ofNullable(worn.get(slot));
        }

        @Override
        public Weight getWeight() {
            return weight;
        }
    }
}
