package dev.apoc.medical.injury;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * A paid treatment (lib 1.30.0 {@code MedicalApi.treatment} and {@code treat}; design doc: trade, 治疗): a doctor with all
 * he needs mends the wounds to the body, all of them at once; the nun and the ark's infirmary do it for money. Every part
 * full again (a part at zero too, which outside it only surgery brings back), its whole maximum back if surgery off a bed
 * took some (lib 1.38.0; the lead, 2026-12-19), but for a limb that has come off, which stays off; every injury off its part (bleeding of any kind, fractures, burns, pain),
 * the lethal wound over. What is inside stays as it was: illnesses seen or not yet,
 * the infection, radiation and miasma, the drugs at work and their load (an overdose with it). One who is down has
 * nothing mended until got up, unless the treatment brings him round as well (lib 1.33.0 {@code MedicalApi.bringingRound}
 * and {@code bringRound}; the lead, 2026-12-19: the nun treats the dying too): up, and mended alike. Server side.
 */
public final class Mending {
    /** A part short of less than this is not counted as hurt: rounding, and what recovery fills in a moment. */
    static final float NOTHING = 0.05f;

    private Mending() {}

    /** What a treatment would mend on {@code patient} now; empty for nothing, no body, or down. */
    public static Optional<MedicalApi.Treatment> of(LivingEntity patient) {
        if (!treatable(patient) || Downed.is(patient)) return Optional.empty();
        return listed(Reconciler.settle(patient));
    }

    /**
     * What a treatment that brings {@code patient} round would mend: for one down (held too), what {@link #of} would list
     * once up, always present (bringing round is something), even with nothing on the body counted. Empty for one up, no
     * body, or dead.
     */
    public static Optional<MedicalApi.Treatment> ofDown(LivingEntity patient) {
        if (!treatable(patient) || !Downed.is(patient)) return Optional.empty();
        Body body = Reconciler.settle(patient);
        return Optional.of(listed(body).orElseGet(() -> new MedicalApi.Treatment(0, 0, 0, body.lethal(), List.of(), 0)));
    }

    /** Whether {@code patient} could be treated at all: on the server, with a body, alive. */
    private static boolean treatable(LivingEntity patient) {
        return !patient.level().isClientSide() && Bodies.has(patient) && patient.isAlive();
    }

    /**
     * What is wrong with {@code body}, as a treatment counts it; empty for nothing. The health missing is counted to each
     * part's whole maximum, which the treatment gives back.
     */
    private static Optional<MedicalApi.Treatment> listed(Body body) {
        float missing = 0;
        int wounds = 0, disabled = 0, reduced = 0;
        List<Component> lines = new ArrayList<>();
        for (Part part : Part.ALL) {
            List<Component> what = new ArrayList<>();
            if (body.severed(part)) {
                // Nobody gives a limb back: only what is wrong with its stump counts.
                if (body.wounds(part).isEmpty()) continue;
                what.add(Component.translatable("apoc_medical.screen.condition.severed"));
            } else if (body.disabled(part)) {
                disabled++;
                what.add(Component.translatable("apoc_medical.screen.condition.disabled"));
            }
            if (body.reduced(part)) {
                reduced++;
                what.add(Component.translatable("apoc_medical.treatment.reduced", number(body.max(part))));
            }
            if (part == Part.CHEST && body.lethal()) what.add(Component.translatable("apoc_medical.screen.condition.lethal"));
            for (ResourceLocation id : body.wounds(part).keySet()) {
                if (!shows(id)) continue;
                wounds++;
                what.add(Component.translatable(Injuries.nameKey(id)));
            }
            float shortOf = body.severed(part) ? 0 : body.fullMax(part) - body.hp(part);
            if (shortOf >= NOTHING) missing += shortOf;
            else if (what.isEmpty()) continue;
            lines.add(line(part, body, what));
        }
        if (missing <= 0 && wounds == 0 && disabled == 0 && reduced == 0 && !body.lethal()) return Optional.empty();
        return Optional.of(new MedicalApi.Treatment(missing, wounds, disabled, body.lethal(), lines, reduced));
    }

    /** Mends what {@link #of} lists on {@code patient}, at once; whether there was anything. */
    public static boolean mend(LivingEntity patient) {
        if (of(patient).isEmpty()) return false;
        Body body = Bodies.of(patient);
        whole(body);
        Bodies.apply(patient, body);
        return true;
    }

    /**
     * Brings {@code patient}, down or held, round and mends what {@link #ofDown} lists, at once: up, whole, no lethal wound
     * ({@link Downed#broughtRound}: the revival posted, no rescuer); whether it was down.
     */
    public static boolean bringRound(LivingEntity patient) {
        if (ofDown(patient).isEmpty()) return false;
        Body body = Bodies.of(patient);
        whole(body);
        Downed.broughtRound(patient, body);
        return true;
    }

    /** Every part whole and full, no injury on any, no lethal wound; what is inside left as it is. */
    private static void whole(Body body) {
        body.removeWoundsIf((id, wound) -> true);
        body.setLethal(false);
        for (Part part : Part.ALL) {
            body.restore(part);
            body.set(part, body.max(part));
        }
    }

    /** Whether a wound counts, and is named: its injury is in the data and at work. One that is not does nothing. */
    private static boolean shows(ResourceLocation injury) {
        return Injuries.get(injury) != null && Injuries.on(injury);
    }

    /** "Left leg 3.0/10.0: disabled, fracture", the part's whole maximum after the slash. */
    private static Component line(Part part, Body body, List<Component> what) {
        Component name = Component.translatable("apoc_medical.part." + part.id());
        String hp = number(body.hp(part)), max = number(body.fullMax(part));
        if (what.isEmpty()) return Component.translatable("apoc_medical.treatment.part", name, hp, max);
        MutableComponent list = Component.empty();
        for (int i = 0; i < what.size(); i++) {
            if (i > 0) list.append(Component.translatable("apoc_medical.treatment.and"));
            list.append(what.get(i));
        }
        return Component.translatable("apoc_medical.treatment.part.hurt", name, hp, max, list);
    }

    private static String number(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
