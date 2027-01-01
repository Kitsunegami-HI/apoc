package dev.apoc.companion.reserve;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.character.Aptitudes;
import dev.apoc.companion.character.Persona;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * How practised a reserve operator one takes on is (the lead, 2027-01-01): {@code
 * data/<namespace>/apoc_companion/reserve_rank/<id>.json}: {@code {"order": 2, "trust": 1, "fee": 200, "skill": [4, 10]}}.
 *
 * @param order where it stands among the others
 * @param trust how far the reserve must trust one who asks for it
 * @param fee   what it costs beside her kit
 * @param skill the level she comes with in her trade, in the gun she is issued and with a pistol, and the highest she comes to
 */
public record Rank(int order, int trust, long fee, Skills.Grade skill) {
    public static final Codec<Rank> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("order").forGetter(Rank::order),
            Codec.intRange(1, 10).optionalFieldOf("trust", 1).forGetter(Rank::trust),
            Codec.LONG.validate(f -> f >= 0 ? DataResult.success(f) : DataResult.error(() -> "a fee is not less than nothing")).fieldOf("fee").forGetter(Rank::fee),
            Aptitudes.GRADE.fieldOf("skill").forGetter(Rank::skill)
    ).apply(i, Rank::new));
    public static final CodecJsonLoader<Rank> LOADER = new CodecJsonLoader<>("apoc_companion/reserve_rank", CODEC) {};

    /** All there are, in their order. */
    public static List<ResourceLocation> all() {
        return Kit.ordered(LOADER.entries(), Rank::order);
    }

    public static Component name(ResourceLocation id) {
        return Component.translatable(id.toLanguageKey("reserve_rank"));
    }

    /** What one of this rank is born to, of {@code persona}'s trade and issued a gun worked by {@code gun}'s skill. */
    Map<ResourceLocation, Skills.Grade> grades(Persona persona, @javax.annotation.Nullable ResourceLocation gun) {
        Map<ResourceLocation, Skills.Grade> all = new HashMap<>();
        Aptitudes.of(persona).keySet().forEach(s -> all.put(s, skill));
        if (gun != null) all.put(gun, skill);
        all.put(Skills.PISTOL, skill);
        return all;
    }
}
