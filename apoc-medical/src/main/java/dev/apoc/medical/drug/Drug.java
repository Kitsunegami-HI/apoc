package dev.apoc.medical.drug;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.slf4j.Logger;

/**
 * A drug, as data ({@code data/<namespace>/apoc_medical/drug/<name>.json}; design: 医疗 药品与用药 v0.1). Which item it
 * is (or items, by a tag: {@code "#minecraft:wool"}), how long it takes to use, what it is used on, how it comes on and
 * wears off ({@link Curve}), what it does at full strength ({@link Effect}s, side effects included), which wounds it
 * treats, and how much drug load it adds.
 *
 * <pre>{@code
 * {
 *   "item": "apoc_medical:painkiller",
 *   "tier": "standard",
 *   "use_ticks": 40,
 *   "target": "self",
 *   "classes": ["analgesic"],
 *   "load": 15,
 *   "curve": {"delay": 100, "rise": 60, "hold": 6000, "fade": 600},
 *   "effects": [{"type": "apoc_medical:suppress_pain", "level": 2}],
 *   "side_effects": [{"type": "apoc_medical:drowsy", "level": 1}]
 * }
 * }</pre>
 *
 * @param useTicks      how long using it takes (times {@code downedUseFactor} while downed); being hurt does not stop
 *                      it (the lead, 2026-12-19), doing anything else does
 * @param target        what it is used on
 * @param parts         for {@link Target#PART}: the parts it can go on; empty for any
 * @param treats        wounds it treats, once it reaches full strength: treated if the injury has treated effects (a
 *                      splinted fracture), otherwise taken off. On a part drug, a part with one of them is chosen first
 * @param seeks         more wounds that make a part the one to use it on, without treating them (a tourniquet seeks heavy
 *                      bleeding, which it only holds back)
 * @param cures         wounds it takes off the part for good, all of them at once, treated already or not (a surgery kit and
 *                      fractures)
 * @param illnesses     illnesses it cures once it reaches full strength, each with the last stage it still does so; 0
 *                      for any
 * @param classes       drug classes (analgesic, sedative, stimulant, anticoagulant, arcane), for interactions and tolerance
 * @param load          drug load added by each use
 * @param maxLoss       for a surgery kit ({@code max_loss}, 0–0.95): the share of its max health a part at zero loses when
 *                      the kit brings it back off a surgery bed ({@link Surgery}; the lead, 2026-12-19). 0 for none
 * @param count         how many of the item one use takes, from the one slot (five cartridges pulled apart); 1 if not said
 * @param needs         what the user must have on them besides, and keeps (a light, to set powder off)
 * @param improvised    a desperate measure (the lead, 2026-12-26): players may use it, on anyone, but nobody else does of
 *                      their own accord ({@code MedicalApi#plan}), so companions keep their powder and burn no one
 * @param addiction     how much of a habit this use adds, and of which class
 * @param playerOnly    only players choose to use it, on themselves or someone else
 * @param note          a line the medical screen says of it, by the item and while it is dragged: what it costs
 */
