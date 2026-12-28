package dev.apoc.skills;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * One skill, as data: {@code data/<namespace>/apoc_skills/skill/<path>.json}, by the name the lib's {@code Skills} has it by
 * ({@code data/apoc/apoc_skills/skill/rifle.json} is {@code apoc:rifle}). Its name is the translation of
 * {@code skill.<namespace>.<path>}, and what is said of the practice to go that of {@code apoc_skills.left.<path>}.
 *
 * <pre>{@code
 * {
 *   "player": {
 *     "practice": [100, 200, 300],             // for level 1, from there for level 2, ...: damage done, here
 *     "tires": 800,                            // in one sortie, half as much for each after so much
 *     "times": {"apoc:reload_time": 0.8}       // at level 10; half of the way there at level 5
 *   },
 *   "companion": {...}                         // left out: they do not learn it
 * }
 * }</pre>
 */
public record Skill(Optional<Course> player, Optional<Course> companion) {
    public static final Codec<Skill> CODEC = RecordCodecBuilder.create(i -> i.group(
            Course.CODEC.optionalFieldOf("player").forGetter(Skill::player),
            Course.CODEC.optionalFieldOf("companion").forGetter(Skill::companion)
    ).apply(i, Skill::new));

    private static volatile Map<ResourceLocation, Course> players = Map.of(), companions = Map.of();

    static final CodecJsonLoader<Skill> LOADER = new CodecJsonLoader<>("apoc_skills/skill", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Skill> entries) {
            Map<ResourceLocation, Course> p = new HashMap<>(), c = new HashMap<>();
            entries.forEach((id, skill) -> {
                skill.player.ifPresent(course -> p.put(id, course));
                skill.companion.ifPresent(course -> c.put(id, course));
            });
            players = Map.copyOf(p);
            companions = Map.copyOf(c);
        }
    };

    /** On the server: how players learn each skill they do, or how companions do. */
    static Map<ResourceLocation, Course> courses(boolean player) {
        return player ? players : companions;
    }
}
