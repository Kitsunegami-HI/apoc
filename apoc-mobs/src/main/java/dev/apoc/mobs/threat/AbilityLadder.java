package dev.apoc.mobs.threat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * The ladder: when each {@link Ability} comes and how likely an infected is to have it
 * ({@code data/<namespace>/apoc_mobs/ability/<name>.json}; /reload reads them again). Drawn once, when it spawns, at the
 * T of the place.
 */
public final class AbilityLadder {
    /**
     * One rung.
     *
     * @param ability   what it gives
     * @param from      the lowest T it comes at
     * @param chance    how likely at {@code from}
     * @param certainAt the T from which every infected has it; the chance climbs straight from {@code from} to here
     * @param entities  which infected it is for; empty for all of this mod's
     * @param tier      the lowest tier of region it comes in (1 to 5: how far out, {@link Peril}); above 1, the chance climbs
     *                  by the tier instead of T
     * @param certainTier the tier from which every infected has it; 0 for the same chance in all
     */
    public record Rung(Ability ability, float from, float chance, float certainAt, List<ResourceLocation> entities, int tier, int certainTier) {
        public Rung(Ability ability, float from, float chance, float certainAt, List<ResourceLocation> entities) {
            this(ability, from, chance, certainAt, entities, 1, 0);
        }

        public static final Codec<Rung> CODEC = RecordCodecBuilder.<Rung>create(i -> i.group(
                Ability.CODEC.fieldOf("ability").forGetter(Rung::ability),
                Codec.floatRange(0, Threat.MAX).optionalFieldOf("from", 0F).forGetter(Rung::from),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1.0F).forGetter(Rung::chance),
                Codec.floatRange(0, Threat.MAX).optionalFieldOf("certain_at", 0F).forGetter(Rung::certainAt),
                ResourceLocation.CODEC.listOf().optionalFieldOf("entities", List.of()).forGetter(Rung::entities),
                Codec.intRange(1, Peril.TIERS).optionalFieldOf("tier", 1).forGetter(Rung::tier),
                Codec.intRange(0, Peril.TIERS).optionalFieldOf("certain_tier", 0).forGetter(Rung::certainTier)
        ).apply(i, Rung::new)).validate(r -> r.certainAt() == 0 || r.certainAt() >= r.from() ? DataResult.success(r)
                : DataResult.error(() -> "certain_at " + r.certainAt() + " is below from " + r.from()));

        /** How likely an infected spawning at {@code threat}, {@code peril} far out, is to have it. */
        public float chanceAt(float threat, float peril) {
            if (tier <= 1) return chanceAt(threat);
            float from = Peril.of(tier), certain = Peril.of(certainTier);
            if (threat < this.from || peril < from - 1e-4F) return 0;
            return certain <= from ? certainTier > 0 ? 1 : chance : Mth.lerp(Mth.clamp((peril - from) / (certain - from), 0, 1), chance, 1);
        }

        /** How likely an infected spawning at {@code threat} is to have it, by that alone. */
        public float chanceAt(float threat) {
            if (threat < from) return 0;
            if (certainAt <= from) return chance;
            return Mth.lerp(Mth.clamp((threat - from) / (certainAt - from), 0, 1), chance, 1);
        }

        boolean appliesTo(EntityType<?> type) {
            return entities.isEmpty() || entities.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type));
        }
    }

    public static final CodecJsonLoader<Rung> LOADER = new CodecJsonLoader<>("apoc_mobs/ability", Rung.CODEC) {};

    private AbilityLadder() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(AbilityLadder::addLoader);
    }

    private static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Draws the abilities of a {@code type} spawning at {@code threat}, {@code peril} far out. */
    public static Set<Ability> draw(EntityType<?> type, float threat, float peril, RandomSource random) {
        return draw(LOADER.entries().values(), type, threat, peril, random);
    }

    static Set<Ability> draw(Iterable<Rung> rungs, EntityType<?> type, float threat, RandomSource random) {
        return draw(rungs, type, threat, 0, random);
    }

    static Set<Ability> draw(Iterable<Rung> rungs, EntityType<?> type, float threat, float peril, RandomSource random) {
        Set<Ability> drawn = EnumSet.noneOf(Ability.class);
        for (Rung r : rungs) {
            if (drawn.contains(r.ability()) || !r.appliesTo(type)) continue;
            float chance = r.chanceAt(threat, peril);
            if (chance >= 1 || chance > 0 && random.nextFloat() < chance) drawn.add(r.ability());
        }
        return drawn;
    }
}
