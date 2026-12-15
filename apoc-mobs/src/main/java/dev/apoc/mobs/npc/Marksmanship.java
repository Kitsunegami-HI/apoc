package dev.apoc.mobs.npc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;

/**
 * How someone shoots (design doc, mobs: the first block of the creature AI): {@code
 * data/<namespace>/apoc_mobs/marksmanship/<path>.json}. Each round strays from where it is aimed by {@link #spread}
 * degrees, times what makes it harder ({@link #straying}); where it is aimed, {@link #aim} says.
 *
 * @param spread       how far a round strays, in degrees to either side (a standard deviation; half as far up and down),
 *                     settled on a target, both standing
 * @param first        times that, as the gun comes up on a target; down to 1 over {@code settle} seconds on it
 * @param settle       seconds to settle on a target
 * @param burstClimb   added for each round of a burst after the first
 * @param targetMoving times that, the target walking, and running
 * @param selfMoving   times that, firing on the move
 * @param suppressed   times that, fully suppressed; between, by how much
 * @param wounded      times that, below half health
 * @param obscured     times that, the target only partly in sight, in the dark or in haze
 * @param aim          how often each part is aimed at, among those in sight
 * @param headWithin   blocks within which the head is aimed at at all; further off, the chest is in its place
 * @param raise        ticks to bring the gun up before the first round
 * @param burst        rounds at a time
 * @param pause        ticks between bursts
 * @param range        blocks off at which it opens fire
 * @param blindFire    how likely it is, each burst, to fire where it last saw someone it cannot see, when told to keep them down
 */
