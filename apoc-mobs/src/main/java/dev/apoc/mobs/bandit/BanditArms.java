package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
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
    static ItemStack pick(ResourceLocation tier, RandomSource random) {
        List<Arm> all = LOADER.entries().values().stream().filter(arms -> arms.tier.equals(tier)).flatMap(arms -> arms.weapons.stream()).toList();
        return WeightedRandom.getRandomItem(random, all).map(arm -> arm.item.copy()).orElse(ItemStack.EMPTY);
    }

    /** A weapon: an item by its id, or with components. */
    public record Arm(Weight weight, ItemStack item) implements WeightedEntry {
        static final Codec<Arm> CODEC = RecordCodecBuilder.create(i -> i.group(
                BanditTier.Outfit.WEIGHT.optionalFieldOf("weight", Weight.of(1)).forGetter(Arm::weight),
                BanditTier.Outfit.ITEM.fieldOf("item").forGetter(Arm::item)
        ).apply(i, Arm::new));

        @Override
        public Weight getWeight() {
            return weight;
        }
    }
}
