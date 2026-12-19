package dev.apoc.mobs.bandit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weight;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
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
 * @param crew         the crew it belongs to, if one ({@link Crew}): a boss squad, its own squad and no one else's
 * @param gear         what it wears in apoc-gear's slots (through lib's {@link dev.apoc.lib.service.GearQuery}): one of
 *                     each slot's, by weight; it leaves them dead
 * @param drops        what else it leaves dead: each so many, as likely as it says; one of several ({@link Drop})
 * @param sidearm      a second weapon it carries, if any ({@link Sidearm}): taken up near whom it fights, or with the first
 *                     run dry
 * @param melee        a close-quarters weapon ({@link Melee}): drawn within reach of a foe or when all guns are dry
 * @param sniper       instant-hit sniper rules ({@link Sniper}): per-shot hit escalation, damage, and red laser sight
 * @param hound        companion hound rules ({@link Hound}): summoned wolf that respawns until a foe closes in
 * @param biomeCamo    whether its armour takes the biome's camouflage pattern (`apoc_guns:pattern`) upon spawning
 * @param rail         overhead ceiling-rail movement and power-loss paralysis rules ({@link Rail})
 */
public record BanditTier(float health, ResourceLocation senses, ResourceLocation marksmanship, ResourceLocation tactics,
        Marksmanship.Range magazines, List<Outfit> armor, Share gun, Marksmanship.Range ammoDrop, List<Throwable> throwables,
        Optional<Float> speed, Optional<ResourceLocation> rounds, boolean solo, Optional<Home> home, Optional<ResourceLocation> skin,
        Optional<String> name, Optional<Crew> crew, List<Worn> gear, List<Drop> drops, Optional<Sidearm> sidearm,
        Optional<Melee> melee, Optional<Sniper> sniper, Optional<Hound> hound, boolean biomeCamo, Optional<Rail> rail) {
    /** The tier of those that are not said to be of another; and the senses and marksmanship of tiers that name none. */
    public static final ResourceLocation THUG = ApocMobs.id("thug");

    /** Its fields, read as two groups (one codec takes sixteen at most), out of one object. */
    private record Plain(float health, ResourceLocation senses, ResourceLocation marksmanship, ResourceLocation tactics,
            Marksmanship.Range magazines, List<Outfit> armor, Share gun, Marksmanship.Range ammoDrop, List<Throwable> throwables) {
        static final MapCodec<Plain> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("health", 20F).forGetter(Plain::health),
            ResourceLocation.CODEC.optionalFieldOf("senses", THUG).forGetter(Plain::senses),
            ResourceLocation.CODEC.optionalFieldOf("marksmanship", THUG).forGetter(Plain::marksmanship),
            ResourceLocation.CODEC.optionalFieldOf("tactics", THUG).forGetter(Plain::tactics),
            Marksmanship.Range.CODEC.optionalFieldOf("magazines", new Marksmanship.Range(3, 3)).forGetter(Plain::magazines),
            // An outfit may carry neoforge:conditions, so one of another mod's armour is left out without it.
            ConditionalOps.decodeListWithElementConditions(Outfit.CODEC).optionalFieldOf("armor", List.of()).forGetter(Plain::armor),
            Share.CODEC.optionalFieldOf("gun", Share.ALL).forGetter(Plain::gun),
            Marksmanship.Range.CODEC.optionalFieldOf("ammo_drop", new Marksmanship.Range(0, 0)).forGetter(Plain::ammoDrop),
            ConditionalOps.decodeListWithElementConditions(Throwable.CODEC).optionalFieldOf("throwables", List.of()).forGetter(Plain::throwables)
        ).apply(i, Plain::new));
    }

    /** The fields a boss has, and a few bandits: as {@link Plain}. */
    private record Own(Optional<Float> speed, Optional<ResourceLocation> rounds, boolean solo, Optional<Home> home, Optional<ResourceLocation> skin,
            Optional<String> name, Optional<Crew> crew, List<Worn> gear, List<Drop> drops, Optional<Sidearm> sidearm,
            Optional<Melee> melee, Optional<Sniper> sniper, Optional<Hound> hound, boolean biomeCamo, Optional<Rail> rail) {
        static final MapCodec<Own> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0.01F, 1).optionalFieldOf("speed").forGetter(Own::speed),
            ResourceLocation.CODEC.optionalFieldOf("rounds").forGetter(Own::rounds),
            Codec.BOOL.optionalFieldOf("solo", false).forGetter(Own::solo),
            Home.CODEC.optionalFieldOf("home").forGetter(Own::home),
            ResourceLocation.CODEC.optionalFieldOf("skin").forGetter(Own::skin),
            Codec.STRING.optionalFieldOf("name").forGetter(Own::name),
            Crew.CODEC.optionalFieldOf("crew").forGetter(Own::crew),
            ConditionalOps.decodeListWithElementConditions(Worn.CODEC).optionalFieldOf("gear", List.of()).forGetter(Own::gear),
            ConditionalOps.decodeListWithElementConditions(Drop.CODEC).optionalFieldOf("drops", List.of()).forGetter(Own::drops),
            Sidearm.CODEC.optionalFieldOf("sidearm").forGetter(Own::sidearm),
            Melee.CODEC.optionalFieldOf("melee").forGetter(Own::melee),
            Sniper.CODEC.optionalFieldOf("sniper").forGetter(Own::sniper),
            Hound.CODEC.optionalFieldOf("hound").forGetter(Own::hound),
            Codec.BOOL.optionalFieldOf("biome_camo", false).forGetter(Own::biomeCamo),
            Rail.CODEC.optionalFieldOf("rail").forGetter(Own::rail)
        ).apply(i, Own::new));
    }

    public static final Codec<BanditTier> CODEC = RecordCodecBuilder.create(i -> i.group(
            Plain.CODEC.forGetter(t -> new Plain(t.health, t.senses, t.marksmanship, t.tactics, t.magazines, t.armor, t.gun, t.ammoDrop, t.throwables)),
            Own.CODEC.forGetter(t -> new Own(t.speed, t.rounds, t.solo, t.home, t.skin, t.name, t.crew, t.gear, t.drops, t.sidearm,
                    t.melee, t.sniper, t.hound, t.biomeCamo, t.rail))
    ).apply(i, (p, o) -> new BanditTier(p.health, p.senses, p.marksmanship, p.tactics, p.magazines, p.armor, p.gun, p.ammoDrop, p.throwables,
            o.speed, o.rounds, o.solo, o.home, o.skin, o.name, o.crew, o.gear, o.drops, o.sidearm,
            o.melee, o.sniper, o.hound, o.biomeCamo, o.rail)));

    public static final CodecJsonLoader<BanditTier> LOADER = new CodecJsonLoader<>("apoc_mobs/bandit_tier", CODEC) {};

    /** What one is whose tier is not in the data. */
    private static final BanditTier UNKNOWN = new BanditTier(20, THUG, THUG, THUG, new Marksmanship.Range(3, 3), List.of(), Share.ALL,
            new Marksmanship.Range(0, 0), List.of(), Optional.empty(), Optional.empty(), false, Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), List.of(), List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty());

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
        public boolean holds(BlockPos centre, BlockPos pos) {
            int dx = pos.getX() - centre.getX(), dz = pos.getZ() - centre.getZ(), dy = pos.getY() - centre.getY();
            return (long) dx * dx + (long) dz * dz <= (long) reach * reach && dy >= -below && dy <= above;
        }

        /** Whether one at {@code at} is near enough to it, round {@code centre}, to go after. */
        public boolean within(BlockPos centre, Vec3 at) {
            double dx = at.x - (centre.getX() + 0.5), dz = at.z - (centre.getZ() + 0.5), far = (double) reach + chase;
            return dx * dx + dz * dz <= far * far;
        }
    }

    /** The name of its crew: "" for none, the plain bandits'. */
    public String crewName() {
        return crew.map(Crew::name).orElse("");
    }

    /**
     * A boss squad it belongs to: one squad of its own crew alone, all of whom hear each other whatever the distance (a
     * radio), and no one else. Its {@code lead} goes about where they keep to, a place at a time; the rest follow it, so far
     * behind ({@code follow}, blocks).
     */
    public record Crew(String name, boolean lead, Marksmanship.Range follow) {
        static final Codec<Crew> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Crew::name),
                Codec.BOOL.optionalFieldOf("lead", false).forGetter(Crew::lead),
                Marksmanship.Range.CODEC.optionalFieldOf("follow", new Marksmanship.Range(4, 8)).forGetter(Crew::follow)
        ).apply(i, Crew::new));
    }

    /**
     * What it wears in one of apoc-gear's slots ({@code eyes}, {@code face}, {@code rig}, {@code backpack}): one of
     * {@code items}, by weight.
     */
    public record Worn(int slot, List<BanditArms.Arm> items) {
        private static final List<String> SLOTS = List.of("eyes", "face", "rig", "backpack"); // GearQuery's order
        static final Codec<Worn> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.comapFlatMap(s -> SLOTS.contains(s) ? DataResult.success(SLOTS.indexOf(s)) : DataResult.error(() -> "no gear slot " + s),
                        n -> SLOTS.get(n)).fieldOf("slot").forGetter(Worn::slot),
                ConditionalOps.decodeListWithElementConditions(BanditArms.Arm.CODEC).fieldOf("items").forGetter(Worn::items)
        ).apply(i, Worn::new));

        /** One of them, at random by weight; empty if none. */
        ItemStack pick(RandomSource random) {
            return WeightedRandom.getRandomItem(random, items).map(arm -> arm.item().copy()).orElse(ItemStack.EMPTY);
        }
    }

    /**
     * A second weapon: one of {@code weapons}, by weight, each loaded with its own special round if it says one. It is
     * taken up when whom it fights is nearer than {@code within} blocks (0: never so), and put away again a little further
     * off; and kept up once the first has run dry. {@code magazines}: as many as the tier's, for it. {@code marksmanship}:
     * how it shoots when this weapon is in hand, if different from the tier's own. {@code volley}: optional periodic or
     * cover-flush firing rules (e.g., an explosive launcher fired for {@code shots} rounds at safe standoff range).
     */
    public record Sidearm(List<Weapon> weapons, float within, Marksmanship.Range magazines,
            Optional<ResourceLocation> marksmanship, Optional<Volley> volley) {
        public Sidearm(List<Weapon> weapons, float within, Marksmanship.Range magazines, Optional<ResourceLocation> marksmanship) {
            this(weapons, within, magazines, marksmanship, Optional.empty());
        }

        static final Codec<Sidearm> CODEC = RecordCodecBuilder.create(i -> i.group(
                ConditionalOps.decodeListWithElementConditions(Weapon.CODEC).fieldOf("weapons").forGetter(Sidearm::weapons),
                Codec.floatRange(0, 128).optionalFieldOf("within", 0F).forGetter(Sidearm::within),
                Marksmanship.Range.CODEC.optionalFieldOf("magazines", new Marksmanship.Range(2, 2)).forGetter(Sidearm::magazines),
                ResourceLocation.CODEC.optionalFieldOf("marksmanship").forGetter(Sidearm::marksmanship),
                Volley.CODEC.optionalFieldOf("volley").forGetter(Sidearm::volley)
        ).apply(i, Sidearm::new));

        /** Periodic or cover-flush volley rules for a standoff sidearm (such as a 40mm grenade launcher). */
        public record Volley(float minRange, float maxRange, int cooldownTicks, int hiddenTicks, int shots) {
            static final Codec<Volley> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Codec.floatRange(0, 128).optionalFieldOf("min_range", 7.5F).forGetter(Volley::minRange),
                    Codec.floatRange(1, 128).optionalFieldOf("max_range", 26F).forGetter(Volley::maxRange),
                    ExtraCodecs.POSITIVE_INT.optionalFieldOf("cooldown_ticks", 140).forGetter(Volley::cooldownTicks),
                    Codec.intRange(0, 1200).optionalFieldOf("hidden_ticks", 25).forGetter(Volley::hiddenTicks),
                    ExtraCodecs.POSITIVE_INT.optionalFieldOf("shots", 1).forGetter(Volley::shots)
            ).apply(i, Volley::new));
        }

        /** One of them, at random by weight; empty if none (another mod's, not installed). */
        Optional<Weapon> pick(RandomSource random) {
            return WeightedRandom.getRandomItem(random, weapons);
        }

        /** One it may be: the item, an optional fallback when a gun pack is missing, and the special round it is loaded with. */
        public record Weapon(Weight weight, ItemStack item, Optional<ItemStack> fallback, Optional<ResourceLocation> rounds) implements WeightedEntry {
            static final Codec<Weapon> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Outfit.WEIGHT.optionalFieldOf("weight", Weight.of(1)).forGetter(Weapon::weight),
                    Outfit.ITEM.fieldOf("item").forGetter(Weapon::item),
                    Outfit.ITEM.optionalFieldOf("fallback").forGetter(Weapon::fallback),
                    ResourceLocation.CODEC.optionalFieldOf("rounds").forGetter(Weapon::rounds)
            ).apply(i, Weapon::new));

            /** {@link #item}, or {@link #fallback} when {@code item} is no gun {@link dev.apoc.mobs.bandit.gun.Firearms} knows. */
            public ItemStack chosen() {
                return BanditArms.chosen(item, fallback);
            }

            @Override
            public Weight getWeight() {
                return weight;
            }
        }
    }

    /** A close-quarters melee weapon drawn when a foe closes within {@code within} blocks or all guns are dry. */
    public record Melee(List<BanditArms.Arm> weapons, float within) {
        static final Codec<Melee> CODEC = RecordCodecBuilder.create(i -> i.group(
                ConditionalOps.decodeListWithElementConditions(BanditArms.Arm.CODEC).fieldOf("weapons").forGetter(Melee::weapons),
                Codec.floatRange(0, 64).optionalFieldOf("within", 6F).forGetter(Melee::within)
        ).apply(i, Melee::new));

        Optional<ItemStack> pick(RandomSource random) {
            return WeightedRandom.getRandomItem(random, weapons).map(arm -> arm.chosen().copy());
        }
    }

    /**
     * Hitscan sniper rules for the primary weapon: {@code chances} gives per-shot hit probability per target (e.g.
     * {@code [0, 0.3, 0.6, 1.0]}), {@code damage} is fallback damage when no gun mod handles it, and {@code laser}
     * controls whether a red aiming laser is projected while winding up.
     */
    public record Sniper(List<Float> chances, float damage, boolean laser) {
        static final Codec<Sniper> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 1).listOf().fieldOf("chances").forGetter(Sniper::chances),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("damage", 18F).forGetter(Sniper::damage),
                Codec.BOOL.optionalFieldOf("laser", true).forGetter(Sniper::laser)
        ).apply(i, Sniper::new));

        public float chance(int shot) {
            return chances.isEmpty() ? 1F : chances.get(Math.min(Math.max(0, shot), chances.size() - 1));
        }
    }

    /**
     * Companion hound rules: summons an enlarged wolf that respawns {@code respawnTicks} after death until any foe comes
     * within {@code stopWithin} blocks of the bandit.
     */
    public record Hound(float health, float speed, float damage, float scale, int respawnTicks, float stopWithin, Optional<String> name) {
        static final Codec<Hound> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("health", 28F).forGetter(Hound::health),
                Codec.floatRange(0.05F, 1F).optionalFieldOf("speed", 0.36F).forGetter(Hound::speed),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("damage", 6F).forGetter(Hound::damage),
                Codec.floatRange(0.5F, 3F).optionalFieldOf("scale", 1.25F).forGetter(Hound::scale),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("respawn_ticks", 300).forGetter(Hound::respawnTicks),
                Codec.floatRange(0, 128).optionalFieldOf("stop_within", 16F).forGetter(Hound::stopWithin),
                Codec.STRING.optionalFieldOf("name").forGetter(Hound::name)
        ).apply(i, Hound::new));
    }

    /**
     * Overhead ceiling-rail assist movement rules: the boss moves strictly beneath connected powered ceiling rails
     * ({@code #apoc_mobs:ceiling_rails}) at {@code slideSpeed} in combat or {@code patrolSpeed} while patrolling, and is
     * completely immobilized with yaw rotation capped to {@code unpoweredTurnDeg} degrees/tick when unpowered or off-rail.
     */
    public record Rail(float slideSpeed, float patrolSpeed, float unpoweredTurnDeg) {
        static final Codec<Rail> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0.02F, 1F).optionalFieldOf("slide_speed", 0.23F).forGetter(Rail::slideSpeed),
                Codec.floatRange(0.02F, 1F).optionalFieldOf("patrol_speed", 0.11F).forGetter(Rail::patrolSpeed),
                Codec.floatRange(0.1F, 30F).optionalFieldOf("unpowered_turn_deg", 1.5F).forGetter(Rail::unpoweredTurnDeg)
        ).apply(i, Rail::new));
    }

    /** Something to throw it may carry. */
    public record Throwable(ItemStack item, Marksmanship.Range count, float chance) {
        static final Codec<Throwable> CODEC = RecordCodecBuilder.create(i -> i.group(
                Outfit.ITEM.fieldOf("item").forGetter(Throwable::item),
                Marksmanship.Range.CODEC.optionalFieldOf("count", new Marksmanship.Range(1, 1)).forGetter(Throwable::count),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(Throwable::chance)
        ).apply(i, Throwable::new));
    }

    /**
     * Something else it leaves dead: {@code item}, or one of {@code items} by weight (one or the other is given); so many, as
     * likely as it says.
     */
    public record Drop(Optional<ItemStack> item, List<BanditArms.Arm> items, Marksmanship.Range count, float chance) {
        static final Codec<Drop> CODEC = RecordCodecBuilder.<Drop>create(i -> i.group(
                Outfit.ITEM.optionalFieldOf("item").forGetter(Drop::item),
                BanditArms.Arm.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Drop::items),
                Marksmanship.Range.CODEC.optionalFieldOf("count", new Marksmanship.Range(1, 1)).forGetter(Drop::count),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(Drop::chance)
        ).apply(i, Drop::new)).validate(d -> d.item.isPresent() == d.items.isEmpty() ? DataResult.success(d)
                : DataResult.error(() -> "a drop needs an item or items, not both"));

        /** The item it is this time. */
        ItemStack pick(RandomSource random) {
            return item.orElseGet(() -> WeightedRandom.getRandomItem(random, items).map(BanditArms.Arm::item).orElse(ItemStack.EMPTY));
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