public record Marksmanship(float spread, float first, float settle, float burstClimb, Pair targetMoving, float selfMoving,
        float suppressed, float wounded, float obscured, Map<Part, Integer> aim, float headWithin, int raise, Range burst, Range pause,
        float range, float blindFire) {
    private static final Codec<Float> TIMES = Codec.floatRange(1, 100);
    private static final Codec<Map<Part, Integer>> AIM = Codec.unboundedMap(Part.CODEC, ExtraCodecs.NON_NEGATIVE_INT)
            .xmap(m -> java.util.Collections.unmodifiableMap(m.isEmpty() ? new EnumMap<>(Map.of(Part.CHEST, 1)) : new EnumMap<>(m)), m -> m);
    public static final Codec<Marksmanship> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 45).optionalFieldOf("spread", 2.4F).forGetter(Marksmanship::spread),
            TIMES.optionalFieldOf("first", 2F).forGetter(Marksmanship::first),
            Codec.floatRange(0, 60).optionalFieldOf("settle", 2F).forGetter(Marksmanship::settle),
            Codec.floatRange(0, 10).optionalFieldOf("burst_climb", 0.25F).forGetter(Marksmanship::burstClimb),
            Pair.CODEC.optionalFieldOf("target_moving", new Pair(1.4F, 2F)).forGetter(Marksmanship::targetMoving),
            TIMES.optionalFieldOf("self_moving", 2F).forGetter(Marksmanship::selfMoving),
            TIMES.optionalFieldOf("suppressed", 3F).forGetter(Marksmanship::suppressed),
            TIMES.optionalFieldOf("wounded", 1.5F).forGetter(Marksmanship::wounded),
            TIMES.optionalFieldOf("obscured", 1.5F).forGetter(Marksmanship::obscured),
            AIM.optionalFieldOf("aim", Map.of(Part.CHEST, 80, Part.ABDOMEN, 15, Part.LEGS, 5)).forGetter(Marksmanship::aim),
            Codec.floatRange(0, 1000).optionalFieldOf("head_within", 0F).forGetter(Marksmanship::headWithin),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("raise", 10).forGetter(Marksmanship::raise),
            Range.CODEC.optionalFieldOf("burst", new Range(2, 3)).forGetter(Marksmanship::burst),
            Range.CODEC.optionalFieldOf("pause", new Range(35, 55)).forGetter(Marksmanship::pause),
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("range", 28F).forGetter(Marksmanship::range),
            Codec.floatRange(0, 1).optionalFieldOf("blind_fire", 0.2F).forGetter(Marksmanship::blindFire)
    ).apply(i, Marksmanship::new));

    public static final CodecJsonLoader<Marksmanship> LOADER = new CodecJsonLoader<>("apoc_mobs/marksmanship", CODEC) {};
    /** What one has whose marksmanship is not in the data: a thug's. */
    public static final Marksmanship DEFAULT = CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, new com.google.gson.JsonObject())
            .getOrThrow();

    public static Marksmanship of(ResourceLocation id) {
        return LOADER.get(id).orElse(DEFAULT);
    }

    /**
     * How many times {@link #spread} a round strays now.
     *
     * @param settled    seconds the gun has been on this target
     * @param inBurst    rounds of this burst fired before this one
     * @param targetGait how the target moves: 0 still, 1 walking, 2 running
     * @param moving     whether the shooter moves
     * @param suppression how suppressed the shooter is, 0–1
     * @param hurt       whether the shooter is below half health
     * @param hard       whether the target is hard to make out
     */
    public double straying(double settled, int inBurst, int targetGait, boolean moving, double suppression, boolean hurt, boolean hard) {
        double times = 1 + (first - 1) * Math.max(0, settle <= 0 ? 0 : 1 - settled / settle);
        times *= 1 + burstClimb * Math.max(0, inBurst);
        if (targetGait == 1) times *= targetMoving.walking();
        else if (targetGait >= 2) times *= targetMoving.running();
        if (moving) times *= selfMoving;
        times *= 1 + (suppressed - 1) * Math.clamp(suppression, 0, 1);
        if (hurt) times *= wounded;
        if (hard) times *= obscured;
        return times;
    }

    /**
     * A part to aim at, by {@link #aim}, among those in {@code sight}; none in sight, null. The head only within
     * {@link #headWithin} blocks: further off, as often as the head would be, the chest.
     */
    public Part pick(java.util.Set<Part> sight, double distance, RandomSource random) {
        Map<Part, Integer> weights = new EnumMap<>(Part.class);
        aim.forEach((part, weight) -> {
            Part at = part == Part.HEAD && distance > headWithin ? Part.CHEST : part;
            if (sight.contains(at) && weight > 0) weights.merge(at, weight, Integer::sum);
        });
        if (weights.isEmpty()) {
            for (Part part : Part.values()) if (sight.contains(part)) return part;
            return null;
        }
        int total = weights.values().stream().mapToInt(Integer::intValue).sum(), roll = random.nextInt(total);
        for (Map.Entry<Part, Integer> e : weights.entrySet()) {
            roll -= e.getValue();
            if (roll < 0) return e.getKey();
        }
        return weights.keySet().iterator().next();
    }

    /** What may be aimed at, by height on a body ({@code dev.apoc.lib.body.BodyPart}'s bands), from the top down. */
    public enum Part implements net.minecraft.util.StringRepresentable {
        HEAD("head", 0.875), CHEST("chest", 0.65625), ABDOMEN("abdomen", 0.46875), LEGS("legs", 0.1875);

        static final Codec<Part> CODEC = net.minecraft.util.StringRepresentable.fromEnum(Part::values);
        private final String id;
        /** Where on the body, as a share of its height from the feet: the middle of its band. */
        public final double height;

        Part(String id, double height) {
            this.id = id;
            this.height = height;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    /** {@code [walking, running]}. */
    public record Pair(float walking, float running) {
        static final Codec<Pair> CODEC = TIMES.listOf(2, 2).xmap(l -> new Pair(l.get(0), l.get(1)), p -> List.of(p.walking, p.running));
    }

    /** From one number to another, both included: {@code [2, 4]}. */
    public record Range(int min, int max) {
        /** At most this, so that nothing made of it overflows. */
        public static final int MOST = 10_000;
        public static final Codec<Range> CODEC = Codec.intRange(0, MOST).listOf(2, 2).comapFlatMap(
                l -> l.get(0) <= l.get(1) ? DataResult.success(new Range(l.get(0), l.get(1))) : DataResult.error(() -> l + " is backwards"),
                r -> List.of(r.min, r.max));

        public int sample(RandomSource random) {
            return random.nextIntBetweenInclusive(min, max);
        }
    }
}
