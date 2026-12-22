package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.field.About;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ExtraCodecs;

/** Makes a noise every {@code every} seconds, so loud, for as long as there is an anomaly within the working's radius of it. */
public record Chime(float loudness, int every, Optional<Holder<SoundEvent>> sound) implements RelicEffect {
    public static final MapCodec<Chime> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 256).fieldOf("loudness").forGetter(Chime::loudness),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("every", 3).forGetter(Chime::every),
            SoundEvent.CODEC.optionalFieldOf("sound").forGetter(Chime::sound)
    ).apply(i, Chime::new));

    @Override
    public MapCodec<Chime> codec() {
        return TYPE;
    }

    @Override
    public void source(ServerLevel level, Relics.Source source, Relic.Working working) {
        if (level.getServer().getTickCount() / 20 % every == 0 && !About.near(level, source.pos(), working.radius()).isEmpty()) Effects.Noise.make(level, source, loudness, sound);
    }
}
