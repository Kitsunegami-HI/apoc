package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import java.util.List;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** What the towns are overgrown and littered with: the config of the feature {@code apoc_city:town_dressing}. On the ground, the first rule that puts something down at a place has it. */
public record Dressing(List<Rule> rules) implements FeatureConfiguration {
    public static final Codec<Dressing> CODEC = Rule.CODEC.listOf().fieldOf("rules").xmap(Dressing::new, Dressing::rules).codec();
}
