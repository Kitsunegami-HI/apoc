package dev.apoc.medical.body;

import javax.annotation.Nullable;

/**
 * The seven body parts and their maxima for a player with the vanilla 20 health (design doc, medical: parts and
 * injuries). Damage is booked in the same points as vanilla damage: an arrow that would take 3 health takes 3 from a
 * part.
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
     * Where damage this part cannot take goes. Limbs and the abdomen pass it to the chest ("overflow to the trunk");
     * what the head or the chest cannot take is lost.
     */
    public @Nullable Part overflow() {
        return this == HEAD || this == CHEST ? null : CHEST;
    }

    public static @Nullable Part byId(String id) {
        for (Part p : ALL) if (p.id.equals(id)) return p;
        return null;
    }
}
