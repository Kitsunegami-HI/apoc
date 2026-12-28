package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** What the towns are overgrown and littered with: the config of the feature {@code apoc_city:town_dressing}. On the ground, the first rule that puts something down at a place has it. The loudspeakers come after all of it. */
public record Dressing(List<Rule> rules, Optional<Loudspeakers> loudspeakers, Optional<Snowfall> snow) implements FeatureConfiguration {
    public static final Codec<Dressing> CODEC = RecordCodecBuilder.create(i -> i.group(
            Rule.CODEC.listOf().fieldOf("rules").forGetter(Dressing::rules),
            Loudspeakers.CODEC.optionalFieldOf("loudspeakers").forGetter(Dressing::loudspeakers),
            Snowfall.CODEC.optionalFieldOf("snow").forGetter(Dressing::snow)
    ).apply(i, Dressing::new));
}
