package dev.apoc.companion.squad;

import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The order wheel's layout: {@link #SLOTS} sectors clockwise from the top, each in the same place every time, so a hand
 * learns them. The top five are about what the crosshair was on (the main one at the top, then right and left of it,
 * then on out); then down the right the orders, retreat at the bottom; up the left the rules of engagement. A sector
 * with nothing for that target is left empty.
 *
 * <pre>
 *                     [0] main
 *          [12] third          [1] second
 *     [11] fifth                    [2] fourth
 *   [10] free fire                   [3] follow
 *   [9] on my lead                   [4] hold here
 *    [8] hold fire                  [5] regroup
 *          [7] mark only    [6] retreat
 * </pre>
 *
 * A door offers stacking (or, once he has ordered them to it, the word to go in), the three ways in and holding it; a
 * wall (a block's side) offers blowing a way in through it, or the word once ordered; a bed, lying down in it (one of
 * them) and going there to hold.
 */
public final class Wheel {
    public static final int SLOTS = 13;
    /** Hold the sneak key after opening the wheel to access field orders. */
    public static WheelEntry[] field(PingKind kind) {
        var result = slots(kind);
        result[MAIN] = kind == PingKind.GROUND ? WheelEntry.SEARCH_AREA : null;
        result[SECOND] = WheelEntry.SEARCH_FOLLOW;
        result[THIRD] = WheelEntry.SEARCH_STOP;
        result[FOURTH] = WheelEntry.SEARCH_VALUE;
        result[FIFTH] = WheelEntry.SILENT;
        return result;
    }

    public static WheelEntry[] company() {
        WheelEntry[] page = new WheelEntry[SLOTS];
        page[MAIN] = WheelEntry.LINGER;
        page[SECOND] = WheelEntry.LAP;
        page[THIRD] = WheelEntry.BRUSH;
        page[FOURTH] = WheelEntry.COMB_TAIL;
        page[FIFTH] = WheelEntry.END_MOMENT;
        page[4] = WheelEntry.PARADE;
        page[5] = WheelEntry.TOWEL;
        page[8] = WheelEntry.GIFT;
        page[3] = WheelEntry.PILLOW;
        page[6] = WheelEntry.RUB;
        page[10] = WheelEntry.CURL;
        page[7] = WheelEntry.ANSWER;
        page[9] = WheelEntry.COMPLIMENT;
        return page;
    }

    public static WheelEntry[] social() {
        var result = slots(PingKind.MINE);
        result[MAIN] = WheelEntry.HUG;
        result[SECOND] = WheelEntry.PAT;
        result[THIRD] = WheelEntry.STROLL;
        result[FOURTH] = WheelEntry.LEAN;
        result[FIFTH] = WheelEntry.END_MOMENT;
        result[3] = WheelEntry.EAR;
        result[10] = WheelEntry.TAIL;
        result[7] = WheelEntry.ANSWER;
        result[4] = WheelEntry.CHEEK;
        result[5] = WheelEntry.CUP;
        result[9] = WheelEntry.NEST;
        result[8] = WheelEntry.DANCE;
        return result;
    }

    /** The five sectors about the target. */
    public static final int MAIN = 0, SECOND = 1, THIRD = 12, FOURTH = 2, FIFTH = 11;
    private static final List<Integer> CONTEXT = List.of(MAIN, SECOND, THIRD, FOURTH, FIFTH);

    private Wheel() {}

