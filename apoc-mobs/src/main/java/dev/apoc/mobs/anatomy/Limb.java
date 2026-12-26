package dev.apoc.mobs.anatomy;

import net.minecraft.util.StringRepresentable;

/** The parts that can come off, booked beside vanilla health. Right and left are the entity's own. */
public enum Limb implements StringRepresentable {
    RIGHT_ARM("right_arm"),
    LEFT_ARM("left_arm"),
    RIGHT_LEG("right_leg"),
    LEFT_LEG("left_leg"),
    /** Without it the body is dead. The core in its forehead is booked by itself ({@link Hit.Where#CORE}). */
    HEAD("head");

    public static final Limb[] ALL = values();
    private final String name;

    Limb(String name) {
        this.name = name;
    }

    public boolean isArm() {
        return this == RIGHT_ARM || this == LEFT_ARM;
    }

    public boolean isLeg() {
        return this == RIGHT_LEG || this == LEFT_LEG;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /** What has become of a limb. */
    public enum State {
        INTACT,
        /** Nothing left of its health, but still on: a leg limps, an arm hits weaker. */
        CRIPPLED,
        /** Off, and lying on the ground ({@link FallenPart}): no arm to claw with, no leg to stand on. */
        SEVERED,
        /** Blown to ash and splinters: gone as if severed, with nothing left to fall. */
        BURST;

        static final State[] ALL = values();

        /** No longer on the body, one way or the other. */
        public boolean gone() {
            return this == SEVERED || this == BURST;
        }
    }
}
