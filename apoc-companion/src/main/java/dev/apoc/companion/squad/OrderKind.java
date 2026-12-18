package dev.apoc.companion.squad;

import java.util.Locale;

/**
 * What a player orders his companions to do (design doc: companions, squad AI). Each order fills one of three slots, so
 * an order of one slot leaves the other two standing: marking an enemy to focus fire on does not end a hold, and going to
 * help someone up does not end the focus.
 */
public enum OrderKind {
    /** Follow in formation: the default. */
    FOLLOW(Slot.STANDING),
    /** Hold: where the target is, or each where she stands when there is none. */
    HOLD(Slot.STANDING),
    /** Go to the target and hold there. */
    MOVE_TO(Slot.STANDING),
    /** Back to the player at once, the formation tight. */
    REGROUP(Slot.STANDING),
    /** Fall back toward the target (where the player looked), covering each other. */
    RETREAT(Slot.STANDING),
    /** Line up on both sides of the door that is the target and wait for the word. */
    STACK(Slot.STANDING),
    /** Hold the doorway that is the target. */
    HOLD_DOOR(Slot.STANDING),
    /** Everyone fires on the target first. */
    FOCUS_FIRE(Slot.FOCUS),
    /** Someone goes to help the target up. */
    HELP_UP(Slot.HELP);

    /** What an order is about: where to be, whom to shoot first, whom to help up. */
    public enum Slot {
        STANDING, FOCUS, HELP
    }

    private final Slot slot;

    OrderKind(Slot slot) {
        this.slot = slot;
    }

    public Slot slot() {
        return slot;
    }

    /** Its name in lang keys: {@code apoc_companion.order.<key>}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
