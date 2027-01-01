package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.PingKind;

/** The squad marks' colours (ARGB): enemy red, ground cyan, door amber, item gold, the downed a red heartbeat on white, a bed mint. */
final class Palette {
    static final int ENEMY = 0xFFFF4B4B, DOWNED = 0xFFFF3030, MINE = 0xFF8FD8FF, FRIEND = 0xFF5CE08A, ITEM = 0xFFFFD040, DOOR = 0xFFFFA62B,
            GROUND = 0xFF2EE6FF, NOTHING = 0xFFE0E0E0, BED = 0xFF7FF0C8;
    /** The selection's brackets. */
    static final int SELECTED = 0xFF8FD8FF;
    static final int TEXT = 0xFFF2F2F2, DIM = 0xFFA8A8A8, SHADE = 0xC0000000;

    private Palette() {}

    static int of(PingKind kind) {
        return switch (kind) {
            case ENEMY -> ENEMY;
            case DOWNED -> DOWNED;
            case MINE -> MINE;
            case FRIEND -> FRIEND;
            case ITEM -> ITEM;
            case SUPPLY -> 0xFF6BE6B5;
            case DOOR -> DOOR;
            case BED -> BED;
            case GROUND -> GROUND;
            case NOTHING -> NOTHING;
        };
    }

    static int of(Engagement engagement) {
        return switch (engagement) {
            case FREE_FIRE -> 0xFFFF6A4B;
            case ON_MY_LEAD -> 0xFFFFD040;
            case HOLD_FIRE -> 0xFF7FB2FF;
            case SILENT -> 0xFF83DACA;
        };
    }
}
