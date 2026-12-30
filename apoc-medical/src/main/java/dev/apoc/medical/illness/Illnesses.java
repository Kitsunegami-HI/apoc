package dev.apoc.medical.illness;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.temperature.Temperature;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * The illnesses apoc-medical knows ({@link Illness}), read again on {@code /reload}, and what a body feels of those it
 * has. Most run by the clock from when they were caught ({@link Body#illnesses}); the infection and a drug overdose go
 * by what they always have, and only take what they feel like from here. An illness that is not (or no longer) in the
 * data stays on the body and does nothing.
 *
 * <p>The player is told what they feel, never of what (decision 47).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Illnesses {
    public static final ResourceLocation INFECTION = ApocMedical.id("infection"), OVERDOSE = ApocMedical.id("overdose");

    public static final ResourceLocation WITHDRAWAL = ApocMedical.id("withdrawal");

    /** The stage of those that do not run by their own clock; 0 for none. */
    private static final Map<ResourceLocation, ToIntFunction<Body>> DRIVEN = Map.of(
            INFECTION, Infection::stageOf,
            Radiation.RADIATION, Radiation::stage,
            Miasma.MIASMA, Miasma::stage,
            Temperature.HYPOTHERMIA, Temperature::stage,
            WITHDRAWAL, body -> Drugs.active(body, Drug.EffectTypes.CALM) ? 0 : body.dependence().withdrawal(kind -> Drugs.working(body, kind)),
            OVERDOSE, body -> body.drugLoad() > 0 ? Overdose.stage(body.drugLoad()) : 0);

    private static volatile Map<ResourceLocation, Illness> byId = Map.of();

    static final CodecJsonLoader<Illness> LOADER = new CodecJsonLoader<>("apoc_medical/illness", Illness.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Illness> entries) {
            byId = entries;
        }
    };

    private Illnesses() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** The illnesses that can be caught: those that run by their own clock. */
    public static List<ResourceLocation> catchable() {
        return byId.keySet().stream().filter(id -> !DRIVEN.containsKey(id)).sorted().toList();
    }

    /** Catches {@code id}, from its beginning; nothing for someone who has it. */
    public static void infect(Body body, ResourceLocation id) {
        if (Subsystem.ILLNESS.on() && !DRIVEN.containsKey(id) && byId.containsKey(id) && !body.illnesses().containsKey(id)) body.setIllness(id, 0);
    }

    /** Cures {@code id}, if it is no further than {@code stage}; at any stage if that is 0. */
    public static void cure(Body body, ResourceLocation id, int stage) {
        if (stage == 0 || stage(body, id) <= stage) body.setIllness(id, -1);
    }

    /** The stage {@code id} is in, from 1; 0 for not having it. */
    public static int stage(Body body, ResourceLocation id) {
        ToIntFunction<Body> driven = DRIVEN.get(id);
        if (driven != null) return driven.applyAsInt(body);
        Integer ticks = body.illnesses().get(id);
        Illness illness = byId.get(id);
        return ticks == null || illness == null ? 0 : illness.stageAt(ticks);
    }

    /** What the body feels, of everything it has: the worst of each symptom, not their sum. */
    public static Map<Symptom, Integer> symptoms(Body body) {
        Map<Symptom, Integer> worst = new EnumMap<>(Symptom.class);
        byId.forEach((id, illness) -> illness.symptoms(stage(body, id)).forEach((symptom, level) -> worst.merge(symptom, level, Math::max)));
        int drugNausea = Math.round(Drugs.level(body, Drug.EffectTypes.NAUSEA, null));
        if (drugNausea > 0) worst.merge(Symptom.NAUSEA, Math.min(Symptom.BAD, drugNausea), Math::max);
        int dizziness = Math.round(Drugs.level(body, Drug.EffectTypes.DIZZINESS, null));
        if (dizziness > 0) worst.merge(Symptom.DIZZINESS, Math.min(Symptom.BAD, dizziness), Math::max);
        int weakness = Math.round(Drugs.level(body, Drug.EffectTypes.WEAKNESS, null));
        if (weakness > 0) worst.merge(Symptom.WEAKNESS, Math.min(Symptom.BAD, weakness), Math::max);
        if (Drugs.active(body, Drug.EffectTypes.STIMULATE)) worst.remove(Symptom.WEAKNESS);
        if (Drugs.active(body, Drug.EffectTypes.CALM)) worst.remove(Symptom.TREMOR);
        return worst;
    }

    /** How bad {@code symptom} is now; 0 for not at all. */
    public static int level(Body body, Symptom symptom) {
        return symptoms(body).getOrDefault(symptom, 0);
    }

    /** One tick: the clocks run, and what has passed is gone. */
    static void tick(Body body) {
        for (ResourceLocation id : List.copyOf(body.illnesses().keySet())) {
            Illness illness = byId.get(id);
            int ticks = body.illnesses().get(id) + 1;
            body.setIllness(id, illness != null && illness.stageAt(ticks) == 0 ? -1 : ticks);
        }
    }

    /** The translation key of an illness's name: {@code <namespace>.illness.<path>}. */
    public static String nameKey(ResourceLocation id) {
        return id.getNamespace() + ".illness." + id.getPath().replace('/', '.');
    }
}
