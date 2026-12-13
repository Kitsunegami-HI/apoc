package dev.apoc.medical.body;

import dev.apoc.lib.body.BodyPart;
import javax.annotation.Nullable;

/**
 * The seven body parts and their maxima for a player with the vanilla 20 health (design doc, medical: parts and
 * injuries). Damage is booked in the same points as vanilla damage: an arrow that would take 3 health takes 3 from a
 * part (kept for M0; to be tuned in M1 play).
 */
public enum Part {
    HEAD("head", 7),
    CHEST("chest", 14),
    ABDOMEN("abdomen", 12),
    LEFT_ARM("left_arm", 9),
    RIGHT_ARM("right_arm", 9),
    LEFT_LEG("left_leg", 10),
    RIGHT_LEG("right_leg", 10);

    public static final Part[] ALL = values();
    public static final int COUNT = ALL.length;
    /** The sum of the maxima: 71. */
    public static final float BASE_TOTAL;

    static {
        float total = 0;
        for (Part p : ALL) total += p.baseMax;
        BASE_TOTAL = total;
    }

    private final String id;
    private final float baseMax;

    Part(String id, float baseMax) {
        this.id = id;
        this.baseMax = baseMax;
    }

    /** As it appears in saved data and translation keys. */
    public String id() {
        return id;
    }

    /** The maximum at the vanilla 20 health. */
    public float baseMax() {
        return baseMax;
    }

    /**
     * Arms and legs. Once one is empty, what it cannot take (now and from later hits) goes on to the abdomen and the
     * chest, scaled by the limb overflow ratio; what the abdomen cannot take goes on to the chest, scaled up by the
     * abdomen overflow ratio; what the head or the chest cannot take is lost.
     */
    public boolean limb() {
        return this == LEFT_ARM || this == RIGHT_ARM || this == LEFT_LEG || this == RIGHT_LEG;
    }

    /** The same part as lib's, which lists them in the same order. */
    public static Part of(BodyPart part) {
        return ALL[part.ordinal()];
    }

    public BodyPart body() {
        return BodyPart.values()[ordinal()];
    }

    public static @Nullable Part byId(String id) {
        for (Part p : ALL) if (p.id.equals(id)) return p;
        return null;
    }
}
