package dev.apoc.instance.story;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.Strict;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;

/**
 * What happens in an instance, step by step, as data: {@code data/<namespace>/apoc_instance/story/<name>.json}
 * (docs/instance-content.md); an instance's data says which is its. What there is to do and to wait for are the lib's
 * {@link Reward}s and {@link Condition}s, whichever mod's; {@link Telling} goes through it.
 *
 * @param atmosphere the air of the place, a profile of apoc-fx: whoever is inside has it, until a step has another
 * @param comingIn   what happens to whoever comes in, each time they do: by the way in, back from the dead, logging in
 */
public record Story(List<Step> steps, Optional<ResourceLocation> atmosphere, List<Reward> comingIn) {
    /**
     * @param acts     what happens as it begins, one after the other
     * @param hint     what stands at the bottom of the screen while it lasts: which key to press
     * @param until    what has to hold, all of it for one of those inside, for the next to begin, whatever of {@code acts}
     *                 is still to come; with none, the next begins when they have all happened
     * @param safeFall whether falling hurts nobody in there while it lasts
     * @param atmosphere the air from this step on, instead of the story's or an earlier step's
     */
    public record Step(List<Act> acts, Optional<Component> hint, List<Condition> until, boolean safeFall, Optional<ResourceLocation> atmosphere) {
        private static final Codec<Condition> CONDITION = Strict.typed(Condition.CODEC, Condition::codec, "type");
        static final Codec<Step> CODEC = Strict.of(RecordCodecBuilder.mapCodec(i -> i.group(
                Act.CODEC.listOf().optionalFieldOf("do", List.of()).forGetter(Step::acts),
                ComponentSerialization.CODEC.optionalFieldOf("hint").forGetter(Step::hint),
                CONDITION.listOf().optionalFieldOf("until", List.of()).forGetter(Step::until),
                Codec.BOOL.optionalFieldOf("safe_fall", false).forGetter(Step::safeFall),
                ResourceLocation.CODEC.optionalFieldOf("atmosphere").forGetter(Step::atmosphere)
        ).apply(i, Step::new)));
    }

    /**
     * One thing that happens: a {@link Reward}, with {@code after} beside its own fields.
     *
     * @param after how many seconds after the one before it; of the first, after the step began
     */
    public record Act(float after, Reward what) {
        static final Codec<Act> CODEC = Strict.typed(RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 3600).optionalFieldOf("after", 0F).forGetter(Act::after),
                MapCodec.assumeMapUnsafe(Reward.CODEC).forGetter(Act::what)
        ).apply(i, Act::new)), act -> act.what().codec(), "type", "after");

        int ticks() {
            return Math.round(after * 20);
        }
    }

    public static final Codec<Story> CODEC = Strict.of(RecordCodecBuilder.mapCodec(i -> i.group(
            Step.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("steps").forGetter(Story::steps),
            ResourceLocation.CODEC.optionalFieldOf("atmosphere").forGetter(Story::atmosphere),
            Strict.typed(Reward.CODEC, Reward::codec, "type").listOf().optionalFieldOf("coming_in", List.of()).forGetter(Story::comingIn)
    ).apply(i, Story::new)));

    /** The air while the step {@code at} is on, from 0 on, or once it is over. */
    public Optional<ResourceLocation> air(int at) {
        for (int i = Math.min(at, steps.size() - 1); i >= 0; i--) if (steps.get(i).atmosphere.isPresent()) return steps.get(i).atmosphere;
        return atmosphere;
    }

    /** The names of the building's markers it goes by. */
    public List<String> marked() {
        return Stream.concat(comingIn.stream().flatMap(Story::marked), steps.stream().flatMap(step -> Stream.concat(step.acts().stream().flatMap(act -> marked(act.what())), step.until().stream().flatMap(Story::marked)))).distinct().toList();
    }

    private static Stream<String> marked(Reward what) {
        return switch (what) {
            case Rewards.All all -> all.rewards().stream().flatMap(Story::marked);
            case Acts.Run run -> run.at().stream();
            default -> Stream.empty();
        };
    }

    private static Stream<String> marked(Condition condition) {
        return switch (condition) {
            case Conditions.AllOf all -> all.conditions().stream().flatMap(Story::marked);
            case Conditions.AnyOf any -> any.conditions().stream().flatMap(Story::marked);
            case Conditions.Not not -> marked(not.condition());
            case Looks.Near near -> Stream.of(near.at());
            case Looks.SwitchedOn point -> Stream.of(point.at());
            default -> Stream.empty();
        };
    }
}
