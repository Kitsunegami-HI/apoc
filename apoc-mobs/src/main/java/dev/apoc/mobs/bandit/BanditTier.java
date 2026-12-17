package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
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
import net.neoforged.neoforge.common.conditions.ConditionalOps;

/**
 * How good a bandit is: {@code data/<namespace>/apoc_mobs/bandit_tier/<path>.json}. How it sees and hears, and how it
 * shoots, are data of their own it names ({@link Senses}, {@link Marksmanship}); what it fights with is in
 * {@link BanditArms}, as that hangs on what mods are installed.
 *
 * @param health       how much it has
 * @param senses       how it sees and hears
 * @param marksmanship how it shoots
 * @param tactics      how it fights besides
 * @param magazines    how many full magazines it carries besides the one in its gun; out of them, it is out
 * @param armor        what it may be wearing
 * @param gun          how much its gun has left, of a new one's, if a mod wears guns ({@link dev.apoc.lib.service.GunWear})
 * @param ammoDrop     rounds for its gun it leaves dead, however many it fired
 * @param throwables   what it may carry to throw: each so many, as likely as it says
 * @param speed        how fast it goes (its movement speed attribute); a bandit's own without it
 * @param rounds       the special round (a guns mod's, through lib's {@link dev.apoc.lib.service.GunRounds}) its gun is
 *                     loaded with each time, and its dropped rounds are of; ordinary ones without it
 * @param solo         whether it keeps to itself: in no squad, calling no one, heeding no one's call (a boss alone)
 * @param home         where it keeps to, about where it came; a bandit's {@code 16} blocks each way without it
 * @param skin         its own look, a player's skin; one of the bandits' without it
 * @param name         what it is called, a translation key; its type's name without it
 */
