package dev.apoc.companion.squad;

import java.util.Locale;
import javax.annotation.Nullable;

/**
 * What a ping landed on, as the squad reads it (design doc: companions, squad AI, the command key). Its kind decides the
 * mark's look, what the pinger's companions do by default, and what the order wheel offers.
 */
public enum PingKind {
    /** Hostile to the one who pinged: focus fire on it. */
    ENEMY,
    /** Someone down: go and help them up. */
    DOWNED,
    /** One of the pinger's own companions: she is selected, and the next orders are for her alone. */
    MINE,
    /** Another player, or someone else's companion: a mark, nothing more. */
    FRIEND,
    /** An item on the ground: a mark, nothing more. */
    ITEM,
    /** A door, trapdoor or fence gate: stack on both sides of it. */
    DOOR,
    /** A bed, a surgery bed or an ordinary one: one goes and lies down in it (the lead, 2026-12-19). */
    BED,
    /** Any other block, or a thing that is none of the above: go there and hold. */
    GROUND,
    /** Nothing (the sky): follow. */
    NOTHING,
    /** A landed ark supply pod. */
    SUPPLY;

    /**
     * What a ping on it orders: null for none (a mark only; pinging one's own companion selects her, which is not an
     * order).
     */
    public @Nullable OrderKind defaultOrder() {
        return switch (this) {
            case SUPPLY -> OrderKind.RESUPPLY;
            case GROUND -> OrderKind.MOVE_TO;
            case ENEMY -> OrderKind.FOCUS_FIRE;
            case DOOR -> OrderKind.STACK;
            case DOWNED -> OrderKind.HELP_UP;
            case BED -> OrderKind.LIE_DOWN;
            case NOTHING -> OrderKind.FOLLOW;
            case MINE, FRIEND, ITEM -> null;
        };
    }

    /**
     * What it is: an item is an item; an enemy is an enemy even when down, and a companion of the pinger's who is down is
     * someone to help up before she is someone to select.
     */
    public static PingKind of(Seen seen) {
        return switch (seen.what()) {
            case NOTHING -> NOTHING;
            case BLOCK -> seen.door() ? DOOR : seen.bed() ? BED : GROUND;
            case ENTITY -> seen.item() ? ITEM
                    : seen.hostile() ? ENEMY
                    : seen.downed() ? DOWNED
                    : seen.mine() ? MINE
                    : seen.friend() ? FRIEND
                    : GROUND;
        };
    }

    /** Its name in lang keys: {@code apoc_companion.ping.<key>}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