public record Drug(ItemKind item, Tier tier, int useTicks, Target target, Animation animation, List<Part> parts,
        List<ResourceLocation> treats, List<ResourceLocation> seeks, List<ResourceLocation> alsoTreats, List<ResourceLocation> cures,
        Map<ResourceLocation, Integer> illnesses, List<String> classes, float load, Curve curve,
        List<Effect> effects, List<Effect> sideEffects, List<Aftermath> aftermath, float maxLoss, int count, Optional<ItemKind> needs,
        boolean improvised, Optional<Component> note, Optional<Addiction> addiction, boolean playerOnly) {
    public record Addiction(String kind, float amount) {
        static final Codec<Addiction> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("class").forGetter(Addiction::kind),
                Codec.floatRange(0, 100).fieldOf("amount").forGetter(Addiction::amount)
        ).apply(i, Addiction::new));
    }

    private record Tail(List<ResourceLocation> alsoTreats, List<Effect> effects, List<Effect> sideEffects, List<Aftermath> aftermath, float maxLoss,
            int count, Optional<ItemKind> needs, boolean improvised, Optional<Component> note, Optional<Addiction> addiction, boolean playerOnly) {
        static final MapCodec<Tail> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceLocation.CODEC.listOf().optionalFieldOf("also_treats", List.of()).forGetter(Tail::alsoTreats),
                Effect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Tail::effects),
                Effect.CODEC.listOf().optionalFieldOf("side_effects", List.of()).forGetter(Tail::sideEffects),
                Aftermath.CODEC.listOf().optionalFieldOf("aftermath", List.of()).forGetter(Tail::aftermath),
                Codec.floatRange(0, 0.95f).optionalFieldOf("max_loss", 0f).forGetter(Tail::maxLoss),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Tail::count),
                ItemKind.CODEC.optionalFieldOf("needs").forGetter(Tail::needs),
                Codec.BOOL.optionalFieldOf("improvised", false).forGetter(Tail::improvised),
                ComponentSerialization.CODEC.optionalFieldOf("note").forGetter(Tail::note),
                Addiction.CODEC.optionalFieldOf("addiction").forGetter(Tail::addiction),
                Codec.BOOL.optionalFieldOf("player_only", false).forGetter(Tail::playerOnly)
        ).apply(i, Tail::new));
    }

    public static final Codec<Drug> CODEC = RecordCodecBuilder.<Drug>create(i -> i.group(
            ItemKind.CODEC.fieldOf("item").forGetter(Drug::item),
            Tier.CODEC.optionalFieldOf("tier", Tier.STANDARD).forGetter(Drug::tier),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("use_ticks", 32).forGetter(Drug::useTicks),
            Target.CODEC.fieldOf("target").forGetter(Drug::target),
            Animation.CODEC.optionalFieldOf("animation", Animation.NONE).forGetter(Drug::animation),
            Effect.PART.listOf().optionalFieldOf("parts", List.of()).forGetter(Drug::parts),
            ResourceLocation.CODEC.listOf().optionalFieldOf("treats", List.of()).forGetter(Drug::treats),
            ResourceLocation.CODEC.listOf().optionalFieldOf("seeks", List.of()).forGetter(Drug::seeks),
            ResourceLocation.CODEC.listOf().optionalFieldOf("cures", List.of()).forGetter(Drug::cures),
            Codec.unboundedMap(ResourceLocation.CODEC, ExtraCodecs.NON_NEGATIVE_INT).optionalFieldOf("illnesses", Map.of()).forGetter(Drug::illnesses),
            Codec.STRING.listOf().optionalFieldOf("classes", List.of()).forGetter(Drug::classes),
            Codec.floatRange(0, 1000).optionalFieldOf("load", 0f).forGetter(Drug::load),
            Curve.CODEC.optionalFieldOf("curve", Curve.INSTANT).forGetter(Drug::curve),
            Tail.CODEC.forGetter(d -> new Tail(d.alsoTreats(), d.effects(), d.sideEffects(), d.aftermath(), d.maxLoss(),
                    d.count(), d.needs(), d.improvised(), d.note(), d.addiction(), d.playerOnly()))
    ).apply(i, (item, tier, useTicks, target, animation, parts, treats, seeks, cures, illnesses, classes, load, curve, tail) ->
            new Drug(item, tier, useTicks, target, animation, parts, treats, seeks, tail.alsoTreats(), cures, illnesses, classes, load, curve,
                    tail.effects(), tail.sideEffects(), tail.aftermath(), tail.maxLoss(), tail.count(), tail.needs(), tail.improvised(), tail.note(),
                    tail.addiction(), tail.playerOnly())))
            // One that comes off again goes back to the player, who must get what they put on.
            .validate(d -> d.curve().indefinite() && d.item().only().isEmpty()
                    ? DataResult.error(() -> "A drug that stays on until taken off must be one item, not a tag") : DataResult.success(d))
            .validate(d -> {
                if (d.curve.indefinite() && !d.aftermath.isEmpty()) return DataResult.error(() -> "An indefinite drug has no aftermath");
                if (d.has(EffectTypes.DETOX) && (d.curve.length() != 0 || d.target == Target.PART))
                    return DataResult.error(() -> "Detox must be instant and for the person");
                for (Effect e : d.allEffects()) {
                    if (e.part.isPresent() && !e.type.equals(EffectTypes.HURT)) return DataResult.error(() -> "Only hurt can specify a part");
                    if (EffectTypes.SUSTAINED.contains(e.type) && d.curve.length() <= d.curve.delay())
                        return DataResult.error(() -> e.type + " needs a duration");
                }
                return DataResult.success(d);
            });

    /** How many ticks aftermath effects linger after {@link #curve} ends; 0 if none or curve is indefinite. */
    public int aftermathTicks() {
        if (curve.indefinite() || aftermath.isEmpty()) return 0;
        int max = 0;
        for (Aftermath a : aftermath) max = Math.max(max, a.ticks());
        return max;
    }

    public boolean allows(Part part) {
        return parts.isEmpty() || parts.contains(part);
    }

    /** Why {@code user} cannot use {@code stack} as this drug now, for want of something ({@link #lacks(Player, ItemStack, int, Optional)}). */
    public @Nullable Component lacks(Player user, ItemStack stack) {
        return lacks(user, stack, count, needs);
    }

    /**
     * Why {@code user} cannot use {@code stack}, a drug that takes {@code count} and {@code needs} something besides: too few,
     * or not the thing on them. Null if they can; one in creative wants for nothing. Either side.
     */
    static @Nullable Component lacks(Player user, ItemStack stack, int count, Optional<ItemKind> needs) {
        if (user.getAbilities().instabuild) return null;
        if (stack.getCount() < count) return Component.translatable("apoc_medical.drug.too_few", count);
        if (needs.isEmpty() || user.getInventory().contains(s -> needs.get().is(s))) return null;
        return Component.translatable("apoc_medical.drug.needs_item", needs.get().name());
    }

    /** Whether it has an effect of {@code type}. */
    public boolean has(ResourceLocation type) {
        for (Effect e : allEffects()) if (e.type().equals(type)) return true;
        return false;
    }

    /** The levels of its effects of {@code type}, added up. */
    public float level(ResourceLocation type) {
        float sum = 0;
        for (Effect e : allEffects()) if (e.type().equals(type)) sum += e.level();
        return sum;
    }

    /** Every effect it has while active, side effects included. */
    public Iterable<Effect> allEffects() {
        return () -> java.util.stream.Stream.concat(effects.stream(), sideEffects.stream()).iterator();
    }

    /** The four tiers (decision 20): mild (slow, no side effects), standard, potent (fast, costly), lifesaving. */
    public enum Tier implements StringRepresentable {
        MILD, STANDARD, POTENT, LIFESAVING;

        static final Codec<Tier> CODEC = StringRepresentable.fromEnum(Tier::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a drug is used on: one part, the whole body (its effects spread over every part), or the person (pain, load). */
    public enum Target implements StringRepresentable {
        PART, BODY, SELF;

        static final Codec<Target> CODEC = StringRepresentable.fromEnum(Target::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * How using it looks and sounds (#132), in first and third person. {@code eat} and {@code drink} are vanilla's; the
     * rest are apoc-medical's own motions, timed by how far the use has got ({@link DrugMotion}), so a slower use (while
     * downed) moves slower:
     *
     * <ul>
     *   <li>{@code wrap}: both hands circle in front of the chest (bandages and dressings);</li>
     *   <li>{@code tighten}: both hands pull apart (a tourniquet);</li>
     *   <li>{@code splint}: both hands press down (a splint);</li>
     *   <li>{@code pill}: the hand goes up to the mouth, once (pills);</li>
     *   <li>{@code kit}: one hand holds the kit, the other takes from it (field and surgery kits);</li>
     *   <li>{@code sear}: the hand presses down, hissing (a cautery iron).</li>
     * </ul>
     */
    public enum Animation implements StringRepresentable {
        NONE(UseAnim.NONE, 0, 0),
        EAT(UseAnim.EAT, 0, 0),
        DRINK(UseAnim.DRINK, 0, 0),
        WRAP(UseAnim.NONE, 3, 0.5f),
        TIGHTEN(UseAnim.NONE, 2, 0.5f),
        SPLINT(UseAnim.NONE, 3, 0.5f),
        PILL(UseAnim.NONE, 1, 0.45f),
        KIT(UseAnim.NONE, 3, 0.5f),
        INJECT(UseAnim.NONE, 1, 0.4f),
        SEAR(UseAnim.NONE, 2, 0.5f);

        /** Reads {@code bandage}, the old name of {@code wrap} (before #132), as {@code wrap}, with a warning. */
        static final Codec<Animation> CODEC = Codec.STRING.comapFlatMap(Animation::byName, Animation::getSerializedName);
        private static final Logger LOG = LogUtils.getLogger();
        final UseAnim anim;
        /** How many times the motion goes round over one use; 0 for none of apoc-medical's own. */
        public final int beats;
        /** Where in each beat its sound is played, 0–1. */
        public final float soundAt;

        Animation(UseAnim anim, int beats, float soundAt) {
            this.anim = anim;
            this.beats = beats;
            this.soundAt = soundAt;
        }

        static DataResult<Animation> byName(String name) {
            if (name.equals("bandage")) {
                LOG.warn("Drug animation \"bandage\" is deprecated and read as \"wrap\"; rename it in the data pack");
                return DataResult.success(WRAP);
            }
            for (Animation a : values()) if (a.getSerializedName().equals(name)) return DataResult.success(a);
            return DataResult.error(() -> "Unknown drug animation: " + name);
        }

        /** One of apoc-medical's own motions, drawn by it rather than by vanilla. */
        public boolean custom() {
            return beats > 0;
        }

        /** Whether the motion takes both hands, so the other hand comes in to help. */
        public boolean twoHanded() {
            return this == WRAP || this == TIGHTEN || this == SPLINT || this == KIT;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * How a drug comes on and wears off, in ticks: nothing for {@code delay}, rising to full over {@code rise}, full for
     * {@code hold} (-1: until taken off, such as a tourniquet), falling to nothing over {@code fade}.
     */
    public record Curve(int delay, int rise, int hold, int fade) {
        public static final Curve INSTANT = new Curve(0, 0, 0, 0);
        public static final Codec<Curve> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("delay", 0).forGetter(Curve::delay),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("rise", 0).forGetter(Curve::rise),
                Codec.intRange(-1, Integer.MAX_VALUE).optionalFieldOf("hold", 0).forGetter(Curve::hold),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("fade", 0).forGetter(Curve::fade)
        ).apply(i, Curve::new));

        /** Until taken off. */
        public boolean indefinite() {
            return hold < 0;
        }

        /** When full strength is first reached. */
        public int full() {
            return delay + rise;
        }

        /** How long it lasts in all; never ends if indefinite. */
        public int length() {
            return indefinite() ? Integer.MAX_VALUE : delay + rise + hold + fade;
        }

        /** Strength {@code t} ticks after use, 0–1. */
        public float strength(int t) {
            if (t < delay) return 0;
            t -= delay;
            if (t < rise) return (t + 1) / (float) rise;
            t -= rise;
            if (indefinite() || t < hold) return 1;
            t -= hold;
            if (t < fade) return 1 - (t + 1) / (float) fade;
            return 0;
        }
    }

    /**
     * One thing a drug does, at its strength: see {@link EffectTypes} for the kinds. Not a potion effect (design doc,
     * medical, principle 3): milk does not touch it.
     *
     * @param level     how strong at full strength (pain suppressed, share of bleeding held back, how drowsy)
     * @param perSecond for effects over time: part health healed or drained per second at full strength
     * @param pastCap   for healing: may fill a heavily hurt part past half
     * @param id        what it leaves, for those that need telling: the injury, the illness, the sound
     * @param chance    for an illness: how likely it is caught, 0–1
     * @param part      where a dose hurts, if different from where it was given
     */
    public record Effect(ResourceLocation type, float level, float perSecond, boolean pastCap, Optional<ResourceLocation> id, float chance, Optional<Part> part) {
        private static final Codec<Part> PART = Codec.STRING.comapFlatMap(id -> {
            Part p = Part.byId(id);
            return p != null ? DataResult.success(p) : DataResult.error(() -> "No body part " + id);
        }, Part::id);

        public static final Codec<Effect> CODEC = RecordCodecBuilder.<Effect>create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("type").forGetter(Effect::type),
                Codec.FLOAT.optionalFieldOf("level", 1f).forGetter(Effect::level),
                Codec.FLOAT.optionalFieldOf("per_second", 0f).forGetter(Effect::perSecond),
                Codec.BOOL.optionalFieldOf("past_cap", false).forGetter(Effect::pastCap),
                ResourceLocation.CODEC.optionalFieldOf("id").forGetter(Effect::id),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1f).forGetter(Effect::chance),
                PART.optionalFieldOf("part").forGetter(Effect::part)
        ).apply(i, Effect::new)).validate(e -> !EffectTypes.ALL.contains(e.type())
                ? DataResult.error(() -> "Unknown drug effect " + e.type() + "; known: " + EffectTypes.ALL)
                : EffectTypes.NAMED.contains(e.type()) && e.id().isEmpty()
                        ? DataResult.error(() -> "Drug effect " + e.type() + " must say which, with \"id\"") : DataResult.success(e));
    }

    /**
     * An aftermath effect that begins once the drug's curve ends and runs for {@code ticks}. Only the kinds that do
     * something then ({@link EffectTypes#AFTERMATH}); a drug file with any other is refused when loading.
     */
    public record Aftermath(ResourceLocation type, float level, float perSecond, int ticks, Optional<Part> part) {
        public static final Codec<Aftermath> CODEC = RecordCodecBuilder.<Aftermath>create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("type").forGetter(Aftermath::type),
                Codec.FLOAT.optionalFieldOf("level", 1f).forGetter(Aftermath::level),
                Codec.FLOAT.optionalFieldOf("per_second", 0f).forGetter(Aftermath::perSecond),
                ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(Aftermath::ticks),
                Effect.PART.optionalFieldOf("part").forGetter(Aftermath::part)
        ).apply(i, Aftermath::new)).validate(e -> EffectTypes.AFTERMATH.contains(e.type())
                && (e.part.isEmpty() || e.type.equals(EffectTypes.HURT)) ? DataResult.success(e)
                : DataResult.error(() -> "Drug effect " + e.type() + " does nothing as an aftermath; it can be one of: " + EffectTypes.AFTERMATH));
    }

    /** The effect kinds apoc-medical knows. */
    public static final class EffectTypes {
        /** Heals the target part (or the body) {@code per_second}; past half on a heavy part only with {@code past_cap}. */
        public static final ResourceLocation HEAL = ApocMedical.id("heal");
        /** Holds back {@code level} (0–1) of the target part's bleeding (the whole body's for a body drug). */
        public static final ResourceLocation STOP_BLEEDING = ApocMedical.id("stop_bleeding");
        /** Drains the target part {@code per_second} (a tourniquet starving the limb). */
        public static final ResourceLocation DRAIN = ApocMedical.id("drain");
        /** Takes {@code level} off the body's pain. */
        public static final ResourceLocation SUPPRESS_PAIN = ApocMedical.id("suppress_pain");
        /** Drowsiness: the edge of sight darkens, {@code level} strong (drawn by the client). */
        public static final ResourceLocation DROWSY = ApocMedical.id("drowsy");
        /** Temporary blackout for {@code level} ticks without downing (strong detox drugs). */
        public static final ResourceLocation FAINT = ApocMedical.id("faint");
        /** Induces {@code level} (1 mild, 2 bad) nausea while active or in aftermath. */
        public static final ResourceLocation NAUSEA = ApocMedical.id("nausea");

        /** Stops the lethal wound draining once at full strength (a surgery kit); of a part drug, on the chest. */
        public static final ResourceLocation STABILIZE = ApocMedical.id("stabilize");

        /** Once at full strength, on a part whose hemorrhage it treats: the burn of it, and pain of {@code level} besides (a cautery iron). */
        public static final ResourceLocation CAUTERIZE = ApocMedical.id("cauterize");

        /** Takes the place of an arm or a leg that came off, fitted lying on a surgery bed ({@link Surgery}): a mechanical arm or leg. */
        public static final ResourceLocation PROSTHETIC = ApocMedical.id("prosthetic");

        /** Once at full strength, ends an infection still in its window (a disinfectant, an antibiotic). */
        public static final ResourceLocation CLEAN_INFECTION = ApocMedical.id("clean_infection");
        /** Once at full strength, stops an infection at any stage and leaves a carrier (an inhibitor). */
        public static final ResourceLocation SUPPRESS_INFECTION = ApocMedical.id("suppress_infection");
        /** Once at full strength, ends an infection at any stage and the carrying (a purifying core). */
        public static final ResourceLocation CURE_INFECTION = ApocMedical.id("cure_infection");
        /** While it lasts, takes the next infection on itself and is used up (a charm). */
        public static final ResourceLocation WARD_INFECTION = ApocMedical.id("ward_infection");

        /** While it lasts, keeps {@code level} (0–1) of the radiation around out (iodine). */
        public static final ResourceLocation BLOCK_RADIATION = ApocMedical.id("block_radiation");
        /** Once at full strength, takes {@code level} of the radiation dose out. */
        public static final ResourceLocation PURGE_RADIATION = ApocMedical.id("purge_radiation");
        /** As {@link #PURGE_RADIATION}, but only given to someone lying on a surgery bed. */
        public static final ResourceLocation DRIP = ApocMedical.id("drip");
        /** While >= 0.5, suppresses radiation sickness stages and lethal effect. */
        public static final ResourceLocation SUPPRESS_RADIATION = ApocMedical.id("suppress_radiation");
        /** Once at full strength, takes {@code level} of the miasma dose out. */
        public static final ResourceLocation PURGE_MIASMA = ApocMedical.id("purge_miasma");

        /** Adds {@code level} to the body's pain, the opposite of {@link #SUPPRESS_PAIN} (spirits on an open wound; mostly an aftermath). */
        public static final ResourceLocation PAIN = ApocMedical.id("pain");
        /**
         * Once at full strength, takes {@code level} health off the specified {@code part} or the target part (off the whole body for a body drug), as any
         * damage does: a limb at zero passes it on, an emptied head or chest downs or kills.
         */
        public static final ResourceLocation HURT = ApocMedical.id("hurt");
        /** Once at full strength, leaves the injury {@code id} on the target part, {@code level} (0–1) severe. */
        public static final ResourceLocation WOUND = ApocMedical.id("wound");
        /** Once at full strength, a {@code chance} of catching the illness {@code id}; only players fall ill. */
        public static final ResourceLocation CATCH_ILLNESS = ApocMedical.id("catch_illness");
        /** Once at full strength, takes {@code level} degrees off the core temperature; only players have one. */
        public static final ResourceLocation CHILL = ApocMedical.id("chill");
        /** Once at full strength, a noise where the patient is that carries {@code level} blocks (lib's {@code NoiseEvent}), heard as the sound {@code id} if it has one. */
        public static final ResourceLocation NOISE = ApocMedical.id("noise");

        /** Gets a downed patient up as a rescue does, without a rescuer. */
        public static final ResourceLocation GET_UP = ApocMedical.id("get_up");
        /** Suppresses this share of all pain, however much there is. */
        public static final ResourceLocation NUMB = ApocMedical.id("numb");
        /** Suppresses penalties from hurt legs, never from a missing leg. */
        public static final ResourceLocation IGNORE_LEGS = ApocMedical.id("ignore_legs");
        /** Suppresses the penalties and strain of fractures. */
        public static final ResourceLocation IGNORE_FRACTURES = ApocMedical.id("ignore_fractures");
        /** Adds this share of walking speed, negative for a loss. */
        public static final ResourceLocation SPEED = ApocMedical.id("speed");
        /** Adds this share of attack speed. */
        public static final ResourceLocation ATTACK_SPEED = ApocMedical.id("attack_speed");
        /** Suppresses weakness and exhaustion. */
        public static final ResourceLocation STIMULATE = ApocMedical.id("stimulate");
        /** Suppresses withdrawal and tremor and halves the sway from pain. */
        public static final ResourceLocation CALM = ApocMedical.id("calm");
        /** Dizziness as an illness would give it, 1 mild or 2 bad. */
        public static final ResourceLocation DIZZINESS = ApocMedical.id("dizziness");
        /** Blurs sight at this strength. */
        public static final ResourceLocation BLUR = ApocMedical.id("blur");
        /** Takes this much off the drug load once. */
        public static final ResourceLocation PURGE_LOAD = ApocMedical.id("purge_load");
        /** Empties the food bar down to this many points once. */
        public static final ResourceLocation STARVE = ApocMedical.id("starve");
        /** Takes this much off the highest dependence and blocks that class for a day. */
        public static final ResourceLocation DETOX = ApocMedical.id("detox");
        /** Pauses the lethal wound clock without stabilizing it. */
        public static final ResourceLocation HOLD_LETHAL = ApocMedical.id("hold_lethal");
        /** Exhaustion after the dose: slower movement and attacks, no sprinting and extra hunger. */
        public static final ResourceLocation EXHAUSTED = ApocMedical.id("exhausted");
        /** Weakness after the dose, 1 mild or 2 bad. */
        public static final ResourceLocation WEAKNESS = ApocMedical.id("weakness");
        /** Once at the end, worsens untreated bleeds, costing heavy ones this much health. */
        public static final ResourceLocation REOPEN = ApocMedical.id("reopen");

        static final Set<ResourceLocation> SUSTAINED = Set.of(NUMB, IGNORE_LEGS, IGNORE_FRACTURES, SPEED, ATTACK_SPEED,
                STIMULATE, CALM, DIZZINESS, BLUR, HOLD_LETHAL);

        /** Effects and side effects during the dose. */
        public static final Set<ResourceLocation> ALL = Set.of(HEAL, STOP_BLEEDING, DRAIN, SUPPRESS_PAIN, DROWSY, FAINT, NAUSEA,
                STABILIZE, CAUTERIZE, PROSTHETIC, CLEAN_INFECTION, SUPPRESS_INFECTION, CURE_INFECTION, WARD_INFECTION,
                BLOCK_RADIATION, PURGE_RADIATION, DRIP, SUPPRESS_RADIATION, PURGE_MIASMA, PAIN, HURT, WOUND, CATCH_ILLNESS, CHILL, NOISE,
                GET_UP, NUMB, IGNORE_LEGS, IGNORE_FRACTURES, SPEED, ATTACK_SPEED, STIMULATE, CALM, DIZZINESS, BLUR,
                PURGE_LOAD, STARVE, DETOX, HOLD_LETHAL);
        /** Those that must say which ({@link Effect#id}). */
        static final Set<ResourceLocation> NAMED = Set.of(WOUND, CATCH_ILLNESS);
        /**
         * The kinds an aftermath can be ({@link Aftermath}): each tick while it lasts ({@code heal}, {@code drain}), once
         * as it begins ({@code faint}, {@code purge_radiation}, {@code hurt}, {@code reopen}), or a level read while it lasts (the rest). Those that act
         * only at full strength (stabilizing, the infection's, the drip, the wounds and noise it makes) or only while the drug
         * works (the charm) are not.
         */
        public static final Set<ResourceLocation> AFTERMATH = Set.of(HEAL, DRAIN, FAINT, PURGE_RADIATION, STOP_BLEEDING, SUPPRESS_PAIN,
                DROWSY, NAUSEA, BLOCK_RADIATION, SUPPRESS_RADIATION, PAIN, HURT, REOPEN, WEAKNESS, EXHAUSTED);

        private EffectTypes() {}
    }
}
