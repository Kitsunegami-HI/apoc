package dev.apoc.medical.drug;

import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.food.FoodData;

/**
 * Too much drug load (design: 医疗 药品与用药, drug load): mild (nausea), moderate (vomiting now and then, shaking hands),
 * severe (the heart falters: the chest is hurt now and then, sight darkens, sometimes the player goes down) and lethal
 * (sudden death by {@link Drugs#OVERDOSE}). The thresholds are server config; what the player sees (swaying, shaking,
 * darkening, a heartbeat before it gets severe) is the client's, from the stage it is sent.
 */
public final class Overdose {
    public static final int NONE = 0, MILD = 1, MODERATE = 2, SEVERE = 3, LETHAL = 4;
    /** On average how often the moderate and severe symptoms strike, in ticks. */
    static final int VOMIT_EVERY = 600, FALTER_EVERY = 400, COLLAPSE_EVERY = 6000;

    private Overdose() {}

    /** The stage a load is at. */
    public static int stage(float load) {
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_LETHAL)) return LETHAL;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_SEVERE)) return SEVERE;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_MODERATE)) return MODERATE;
        if (load >= MedicalConfig.value(MedicalConfig.LOAD_MILD)) return MILD;
        return NONE;
    }

    /** One tick of symptoms for a player carrying a load. */
    static void tick(ServerPlayer player, Body body) {
        int stage = stage(body.drugLoad());
        if (stage == LETHAL && MedicalConfig.value(MedicalConfig.OVERDOSE_KILLS)) {
            DamagePipeline.kill(player, Drugs.source(player, Drugs.OVERDOSE));
            return;
        }
        RandomSource random = player.getRandom();
        if (stage >= MODERATE && random.nextInt(VOMIT_EVERY) == 0) vomit(player);
        if (stage >= SEVERE && random.nextInt(FALTER_EVERY) == 0) falter(player);
        if (stage >= SEVERE && random.nextInt(COLLAPSE_EVERY) == 0 && !body.downed() && !body.lethal() && Subsystem.DOWNED.on()) {
            Body settled = Reconciler.settle(player);
            Downed.enter(player, settled, Drugs.source(player, Drugs.OVERDOSE));
            Bodies.apply(player, settled);
        }
    }

    /** Vomiting: some food lost, the saturation gone, a point off the abdomen. */
    public static void vomit(ServerPlayer player) {
        FoodData food = player.getFoodData();
        food.setFoodLevel(Math.max(0, food.getFoodLevel() - 4));
        food.setSaturation(0);
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), Drugs.source(player, Drugs.OVERDOSE), HitLocation.only(Part.ABDOMEN), 1);
    }

    /** The heart falters: a point and a half off the chest. */
    public static void falter(ServerPlayer player) {
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), Drugs.source(player, Drugs.OVERDOSE), HitLocation.only(Part.CHEST), 1.5f);
    }

    /** What eating gives at this load: half while nauseous or worse. */
    public static float foodShare(float load) {
        return stage(load) >= MILD ? 0.5f : 1;
    }
}