    /**
     * What each sector offers for a target of {@code kind}; null where nothing is. A new array each call.
     *
     * @param wall    the target is the side of a block, so it may be blown through (a ground target only)
     * @param ordered the player's own order stands on this door or wall: the main sector is the word to go in
     */
    public static @Nullable WheelEntry[] slots(PingKind kind, boolean wall, boolean ordered) {
        WheelEntry[] s = new WheelEntry[SLOTS];
        s[3] = WheelEntry.FOLLOW;
        s[4] = WheelEntry.HOLD_HERE;
        s[5] = WheelEntry.REGROUP;
        s[6] = WheelEntry.RETREAT;
        // Nothing to mark in the sky.
        s[7] = kind == PingKind.NOTHING ? null : WheelEntry.MARK;
        s[8] = WheelEntry.HOLD_FIRE;
        s[9] = WheelEntry.ON_MY_LEAD;
        s[10] = WheelEntry.FREE_FIRE;
        switch (kind) {
            case GROUND -> {
                s[MAIN] = WheelEntry.MOVE_THERE;
                s[THIRD] = WheelEntry.MEAL;
                s[FIFTH] = WheelEntry.DOWNTIME;
                if (wall) s[SECOND] = ordered ? WheelEntry.GO : WheelEntry.WALL_CHARGE;
            }
            case SUPPLY -> s[MAIN] = WheelEntry.RESUPPLY;
            case ENEMY -> s[MAIN] = WheelEntry.FOCUS_FIRE;
            case DOOR -> {
                s[MAIN] = ordered ? WheelEntry.GO : WheelEntry.STACK;
                s[SECOND] = WheelEntry.FLASH_GO;
                s[THIRD] = WheelEntry.OPEN_GO;
                s[FOURTH] = WheelEntry.CHARGE_GO;
                s[FIFTH] = WheelEntry.HOLD_DOOR;
            }
            case DOWNED -> s[MAIN] = WheelEntry.HELP_UP;
            case BED -> {
                s[MAIN] = WheelEntry.LIE_DOWN;
                s[SECOND] = WheelEntry.MOVE_THERE;
            }
            case MINE -> {
                s[MAIN] = WheelEntry.SELECT;
                s[SECOND] = WheelEntry.HER_FOLLOW;
                s[THIRD] = WheelEntry.HER_HOLD;
                s[FOURTH] = WheelEntry.OFFER_FOOD;
                s[FIFTH] = WheelEntry.DOWNTIME;
            }
            case NOTHING -> {
                s[MAIN] = WheelEntry.DOWNTIME;
                s[THIRD] = WheelEntry.MEAL;
            }
            case FRIEND, ITEM -> {}
        }
        return s;
    }

    /** What each sector offers for a target of {@code kind}, not a wall, not ordered to. */
    public static @Nullable WheelEntry[] slots(PingKind kind) {
        return slots(kind, false, false);
    }

    /**
     * Whether the wheel may offer {@code entry}, and it can be given, for a target of {@code kind}, whatever the client
     * made of the rest (the server sees for itself whether it is a wall, and what was ordered).
     */
    public static boolean offers(PingKind kind, WheelEntry entry) {
        if (entry.social()) return kind == PingKind.MINE;
        if (entry == WheelEntry.SEARCH_AREA) return kind == PingKind.GROUND;
        if (entry == WheelEntry.SILENT || entry == WheelEntry.SEARCH_FOLLOW
                || entry == WheelEntry.SEARCH_STOP || entry == WheelEntry.SEARCH_VALUE) return true;
        if (!entry.enabled()) return false;
        for (boolean wall : new boolean[] {false, true}) {
            for (boolean ordered : new boolean[] {false, true}) {
                if (Arrays.asList(slots(kind, wall, ordered)).contains(entry)) return true;
            }
        }
        return false;
    }

    /** Whether {@code slot} is one of those about the target. */
    public static boolean context(int slot) {
        return CONTEXT.contains(slot);
    }

    /**
     * The sector a pointer at ({@code x}, {@code y}) from the wheel's middle is over (x to the right, y down); -1 inside
     * {@code dead}, the middle, where letting go gives nothing.
     */
    public static int slotAt(double x, double y, double dead) {
        if (x * x + y * y < dead * dead) return -1;
        // Clockwise from the top, in turns; shifted half a sector so that the top one is centred on 0.
        double turn = Math.atan2(x, -y) / (2 * Math.PI) + 1 + 0.5 / SLOTS;
        return (int) Math.floor((turn - Math.floor(turn)) * SLOTS) % SLOTS;
    }

    /** The middle of a sector, in radians clockwise from the top. */
    public static double angleOf(int slot) {
        return slot * 2 * Math.PI / SLOTS;
    }
}
