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
    /** A door: open and enter, flash or charge breach. Phase 2: shown, not yet given. */
    BREACH,
    /** Someone down: go and help them up. */
    HELP_UP,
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
    HOLD_FIRE;

    /** Whether it can be given yet: breaching comes in phase 2. */
    public boolean enabled() {
        return this != BREACH;
    }

    /** The rule of engagement it sets, if that is what it does. */
    public @Nullable Engagement engagement() {
        return switch (this) {
            case FREE_FIRE -> Engagement.FREE_FIRE;
            case ON_MY_LEAD -> Engagement.ON_MY_LEAD;
            case HOLD_FIRE -> Engagement.HOLD_FIRE;
            default -> null;
        };
    }

    /** Its name in lang keys: {@code apoc_companion.wheel.<key>} and {@code apoc_companion.wheel.<key>.desc}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
