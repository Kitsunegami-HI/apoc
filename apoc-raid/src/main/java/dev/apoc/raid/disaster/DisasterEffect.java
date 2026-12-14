package dev.apoc.raid.disaster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.raid.ApocRaid;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * One thing a disaster does (design doc: apoc-raid, M2 disasters). A disaster's data lists them under {@code effects}, each
 * with a {@code type}; the types are written in code. Every number is its value at full strength: where the disaster is
 * weaker it moves in a straight line from "no disaster" ({@link #lerp}).
 */
public sealed interface DisasterEffect {
    ResourceLocation type();

    /** From {@code none} (no disaster) at strength 0 to {@code full} at strength 1. */
    static double lerp(double strength, double none, double full) {
        double s = Math.max(0, Math.min(1, strength));
        return none + (full - none) * s;
    }

    /**
     * {@code apoc_raid:director}: the director in low visibility.
     *
     * @param budget      the budget is multiplied by this
     * @param minDistance no spawn closer than this to a player (the director's own setting otherwise)
     * @param maxDistance no spawn farther than this from the player it is placed around
     * @param sight       how far a player sees a spot, for the director's "out of sight" check
     * @param behind      the share of spots drawn in the half circle behind the player they are placed around
     * @param noiseLean   the share of spots drawn towards the hottest noise nearby (the director's 0.6 otherwise)
     * @param followRange the director's monsters' follow range is multiplied by this (how far they find a target)
     */
    record Director(double budget, Optional<Double> minDistance, Optional<Double> maxDistance, Optional<Double> sight, double behind,
                    Optional<Double> noiseLean, double followRange) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("director");
        static final MapCodec<Director> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 100).optionalFieldOf("budget", 1.0).forGetter(Director::budget),
                Codec.doubleRange(0, 512).optionalFieldOf("min_distance").forGetter(Director::minDistance),
                Codec.doubleRange(0, 512).optionalFieldOf("max_distance").forGetter(Director::maxDistance),
                Codec.doubleRange(0, 512).optionalFieldOf("sight").forGetter(Director::sight),
                Codec.doubleRange(0, 1).optionalFieldOf("behind", 0.0).forGetter(Director::behind),
                Codec.doubleRange(0, 1).optionalFieldOf("noise_lean").forGetter(Director::noiseLean),
                Codec.doubleRange(0, 10).optionalFieldOf("follow_range", 1.0).forGetter(Director::followRange)
        ).apply(i, Director::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /** {@code apoc_raid:noise}: noise carries {@code factor} as far (raid's heat and the miasma noise brings). */
    record Noise(double factor) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("noise");
        static final MapCodec<Noise> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 10).optionalFieldOf("factor", 1.0).forGetter(Noise::factor)
        ).apply(i, Noise::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:extraction}: finding the way out.
     *
     * @param beam         the light over extraction points is seen this far (160 otherwise)
     * @param campBeam     the same for the camp's
     * @param signalFactor a signal flare's wait is multiplied by this
     */
    record Extraction(Optional<Double> beam, Optional<Double> campBeam, double signalFactor) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("extraction");
        static final MapCodec<Extraction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 1024).optionalFieldOf("beam").forGetter(Extraction::beam),
                Codec.doubleRange(0, 1024).optionalFieldOf("camp_beam").forGetter(Extraction::campBeam),
                Codec.doubleRange(0.1, 10).optionalFieldOf("signal_factor", 1.0).forGetter(Extraction::signalFactor)
        ).apply(i, Extraction::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:region}: what a disaster leaves in the regions it passes over.
     *
     * @param miasma   added once to a region as the disaster reaches it, times the region's full strength
     * @param eyeEpoch the eye's epoch ticks over as the disaster ends there (its containers roll anew)
     */
    record Region(float miasma, boolean eyeEpoch) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("region");
        static final MapCodec<Region> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, 100).optionalFieldOf("miasma", 0f).forGetter(Region::miasma),
                Codec.BOOL.optionalFieldOf("eye_epoch", false).forGetter(Region::eyeEpoch)
        ).apply(i, Region::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:exposure}: what being out under the open sky costs.
     *
     * @param exhaustion food exhaustion added each second
     * @param protection what worn on the head spares the wearer
     */
    record Exposure(double exhaustion, Optional<TagKey<Item>> protection, boolean graded) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("exposure");
        static final MapCodec<Exposure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 40).optionalFieldOf("exhaustion", 0.0).forGetter(Exposure::exhaustion),
                TagKey.codec(Registries.ITEM).optionalFieldOf("protection").forGetter(Exposure::protection),
                Codec.BOOL.optionalFieldOf("ash_protection", false).forGetter(Exposure::graded)
        ).apply(i, Exposure::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:drops}: what the director's monsters a player kills in the disaster drop.
     *
     * @param item         the item, one
     * @param chance       the chance of it
     * @param minIntensity only where the disaster is at least this strong
     */
    record Drops(Item item, double chance, double minIntensity) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("drops");
        static final MapCodec<Drops> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Drops::item),
                Codec.doubleRange(0, 1).optionalFieldOf("chance", 1.0).forGetter(Drops::chance),
                Codec.doubleRange(0, 1).optionalFieldOf("min_intensity", 0.0).forGetter(Drops::minIntensity)
        ).apply(i, Drops::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:climate}: how much colder it makes it, for body temperature (the lib's {@code ClimateEvent}, which
     * apoc-medical asks; without it, the lib's {@code Cold}).
     *
     * @param celsius degrees added to what is felt (negative: colder)
     * @param indoor  the share of it under a roof
     */
    record Climate(float celsius, float indoor) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("climate");
        static final MapCodec<Climate> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(-100, 100).optionalFieldOf("celsius", 0f).forGetter(Climate::celsius),
                Codec.floatRange(0, 1).optionalFieldOf("indoor", 1f).forGetter(Climate::indoor)
        ).apply(i, Climate::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    /**
     * {@code apoc_raid:corrosion}: what being out under the open sky does to gear and bare skin ({@link Corrosion}).
     *
     * @param every      seconds between wearings, at full strength; 0 for none, at least 1 otherwise (it is worked out each second)
     * @param wear       what a gun or armour that wears as guns do (the lib's {@code GunWear}) loses each time, as a share of new
     * @param durability what anything else with durability loses each time, in points
     * @param burnEvery  seconds between burns at full strength, on someone with nothing on the head or the chest; 0 for none, at
     *                   least 1 otherwise
     * @param burn       each burn's damage ({@code apoc_raid:acid_rain})
     */
    record Corrosion(double every, double wear, int durability, double burnEvery, float burn) implements DisasterEffect {
        public static final ResourceLocation TYPE = ApocRaid.id("corrosion");
        /** 0 for never, or a second to an hour: shorter could not happen more than once a second anyway. */
        private static final Codec<Double> SECONDS = Codec.doubleRange(0, 3600).validate(s -> s == 0 || s >= 1 ? DataResult.success(s)
                : DataResult.error(() -> "0 for never, or at least 1 second: " + s));
        static final MapCodec<Corrosion> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SECONDS.optionalFieldOf("every", 0.0).forGetter(Corrosion::every),
                Codec.doubleRange(0, 1).optionalFieldOf("wear", 0.0).forGetter(Corrosion::wear),
                Codec.intRange(0, 1000).optionalFieldOf("durability", 0).forGetter(Corrosion::durability),
                SECONDS.optionalFieldOf("burn_every", 0.0).forGetter(Corrosion::burnEvery),
                Codec.floatRange(0, 100).optionalFieldOf("burn", 0f).forGetter(Corrosion::burn)
        ).apply(i, Corrosion::new));

        @Override
        public ResourceLocation type() {
            return TYPE;
        }
    }

    Map<ResourceLocation, MapCodec<? extends DisasterEffect>> TYPES = Map.of(
            Director.TYPE, Director.CODEC,
            Noise.TYPE, Noise.CODEC,
            Extraction.TYPE, Extraction.CODEC,
            Region.TYPE, Region.CODEC,
            Exposure.TYPE, Exposure.CODEC,
            Drops.TYPE, Drops.CODEC,
            Climate.TYPE, Climate.CODEC,
            Corrosion.TYPE, Corrosion.CODEC);

    Codec<DisasterEffect> CODEC = ResourceLocation.CODEC.partialDispatch("type", e -> DataResult.success(e.type()),
            type -> {
                MapCodec<? extends DisasterEffect> codec = TYPES.get(type);
                return codec != null ? DataResult.success(codec) : DataResult.error(() -> "Unknown disaster effect type " + type);
            });
}
