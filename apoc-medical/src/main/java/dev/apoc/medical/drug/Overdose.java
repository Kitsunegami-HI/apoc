package dev.apoc.medical.drug;

import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import net.minecraft.world.entity.LivingEntity;

/**
 * Too much drug load (design: 医疗 药品与用药, drug load): mild, moderate, severe (sometimes the player goes down) and
 * lethal (sudden death by {@link Drugs#OVERDOSE}). The thresholds are server config; what each stage feels like is data
 * ({@link dev.apoc.medical.illness.Illnesses#OVERDOSE}).
 */
public final class Overdose {
    public static final int NONE = 0, MILD = 1, MODERATE = 2, SEVERE = 3, LETHAL = 4;
    /** On average how often a severe one makes the player go down, in ticks. */
    private static final int COLLAPSE_EVERY = 6000;

    /** From how much of a mild one on it is near: a strong drug more, or two mild ones. */
    private static final double NEAR = 0.6;

    private Overdose() {}

    /** Whether a load is near too much, or past it: what one who has dressed many wounds sees coming (the medical screen). */
    public static boolean near(float load) {
        return load > 0 && load >= NEAR * MedicalConfig.value(MedicalConfig.LOAD_MILD);
    }

    /** The stage a load is at. */
    public static int stage(float load) {
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_LETHAL)) return LETHAL;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_SEVERE)) return SEVERE;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_MODERATE)) return MODERATE;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_MILD)) return MILD;
        return NONE;
    }

    /** One tick of a player carrying a load: what it does besides its symptoms. */
    static void tick(LivingEntity player, Body body) {
        int stage = stage(body.drugLoad());
        if (stage == LETHAL && MedicalConfig.value(MedicalConfig.OVERDOSE_KILLS)) {
            DamagePipeline.kill(player, Drugs.source(player, Drugs.OVERDOSE));
            return;
        }
        if (stage >= SEVERE && player.getRandom().nextInt(COLLAPSE_EVERY) == 0 && !body.downed() && !body.lethal() && Subsystem.DOWNED.on()) {
            Body settled = Reconciler.settle(player);
            Downed.enter(player, settled, Drugs.source(player, Drugs.OVERDOSE));
            Bodies.apply(player, settled);
        }
    }
}
