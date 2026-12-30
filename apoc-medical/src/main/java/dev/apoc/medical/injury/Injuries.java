package dev.apoc.medical.injury;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * The injuries apoc-medical knows: every file in {@code data/<namespace>/apoc_medical/injury/} ({@link Injury}), read
 * again on {@code /reload}. Its own are light and heavy bleeding, fractures, burns, and pain given directly (through
 * {@code MedicalApi}); which damage gives which goes by the kind of hit ({@link HitKinds}: for melee the weapon, then
 * the attacker; otherwise the lib's damage kind tags) and vanilla's tags ({@code #minecraft:is_fall},
 * {@code #minecraft:is_fire}, {@code #minecraft:is_explosion}). A wound whose injury is not (or no longer) in the data stays on the body and does
 * nothing. Server side.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Injuries {
    public static final ResourceLocation LIGHT_BLEED = ApocMedical.id("light_bleed");
    public static final ResourceLocation HEAVY_BLEED = ApocMedical.id("heavy_bleed");
    public static final ResourceLocation FRACTURE = ApocMedical.id("fracture");
    public static final ResourceLocation BURN = ApocMedical.id("burn");
    public static final ResourceLocation PAIN = ApocMedical.id("pain");
    /** What a limb that came off leaves ({@link Severed}): nothing in a bandage or a surgery kit stops it, only cautery or a surgery bed. */
    public static final ResourceLocation HEMORRHAGE = ApocMedical.id("hemorrhage");
    /** What searing a stump leaves, besides the burn: worse than {@link #PAIN}, and longer. */
    public static final ResourceLocation STUMP_PAIN = ApocMedical.id("stump_pain");

    private static volatile Map<ResourceLocation, Injury> byId = Map.of();

    static final CodecJsonLoader<Injury> LOADER = new CodecJsonLoader<>("apoc_medical/injury", Injury.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Injury> entries) {
            byId = entries;
        }
    };

    private Injuries() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    public static @Nullable Injury get(ResourceLocation id) {
        return byId.get(id);
    }

    public static Map<ResourceLocation, Injury> all() {
        return byId;
    }

    /**
     * Rolls the injuries a hit gives: for each part it landed on ({@code perPart}: the damage each part took, by
     * ordinal, before anything overflowed), each injury once, with the best chance among its causes that match.
     */
    public static void inflict(Body body, DamageSource source, float[] perPart, RandomSource random) {
        inflict(body, source, new float[Part.COUNT], perPart, random);
    }

    /**
     * As {@link #inflict(Body, DamageSource, float[], RandomSource)}, for a hit that comes in more than one go and has
     * already dealt {@code before}, and been rolled for it: rolls what is left, so in all the odds are those of the whole.
     */
    public static void inflict(Body body, DamageSource source, float[] before, float[] perPart, RandomSource random) {
        Set<HitKinds.Kind> kinds = HitKinds.of(source);
        for (Map.Entry<ResourceLocation, Injury> e : byId.entrySet()) {
            Injury injury = e.getValue();
            if (!on(e.getKey(), injury)) continue;
            for (Part part : Part.ALL) {
                float amount = perPart[part.ordinal()], was = before[part.ordinal()];
                if (!(amount > 0) || !injury.allows(part) || body.severed(part)) continue;
                float chance = 0, had = 0;
                for (Injury.Cause cause : injury.causes()) {
                    if (!cause.matches(source, kinds)) continue;
                    chance = Math.max(chance, cause.chance(was + amount));
                    had = Math.max(had, cause.chance(was));
                }
                if (chance > had && random.nextFloat() < (chance - had) / (1 - had)) body.addWound(part, e.getKey(), 1);
            }
        }
    }

    /** The translation key of an injury's name: {@code <namespace>.injury.<path>}. */
    public static String nameKey(ResourceLocation id) {
        return id.getNamespace() + ".injury." + id.getPath().replace('/', '.');
    }

    /** What a wound does now. */
    public static Injury.Effects effects(ResourceLocation id, Wound wound) {
        Injury injury = byId.get(id);
        return injury == null || !on(id, injury) ? Injury.Effects.NONE : injury.effects(wound.treated());
    }

    /** Whether an injury is at work ({@link Subsystem}); one that is not is not given. */
    public static boolean on(ResourceLocation id) {
        Injury injury = byId.get(id);
        return injury == null || on(id, injury);
    }

    private static boolean on(ResourceLocation id, Injury injury) {
        if (injury.effects().bleed() > 0 && !Subsystem.BLEEDING.on()) return false;
        return !id.equals(FRACTURE) || Subsystem.FRACTURES.on();
    }

    /** Whether the injury {@code id} bleeds while untreated (light and heavy bleeding, and any a pack adds that bleeds). */
    public static boolean bleeds(ResourceLocation id) {
        Injury injury = byId.get(id);
        return injury != null ? injury.effects().bleed() > 0 : id.equals(LIGHT_BLEED) || id.equals(HEAVY_BLEED);
    }

    /** The part's health lost per second to its wounds, {@code flows} of it (0–1) under what holds bleeding back: only a whole-body drug holds a hemorrhage. */
    public static float bleed(Body body, Part part, float flows) {
        float sum = 0;
        for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) {
            sum += effects(e.getKey(), e.getValue()).bleed() * e.getValue().severity() * (e.getKey().equals(HEMORRHAGE) ? Drugs.wholeBleedFactor(body) : flows);
        }
        return sum;
    }

    /** The body's pain from all its wounds. */
    public static float pain(Body body) {
        float sum = 0;
        for (Part part : Part.ALL) {
            for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) sum += effects(e.getKey(), e.getValue()).pain() * e.getValue().severity();
        }
        return Math.max(0, sum);
    }

    static boolean ignoresFracture(Body body, Part part) {
        return Drugs.active(body, Drug.EffectTypes.IGNORE_FRACTURES)
                || (part == Part.LEFT_LEG || part == Part.RIGHT_LEG) && Drugs.active(body, Drug.EffectTypes.IGNORE_LEGS);
    }

    /** The worst debuff multiplier among the part's wounds; 0 when none has one. */
    public static float debuff(Body body, Part part) {
        float worst = 0;
        for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) {
            if (e.getKey().equals(FRACTURE) && ignoresFracture(body, part)) continue;
            worst = Math.max(worst, effects(e.getKey(), e.getValue()).debuff());
        }
        return worst;
    }

    /** The most levels the part's wounds add to its limb's limp or tremor ({@link Injury.Effects#grade}); 0 for none. */
    public static int grade(Body body, Part part) {
        int most = 0;
        for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) {
            if (e.getKey().equals(FRACTURE) && ignoresFracture(body, part)) continue;
            most = Math.max(most, effects(e.getKey(), e.getValue()).grade());
        }
        return most;
    }

    /** Ages every wound a tick and takes off those whose injury lasts only so long, but for a {@link Wound#lasting lasting} one. */
    public static void age(Body body) {
        boolean locked = Drugs.wholeBleedFactor(body) == 0;
        body.ageWounds(id -> locked && bleeds(id));
        body.removeWoundsIf((id, wound) -> {
            Injury injury = byId.get(id);
            return injury != null && injury.duration() > 0 && !wound.lasting() && wound.age() >= injury.duration();
        });
    }

    /**
     * Where an injury given without a part goes (through {@code MedicalApi}): the part the last hit landed on, else the
     * chest; if the injury cannot be there, the first part it can be on.
     */
    public static Part partFor(Body body, ResourceLocation id) {
        Part part = body.lastHit() != null ? body.lastHit() : Part.CHEST;
        if (body.severed(part)) part = Part.CHEST;
        Injury injury = byId.get(id);
        if (injury == null || injury.allows(part)) return part;
        return injury.parts().getFirst();
    }
}
