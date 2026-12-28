package dev.apoc.skills;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What someone has practised: on them, and saved with them. A player's goes through his death; a companion's is with her
 * wherever her body goes, the hires' snapshot of her among them.
 */
public final class Practice {
    private static final Codec<Map<ResourceLocation, Double>> AMOUNTS = Codec.unboundedMap(ResourceLocation.CODEC, Codec.DOUBLE);
    private static final Codec<Practice> CODEC = RecordCodecBuilder.create(i -> i.group(
            AMOUNTS.optionalFieldOf("done", Map.of()).forGetter(p -> p.done),
            AMOUNTS.optionalFieldOf("round", Map.of()).forGetter(p -> p.round),
            Codec.STRING.optionalFieldOf("which", "").forGetter(p -> p.which),
            UUIDUtil.CODEC.optionalFieldOf("sortie").forGetter(p -> Optional.ofNullable(p.sortie))
    ).apply(i, Practice::new));

    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocSkills.MODID);
    static final Supplier<AttachmentType<Practice>> TYPE = TYPES.register("practice", () -> AttachmentType.builder(() -> new Practice())
            .serialize(CODEC, p -> !p.done.isEmpty() || !p.round.isEmpty() || p.sortie != null).copyOnDeath().build());

    /** What counted, by skill, since the beginning; and all of it that was done this round, whatever it counted for. */
    final Map<ResourceLocation, Double> done = new HashMap<>(), round = new HashMap<>();
    /** Which round {@link #round} is of. */
    String which = "";
    /** A player's sortie, while he is on one. */
    UUID sortie;
    /** What one not a player was born with ({@link Skills#endow}): not saved. */
    Map<ResourceLocation, Skills.Grade> born = Map.of();
    /** Whether his client is to be told. */
    boolean changed;

    private Practice() {}

    private Practice(Map<ResourceLocation, Double> done, Map<ResourceLocation, Double> round, String which, Optional<UUID> sortie) {
        this.done.putAll(done);
        this.round.putAll(round);
        this.which = which;
        this.sortie = sortie.orElse(null);
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    double done(ResourceLocation skill) {
        return done.getOrDefault(skill, 0.0);
    }

    Skills.Grade born(ResourceLocation skill) {
        return born.getOrDefault(skill, Course.PLAIN);
    }

    int level(ResourceLocation skill, Course course) {
        return course.level(born(skill), done(skill));
    }

    /** Takes {@code amount} of {@code skill} done in the round {@code now}, for what it counts. */
    void add(ResourceLocation skill, Course course, double amount, String now) {
        if (!now.equals(which)) {
            which = now;
            round.clear();
        }
        double before = round.getOrDefault(skill, 0.0);
        round.put(skill, before + amount);
        // Nothing is learned past the highest: it does not wait there for a higher one.
        double most = course.needed(course.cap(born(skill))) - course.needed(born(skill).start());
        done.put(skill, Math.min(most, done(skill) + course.counts(before, amount)));
        changed = true;
    }
}
