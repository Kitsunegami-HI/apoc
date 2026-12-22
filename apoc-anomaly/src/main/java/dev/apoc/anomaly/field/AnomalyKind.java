package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ExtraCodecs;

/**
 * A kind of anomaly: {@code data/<namespace>/apoc_anomaly/anomaly/<name>.json}, a data-pack registry (sent to clients as
 * they join; changes need the world to be reloaded).
 *
 * @param behaviour what it does ({@link Behaviour})
 * @param shape     what it takes up
 * @param discharge once set off, how long it goes on for, in ticks; 0: over at once
 * @param recover   how long it is spent for after that, in ticks, and may be walked through; 0: never
 * @param signs     what tells of it
 */
public record AnomalyKind(Behaviour behaviour, Shape shape, int discharge, int recover, Signs signs) {
    /**
     * What tells a player of an anomaly before they walk into it; all of it on their client.
     *
     * @param reach    from how far outside it, in blocks
     * @param hum      heard over and over, louder the nearer
     * @param goesOff  heard as it goes off
     * @param returns  heard as it has recovered
     * @param pressure 0–1: how hard the view closes in right beside it (apoc-fx {@code Pressure})
     */
    public record Signs(float reach, Optional<Holder<SoundEvent>> hum, Optional<Holder<SoundEvent>> goesOff, Optional<Holder<SoundEvent>> returns, float pressure) {
        public static final Codec<Signs> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 64).optionalFieldOf("reach", 12f).forGetter(Signs::reach),
                SoundEvent.CODEC.optionalFieldOf("hum").forGetter(Signs::hum),
                SoundEvent.CODEC.optionalFieldOf("goes_off").forGetter(Signs::goesOff),
                SoundEvent.CODEC.optionalFieldOf("returns").forGetter(Signs::returns),
                Codec.floatRange(0, 1).optionalFieldOf("pressure", 0f).forGetter(Signs::pressure)
        ).apply(i, Signs::new));
        public static final Signs NONE = new Signs(12, Optional.empty(), Optional.empty(), Optional.empty(), 0);
    }

    public static final ResourceKey<Registry<AnomalyKind>> KEY = ResourceKey.createRegistryKey(ApocAnomaly.id("anomaly"));
    public static final Codec<AnomalyKind> CODEC = RecordCodecBuilder.create(i -> i.group(
            Behaviour.CODEC.fieldOf("behaviour").forGetter(AnomalyKind::behaviour),
            Shape.CODEC.fieldOf("shape").forGetter(AnomalyKind::shape),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("discharge", 0).forGetter(AnomalyKind::discharge),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("recover", 0).forGetter(AnomalyKind::recover),
            Signs.CODEC.optionalFieldOf("signs", Signs.NONE).forGetter(AnomalyKind::signs)
    ).apply(i, AnomalyKind::new));
}
