package dev.apoc.medical.illness;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.util.ExtraCodecs;

/**
 * One illness, from {@code data/<namespace>/apoc_medical/illness/<name>.json}: the stages it goes through and what each
 * feels like. A cold, say: nothing for two minutes, then feverish and weak until it passes a day later.
 *
 * <pre>{@code
 * {
 *   "stages": [
 *     {"seconds": 120},
 *     {"seconds": 1200, "symptoms": {"fever": 1, "weakness": 1}}
 *   ]
 * }
 * }</pre>
 *
 * Once its last stage is over it passes by itself.
 */
public record Illness(List<Stage> stages) {
    public static final Codec<Illness> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.nonEmptyList(Stage.CODEC.listOf()).fieldOf("stages").forGetter(Illness::stages)
    ).apply(i, Illness::new));

    /**
     * @param seconds  how long it lasts; 0 for until cured. Not read for an illness that goes by something else on the
     *                 body ({@link Illnesses})
     * @param symptoms what it feels like, and how bad ({@link Symptom#MILD} or {@link Symptom#BAD})
     */
    public record Stage(int seconds, Map<Symptom, Integer> symptoms) {
        static final Codec<Stage> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("seconds", 0).forGetter(Stage::seconds),
                Codec.unboundedMap(Symptom.CODEC, Codec.intRange(Symptom.MILD, Symptom.BAD)).optionalFieldOf("symptoms", Map.of()).forGetter(Stage::symptoms)
        ).apply(i, Stage::new));
    }

    /** The stage it is in {@code ticks} after it was caught, from 1; 0 once it has passed. */
    public int stageAt(int ticks) {
        long left = ticks;
        for (int i = 0; i < stages.size(); i++) {
            int lasts = stages.get(i).seconds();
            if (lasts == 0 || left < 20L * lasts) return i + 1;
            left -= 20L * lasts;
        }
        return 0;
    }

    /** What {@code stage}, counted from 1, feels like: past the last, as the last; nothing for 0. */
    public Map<Symptom, Integer> symptoms(int stage) {
        return stage <= 0 ? Map.of() : stages.get(Math.min(stage, stages.size()) - 1).symptoms();
    }
}
