package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weight;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.item.ItemStack;

/**
 * What the bandits of a tier may fight with: {@code data/<namespace>/apoc_mobs/bandit_arms/<path>.json}. All the files of
 * one tier count together, so a gun mod's guns go in a file of their own, with {@code neoforge:conditions}.
 */
public record BanditArms(ResourceLocation tier, List<Arm> weapons) {
    public static final Codec<BanditArms> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("tier").forGetter(BanditArms::tier),
            Arm.CODEC.listOf().fieldOf("weapons").forGetter(BanditArms::weapons)
    ).apply(i, BanditArms::new));

    public static final CodecJsonLoader<BanditArms> LOADER = new CodecJsonLoader<>("apoc_mobs/bandit_arms", CODEC) {};

    /** One of the weapons of {@code tier}, at random by weight; empty if there are none. */
    public static ItemStack pick(ResourceLocation tier, RandomSource random) {
        List<Arm> all = LOADER.entries().values().stream().filter(arms -> arms.tier.equals(tier)).flatMap(arms -> arms.weapons.stream()).toList();
        return WeightedRandom.getRandomItem(random, all).map(arm -> arm.chosen().copy()).orElse(ItemStack.EMPTY);
    }

    /** {@code item}, or {@code fallback} when {@code item} is no gun {@link Firearms} knows (a gun pack not installed). */
    static ItemStack chosen(ItemStack item, Optional<ItemStack> fallback) {
        return fallback.isPresent() && Firearms.of(item) == null ? fallback.get() : item;
    }

    /** A weapon: an item by its id, or with components, and an optional fallback when a gun pack is missing. */
    public record Arm(Weight weight, ItemStack item, Optional<ItemStack> fallback) implements WeightedEntry {
        static final Codec<Arm> CODEC = RecordCodecBuilder.create(i -> i.group(
                BanditTier.Outfit.WEIGHT.optionalFieldOf("weight", Weight.of(1)).forGetter(Arm::weight),
                BanditTier.Outfit.ITEM.fieldOf("item").forGetter(Arm::item),
                BanditTier.Outfit.ITEM.optionalFieldOf("fallback").forGetter(Arm::fallback)
        ).apply(i, Arm::new));

        /** {@link #item}, or {@link #fallback} when {@code item} is no gun {@link Firearms} knows. */
        public ItemStack chosen() {
            return BanditArms.chosen(item, fallback);
        }

        @Override
        public Weight getWeight() {
            return weight;
        }
    }
}
