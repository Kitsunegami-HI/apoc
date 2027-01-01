package dev.apoc.companion.squad;

import java.util.Locale;
import javax.annotation.Nullable;

/** What the order wheel offers (design doc: companions, squad AI, the command key). */
public enum WheelEntry {
    // About what the crosshair was on when the wheel opened.
    /** Ground: go there and hold. */
    MOVE_THERE,
    /** An enemy: everyone fires on it first. */
    FOCUS_FIRE,
    /** A door: stack on both sides of it and wait. */
    STACK,
    /** A door: hold the doorway. */
    HOLD_DOOR,
    /** A door: stack, and on the word one opens it and they go in. */
    OPEN_GO,
    /** A door: stack, and on the word one opens it, another throws a flashbang in, and they go in once it has gone off. */
    FLASH_GO,
    /** A door: stack, one sticks a charge on it and they back off; on the word it goes off and they go in. */
    CHARGE_GO,
    /**
     * A door or wall they were ordered to: the word, 进 (stacked: a countdown and in; not yet: in as soon as they are, 就位就执行);
     * a door they were not: stack, open and go as soon as they are in place.
     */
    GO,
    /** A wall: stack on it, one sticks a charge on it and they back off; on the word the hole it blows is the way in. */
    WALL_CHARGE,
    /** Someone down: go and help them up. */
    HELP_UP,
    /** A bed: one goes and lies down in it, awake (the one selected; for the whole squad, who needs surgery most, else the nearest). */
    LIE_DOWN,
    /** One's own companion: select her, or let her go if she is selected. */
    SELECT,
    /** One's own companion: she alone follows. */
    HER_FOLLOW,
    /** One's own companion: she alone holds where she stands. */
    HER_HOLD,
    // Always there.
    FOLLOW,
    /** Each holds where she stands. */
    HOLD_HERE,
    REGROUP,
    /** Toward where the player looks. */
    RETREAT,
    /** A ping the companions take no order from. */
    MARK,
    FREE_FIRE,
    ON_MY_LEAD,
    HOLD_FIRE,
    RESUPPLY,
    DOWNTIME,
    MEAL,
    OFFER_FOOD, SILENT, SEARCH_AREA, SEARCH_FOLLOW, SEARCH_STOP, SEARCH_VALUE,
    PAT, HUG, STROLL, LEAN, END_MOMENT, EAR, TAIL, ANSWER, EAR_OTHER, CHEEK, CUP, NEST, LINGER, LAP, BRUSH, COMB_TAIL, PARADE, COMPLIMENT, TOWEL, GIFT, PILLOW, RUB, CURL, SNUG, DANCE;

    public boolean social() {
        return this == PAT || this == HUG || this == STROLL || this == LEAN || this == END_MOMENT
                || this == EAR || this == EAR_OTHER || this == TAIL || this == ANSWER
                || this == CHEEK || this == CUP || this == NEST || this == LINGER || this == LAP
                || this == BRUSH || this == COMB_TAIL || this == PARADE || this == COMPLIMENT || this == TOWEL || this == GIFT || this == PILLOW || this == RUB || this == CURL || this == SNUG || this == DANCE;
    }

    /** Whether it can be given: all can now (breaching was greyed until phase 2 came). */
    public boolean enabled() {
        return true;
    }

    /** The rule of engagement it sets, if that is what it does. */
    public @Nullable Engagement engagement() {
        return switch (this) {
            case FREE_FIRE -> Engagement.FREE_FIRE;
            case ON_MY_LEAD -> Engagement.ON_MY_LEAD;
            case HOLD_FIRE -> Engagement.HOLD_FIRE;
            case SILENT -> Engagement.SILENT;
            default -> null;
        };
    }

    /** Its name in lang keys: {@code apoc_companion.wheel.<key>} and {@code apoc_companion.wheel.<key>.desc}. */
    public String key() {
        return this == EAR_OTHER ? "ear" : name().toLowerCase(Locale.ROOT);
    }
}
