package dev.apoc.medical.injury;

import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.drug.Drugs;
import javax.annotation.Nullable;

/**
 * How badly a part bleeds openly, for what comes in by the wound and what smells it (decisions 43 and 44): a bleed not
 * treated, and not held back by anything on the part (a tourniquet).
 */
public enum Bleeding {
    NONE, LIGHT, HEAVY, HEMORRHAGE;

    public static Bleeding on(Body body, Part part) {
        if (!Subsystem.BLEEDING.on()) return NONE;
        if (open(body.wound(part, Injuries.HEMORRHAGE)) && Drugs.wholeBleedFactor(body) > 0) return HEMORRHAGE;
        boolean heavy = open(body.wound(part, Injuries.HEAVY_BLEED));
        if (!heavy && !open(body.wound(part, Injuries.LIGHT_BLEED)) || Drugs.bleedFactor(body, part) <= 0) return NONE;
        return heavy ? HEAVY : LIGHT;
    }

    /** The worst of any part. */
    public static Bleeding worst(Body body) {
        Bleeding worst = NONE;
        for (Part part : Part.ALL) {
            Bleeding here = on(body, part);
            if (here.compareTo(worst) > 0) worst = here;
        }
        return worst;
    }

    private static boolean open(@Nullable Wound wound) {
        return wound != null && !wound.treated();
    }
}
