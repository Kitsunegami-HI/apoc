package dev.apoc.mobs.anatomy;

import net.minecraft.util.StringRepresentable;

/** The four limbs, booked beside vanilla health. Right and left are the entity's own. */
public enum Limb implements StringRepresentable {
    RIGHT_ARM("right_arm"),
    LEFT_ARM("left_arm"),
    RIGHT_LEG("right_leg"),
    LEFT_LEG("left_leg");

    public static final Limb[] ALL = values();
    private final String name;

    Limb(String name) {
        this.name = name;
    }

    public boolean isArm() {
        return this == RIGHT_ARM || this == LEFT_ARM;
    }

    public boolean isLeg() {
        return !isArm();
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** What has become of a limb. */
    public enum State {
        INTACT,
        /** Broken by a blow that does not cut: a leg limps, an arm hits weaker. */
        CRIPPLED,
        /** Cut off: no arm to claw with, no leg to stand on. */
        SEVERED;

        static final State[] ALL = values();
    }
}
