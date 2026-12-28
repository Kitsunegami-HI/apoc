package dev.apoc.medical.injury;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.body.Part;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageSource;

/**
 * An injury, as data ({@code data/<namespace>/apoc_medical/injury/<name>.json}, id {@code <namespace>:<name>}): what it
 * does while on a part, what it does once treated, and which damage gives it. Not a potion effect (design doc, medical,
 * principle 3): milk and cleansing do not touch it. A sample:
 *
 * <pre>{@code
 * {
 *   "bleed": 0.15,
 *   "pain": 1,
 *   "causes": [{"damage": "#apoc:slashing", "min_damage": 5, "chance": 0.05, "per_damage": 0.03}]
 * }
 * }</pre>
 *
 * @param effects  while untreated, at severity 1 (they scale with the wound's severity)
 * @param treated  once treated (a splinted fracture); without it, treating takes the injury off
 * @param causes   damage that may give it, rolled for each part the damage lands on
 * @param parts    the parts it can be on; empty for any
 * @param duration ticks after which it goes by itself; 0 for never (it waits for treatment)
 * @param repairFloor lowest severity the repair potion can reach, 0 to close, 1 to leave it alone
 */
public record Injury(Effects effects, Optional<Effects> treated, List<Cause> causes, List<Part> parts, int duration,
                     float repairFloor) {
    static final Codec<Part> PART = Codec.STRING.comapFlatMap(id -> {
        Part p = Part.byId(id);
        return p != null ? DataResult.success(p) : DataResult.error(() -> "No body part " + id);
    }, Part::id);

    public static final Codec<Injury> CODEC = RecordCodecBuilder.create(i -> i.group(
            Effects.MAP_CODEC.forGetter(Injury::effects),
            Effects.CODEC.optionalFieldOf("treated").forGetter(Injury::treated),
            Cause.CODEC.listOf().optionalFieldOf("causes", List.of()).forGetter(Injury::causes),
            PART.listOf().optionalFieldOf("parts", List.of()).forGetter(Injury::parts),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("duration", 0).forGetter(Injury::duration),
            Codec.floatRange(0, 1).optionalFieldOf("repair_floor", 1f).forGetter(Injury::repairFloor)
    ).apply(i, Injury::new));

    /** Whether it can be on {@code part}. */
    public boolean allows(Part part) {
        return parts.isEmpty() || parts.contains(part);
    }

    /** What it does now: its treated effects if treated and it has them. */
    public Effects effects(boolean isTreated) {
        return isTreated ? treated.orElse(effects) : effects;
    }

    /**
     * What an injury does at severity 1.
     *
     * @param bleed  the part's health lost per second
     * @param pain   added to the body's pain
     * @param debuff the part's debuffs, multiplied (a fracture: 2); any above 0 makes the part count as heavily hurt for
     *               them. 0: none of its own
     * @param grade  levels added to the limp or tremor of a disabled arm or leg it is on (a fracture: 1; splinted: 0).
     *               Whatever the severity, and not added up: the most among the disabled limbs' wounds counts
     */
    public record Effects(float bleed, float pain, float debuff, int grade) {
        public static final Effects NONE = new Effects(0, 0, 0, 0);
        public static final MapCodec<Effects> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.floatRange(0, Float.MAX_VALUE).optionalFieldOf("bleed", 0f).forGetter(Effects::bleed),
                Codec.FLOAT.optionalFieldOf("pain", 0f).forGetter(Effects::pain),
                Codec.floatRange(0, 100).optionalFieldOf("debuff", 0f).forGetter(Effects::debuff),
                Codec.intRange(0, 10).optionalFieldOf("grade", 0).forGetter(Effects::grade)
        ).apply(i, Effects::new));
        public static final Codec<Effects> CODEC = MAP_CODEC.codec();
    }

    /**
     * Damage that may give the injury. For each part a hit lands on, it is rolled when that part took at least
     * {@code min_damage}, with the chance {@code chance + per_damage × the part's damage} (capped at 1).
     *
     * @param damage a damage type ({@code minecraft:arrow}) or a tag of them ({@code #apoc:slashing})
     */
    public record Cause(ExtraCodecs.TagOrElementLocation damage, float minDamage, float chance, float perDamage) {
        public static final Codec<Cause> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("damage").forGetter(Cause::damage),
                Codec.FLOAT.optionalFieldOf("min_damage", 0f).forGetter(Cause::minDamage),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 0f).forGetter(Cause::chance),
                Codec.FLOAT.optionalFieldOf("per_damage", 0f).forGetter(Cause::perDamage)
        ).apply(i, Cause::new));

        /**
         * Whether a hit of {@code source}, of the given {@link HitKinds kinds}, is this cause. A lib damage kind tag
         * ({@code #apoc:slashing}, {@code #apoc:piercing}, {@code #apoc:blunt}, {@code #apoc:bite}) matches by the hit's
         * kind, which for melee looks at the weapon and the attacker; anything else by the damage type.
         */
        public boolean matches(DamageSource source, Set<HitKinds.Kind> kinds) {
            if (damage.tag()) {
                HitKinds.Kind kind = HitKinds.Kind.byTag(damage.id());
                return kind != null ? kinds.contains(kind) : source.is(TagKey.create(Registries.DAMAGE_TYPE, damage.id()));
            }
            return source.is(ResourceKey.create(Registries.DAMAGE_TYPE, damage.id()));
        }

        /** The chance that a part that took {@code amount} gets the injury. */
        public float chance(float amount) {
            if (!(amount > 0) || amount < minDamage) return 0;
            return Math.max(0, Math.min(1, chance + perDamage * amount));
        }
    }
}
