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
    /** Line up on both sides of the door that is the target and wait for the word; on it, open the door and go in. */
    STACK(Slot.STANDING),
    /** Stack on the door, and on the word one opens it and they go in, in order (the squad AI plan, 七: 开门进入). */
    OPEN_GO(Slot.STANDING),
    /** Stack on the door, and on the word one opens it, another throws a flashbang in, and once it has gone off they go in. */
    FLASH_GO(Slot.STANDING),
    /** Stack on the door, one sticks a charge on it and they back off; on the word it goes off and they go in. */
    CHARGE_GO(Slot.STANDING),
    /** As a charge on a door, on the wall that is the target: the hole it blows is the way in. */
    WALL_CHARGE(Slot.STANDING),
    /** Hold the doorway that is the target. */
    HOLD_DOOR(Slot.STANDING),
    /** Everyone fires on the target first. */
    FOCUS_FIRE(Slot.FOCUS),
    /** Someone goes to help the target up. */
    HELP_UP(Slot.HELP),
    /**
     * One companion goes to the bed that is the target (a surgery bed or an ordinary one) and lies down in it, awake: kept
     * until she lies there (then it is done), or another order reaches her (the lead, 2026-12-19).
     */
    LIE_DOWN(Slot.BED),
    /**
     * The word to go in (进), on a door or wall they are stacked on: kept in no slot, it moves on the breach under way
     * ({@link SquadEvent.Word}).
     */
    GO(Slot.WORD),
    /** Dispatch one collection trip, leaving the standing order in place. */
    RESUPPLY(Slot.WORD),
    /** A temporary invitation, leaving the standing order and engagement unchanged. */
    MEAL(Slot.WORD);

    /**
     * What an order is about: where to be, whom to shoot first, whom to help up, which bed to lie down in; or a word that is
     * no standing order.
     */
    public enum Slot {
        STANDING, FOCUS, HELP, WORD, BED
    }

    private final Slot slot;

    OrderKind(Slot slot) {
        this.slot = slot;
    }

    public Slot slot() {
        return slot;
    }

    public boolean explosive() {
        return this == FLASH_GO || this == CHARGE_GO || this == WALL_CHARGE;
    }

    /** Whether it is a way in through a door or wall: they stack on it and wait for the word ({@link #STACK} too). */
    public boolean breach() {
        return this == STACK || this == OPEN_GO || this == FLASH_GO || this == CHARGE_GO || this == WALL_CHARGE;
    }

    /** Its name in lang keys: {@code apoc_companion.order.<key>}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
