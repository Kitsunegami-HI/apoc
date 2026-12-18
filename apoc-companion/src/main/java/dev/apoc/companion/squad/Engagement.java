package dev.apoc.companion.squad;

import java.util.Locale;

/** The rule of engagement a player's companions keep, one at a time (design doc: companions, squad AI). */
public enum Engagement {
    /** Fire at what they see. */
    FREE_FIRE,
    /** The default: they do not fire first; when the player fires, they are spotted or shot at, they do, at his target first. */
    ON_MY_LEAD,
    /** Sneak, and fire only to save their lives. */
    HOLD_FIRE;

    public static final Engagement DEFAULT = ON_MY_LEAD;

    /** Its name in lang keys: {@code apoc_companion.engagement.<key>}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
