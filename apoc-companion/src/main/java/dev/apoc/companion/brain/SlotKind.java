package dev.apoc.companion.brain;

import java.util.Locale;

/**
 * The places in a formation (the squad AI plan, section 五): who takes which goes by what she is good at and the gun she
 * holds ({@link Formation#fit}).
 */
public enum SlotKind {
    /** The flank that goes first: assault, shotguns and submachine guns. */
    FORWARD,
    /** The flank with the widest field of fire: support, machine guns. */
    WIDE,
    /** Close to the player, in the middle: the medic. */
    CLOSE,
    /** Further back and high where there is height: the marksman. */
    REAR_HIGH,
    /** Behind, watching the way they came: the rest. */
    REAR_GUARD;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether it is one of the flanks. */
    public boolean flank() {
        return this == FORWARD || this == WIDE;
    }
}
