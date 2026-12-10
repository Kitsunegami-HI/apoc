package dev.apoc.raid.disaster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * One kind of map disaster, as the data packs write it ({@code data/<namespace>/apoc_raid/disaster/<name>.json}; design
 * doc: apoc-raid, M2 disasters). Times are in minutes of active time.
 *
 * @param weight           how often the schedule picks it against the others; 0 = only by command
 * @param dimensions       where it comes; empty = every dimension cut into regions
 * @param warning          minutes of warning before it reaches the eye
 * @param activeMin        the eye has it for at least...
 * @param activeMax        ...and at most this many minutes
 * @param easing           minutes each region takes to clear
 * @param ramp             minutes a region takes to reach full strength once it arrives
 * @param reach            rings of regions around the eye it covers, 0-3
 * @param spread           minutes each ring further out is reached later, and cleared earlier
 * @param defaultIntensity full strength in a region whose type is not in {@code regionTypes}
 * @param regionTypes      full strength by region type, 0-1
 * @param atmosphere       what players see of it, as strong as it is where they stand (an apoc-fx atmosphere, from the resource packs)
 * @param warningAtmosphere what they see while it gathers, and from just outside it, its directional haze towards the eye
 * @param sounds           its sound events
 * @param effects          what it does
 */
public record DisasterKind(int weight, List<ResourceLocation> dimensions, double warning, double activeMin, double activeMax,
                           double easing, double ramp, int reach, double spread, float defaultIntensity,
                           Map<ResourceLocation, Float> regionTypes, Optional<ResourceLocation> atmosphere,
                           Optional<ResourceLocation> warningAtmosphere, Sounds sounds, List<DisasterEffect> effects) {
    /**
     * @param warning played to the players it warns, and as it reaches them
     * @param loop    the sound it keeps up while on (drawn by the client)
     */
    public record Sounds(Optional<ResourceLocation> warning, Optional<ResourceLocation> loop) {
        public static final Sounds NONE = new Sounds(Optional.empty(), Optional.empty());
        public static final Codec<Sounds> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("warning").forGetter(Sounds::warning),
                ResourceLocation.CODEC.optionalFieldOf("loop").forGetter(Sounds::loop)
        ).apply(i, Sounds::new));
    }

    public static final Codec<DisasterKind> CODEC = RecordCodecBuilder.<DisasterKind>create(i -> i.group(
            Codec.intRange(0, 10_000).optionalFieldOf("weight", 1).forGetter(DisasterKind::weight),
            ResourceLocation.CODEC.listOf().optionalFieldOf("dimensions", List.of()).forGetter(DisasterKind::dimensions),
            Codec.doubleRange(0, 1000).optionalFieldOf("warning", 3.0).forGetter(DisasterKind::warning),
            Codec.doubleRange(0.05, 1000).optionalFieldOf("active_min", 12.0).forGetter(DisasterKind::activeMin),
            Codec.doubleRange(0.05, 1000).optionalFieldOf("active_max", 18.0).forGetter(DisasterKind::activeMax),
            Codec.doubleRange(0.05, 1000).optionalFieldOf("easing", 4.0).forGetter(DisasterKind::easing),
            Codec.doubleRange(0, 1000).optionalFieldOf("ramp", 1.0).forGetter(DisasterKind::ramp),
            Codec.intRange(0, 3).optionalFieldOf("reach", 1).forGetter(DisasterKind::reach),
            Codec.doubleRange(0, 1000).optionalFieldOf("spread", 2.0).forGetter(DisasterKind::spread),
            Codec.floatRange(0, 1).optionalFieldOf("default_intensity", 1f).forGetter(DisasterKind::defaultIntensity),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.floatRange(0, 1)).optionalFieldOf("region_types", Map.of())
                    .forGetter(DisasterKind::regionTypes),
            ResourceLocation.CODEC.optionalFieldOf("atmosphere").forGetter(DisasterKind::atmosphere),
            ResourceLocation.CODEC.optionalFieldOf("warning_atmosphere").forGetter(DisasterKind::warningAtmosphere),
            Sounds.CODEC.optionalFieldOf("sounds", Sounds.NONE).forGetter(DisasterKind::sounds),
            DisasterEffect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(DisasterKind::effects)
    ).apply(i, DisasterKind::new)).validate(k -> k.activeMax() >= k.activeMin() ? DataResult.success(k)
            : DataResult.error(() -> "active_max " + k.activeMax() + " is below active_min " + k.activeMin()));

    public static final long TICKS_PER_MINUTE = 1200;

    /** The longest it can last, warning to the eye clearing, in active ticks (the outer rings clear first). */
    public long longestTicks() {
        return ticks(warning) + ticks(activeMax) + ticks(easing);
    }

    /** Full strength in a region of {@code type} (none: a region without a type). */
    public float intensity(Optional<ResourceLocation> type) {
        return type.map(t -> regionTypes.getOrDefault(t, defaultIntensity)).orElse(defaultIntensity);
    }

    /** Whether it comes in {@code dimension}, among those cut into regions. */
    public boolean comesIn(ResourceLocation dimension) {
        return dimensions.isEmpty() || dimensions.contains(dimension);
    }

    /** Its effect of {@code type}, the first if it lists several. */
    public <T extends DisasterEffect> Optional<T> effect(Class<T> type) {
        for (DisasterEffect e : effects) if (type.isInstance(e)) return Optional.of(type.cast(e));
        return Optional.empty();
    }

    public static long ticks(double minutes) {
        return Math.max(0, Math.round(minutes * TICKS_PER_MINUTE));
    }
}