public record BanditTier(float health, ResourceLocation senses, ResourceLocation marksmanship, ResourceLocation tactics,
        Marksmanship.Range magazines, List<Outfit> armor, Share gun, Marksmanship.Range ammoDrop, List<Throwable> throwables,
        Optional<Float> speed, Optional<ResourceLocation> rounds, boolean solo, Optional<Home> home, Optional<ResourceLocation> skin,
        Optional<String> name) {
    /** The tier of those that are not said to be of another; and the senses and marksmanship of tiers that name none. */
    public static final ResourceLocation THUG = ApocMobs.id("thug");

    public static final Codec<BanditTier> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("health", 20F).forGetter(BanditTier::health),
            ResourceLocation.CODEC.optionalFieldOf("senses", THUG).forGetter(BanditTier::senses),
            ResourceLocation.CODEC.optionalFieldOf("marksmanship", THUG).forGetter(BanditTier::marksmanship),
            ResourceLocation.CODEC.optionalFieldOf("tactics", THUG).forGetter(BanditTier::tactics),
            Marksmanship.Range.CODEC.optionalFieldOf("magazines", new Marksmanship.Range(3, 3)).forGetter(BanditTier::magazines),
            // An outfit may carry neoforge:conditions, so one of another mod's armour is left out without it.
            ConditionalOps.decodeListWithElementConditions(Outfit.CODEC).optionalFieldOf("armor", List.of()).forGetter(BanditTier::armor),
            Share.CODEC.optionalFieldOf("gun", Share.ALL).forGetter(BanditTier::gun),
            Marksmanship.Range.CODEC.optionalFieldOf("ammo_drop", new Marksmanship.Range(0, 0)).forGetter(BanditTier::ammoDrop),
            ConditionalOps.decodeListWithElementConditions(Throwable.CODEC).optionalFieldOf("throwables", List.of()).forGetter(BanditTier::throwables),
            Codec.floatRange(0.01F, 1).optionalFieldOf("speed").forGetter(BanditTier::speed),
            ResourceLocation.CODEC.optionalFieldOf("rounds").forGetter(BanditTier::rounds),
            Codec.BOOL.optionalFieldOf("solo", false).forGetter(BanditTier::solo),
            Home.CODEC.optionalFieldOf("home").forGetter(BanditTier::home),
            ResourceLocation.CODEC.optionalFieldOf("skin").forGetter(BanditTier::skin),
            Codec.STRING.optionalFieldOf("name").forGetter(BanditTier::name)
    ).apply(i, BanditTier::new));

    public static final CodecJsonLoader<BanditTier> LOADER = new CodecJsonLoader<>("apoc_mobs/bandit_tier", CODEC) {};

    /** What one is whose tier is not in the data. */
    private static final BanditTier UNKNOWN = new BanditTier(20, THUG, THUG, THUG, new Marksmanship.Range(3, 3), List.of(), Share.ALL,
            new Marksmanship.Range(0, 0), List.of(), Optional.empty(), Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.empty());

    public static BanditTier of(ResourceLocation id) {
        return LOADER.get(id).orElse(UNKNOWN);
    }

    /** How it sees and hears. */
    public Senses sensing() {
        return Senses.of(senses);
    }

    /** How it shoots. */
    public Marksmanship shooting() {
        return Marksmanship.of(marksmanship);
    }

    /** How it fights besides. */
    public dev.apoc.mobs.npc.Tactics fighting() {
        return dev.apoc.mobs.npc.Tactics.of(tactics);
    }

    /** What one wears: an outfit at random, by weight. */
    Map<EquipmentSlot, ItemStack> outfit(RandomSource random) {
        return WeightedRandom.getRandomItem(random, armor).map(Outfit::worn).orElse(Map.of());
    }

    /** What it gives one to carry to throw: {@code count} of {@code item}, as likely as {@code chance}. */
    List<ItemStack> pouch(RandomSource random) {
        List<ItemStack> pouch = new java.util.ArrayList<>();
        for (Throwable t : throwables) {
            if (random.nextFloat() >= t.chance()) continue;
            // In stacks as they stack (a stack over its size is not saved).
            for (int n = t.count().sample(random), most = Math.max(1, t.item().getMaxStackSize()); n > 0; n -= most) {
                pouch.add(t.item().copyWithCount(Math.min(n, most)));
            }
        }
        return pouch;
    }

    /**
     * Where one keeps to, round where it came: no more than {@code reach} blocks off level with it, nor further than
     * {@code below} blocks down or {@code above} up (a building's floors and not its cellar or roof, as a column, which
     * turns with the building as a box would not); and after whom it goes no more than {@code chase} blocks beyond that.
     * Out of it with no one to fight, it goes back.
     */
    public record Home(int reach, int below, int above, int chase) {
        static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 256).fieldOf("reach").forGetter(Home::reach),
                Codec.intRange(0, 256).optionalFieldOf("below", 256).forGetter(Home::below),
                Codec.intRange(0, 256).optionalFieldOf("above", 256).forGetter(Home::above),
                Codec.intRange(0, 256).optionalFieldOf("chase", 256).forGetter(Home::chase)
        ).apply(i, Home::new));

        /** Whether {@code pos} is in it, round {@code centre}. */
        public boolean holds(net.minecraft.core.BlockPos centre, net.minecraft.core.BlockPos pos) {
            int dx = pos.getX() - centre.getX(), dz = pos.getZ() - centre.getZ(), dy = pos.getY() - centre.getY();
            return (long) dx * dx + (long) dz * dz <= (long) reach * reach && dy >= -below && dy <= above;
        }

        /** Whether one at {@code at} is near enough to it, round {@code centre}, to go after. */
        public boolean within(net.minecraft.core.BlockPos centre, net.minecraft.world.phys.Vec3 at) {
            double dx = at.x - (centre.getX() + 0.5), dz = at.z - (centre.getZ() + 0.5), far = (double) reach + chase;
            return dx * dx + dz * dz <= far * far;
        }
    }

    /** Something to throw it may carry. */
    public record Throwable(ItemStack item, Marksmanship.Range count, float chance) {
        static final Codec<Throwable> CODEC = RecordCodecBuilder.create(i -> i.group(
                Outfit.ITEM.fieldOf("item").forGetter(Throwable::item),
                Marksmanship.Range.CODEC.optionalFieldOf("count", new Marksmanship.Range(1, 1)).forGetter(Throwable::count),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(Throwable::chance)
        ).apply(i, Throwable::new));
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
