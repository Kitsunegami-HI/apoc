package dev.apoc.companion.squad;

import java.util.Arrays;
import javax.annotation.Nullable;

/**
 * The order wheel's layout: {@link #SLOTS} sectors clockwise from the top, each in the same place every time, so a hand
 * learns them. The top three are about what the crosshair was on (the main one at the top); then down the right the
 * orders, retreat at the bottom; up the left the rules of engagement. A sector with nothing for that target is left
 * empty.
 *
 * <pre>
 *                 [0] main
 *     [10] third            [1] second
 *   [9] free fire               [2] follow
 *  [8] on my lead                [3] hold here
 *   [7] hold fire               [4] regroup
 *        [6] mark only    [5] retreat
 * </pre>
 */
public final class Wheel {
    public static final int SLOTS = 11;
    /** The three sectors about the target. */
    public static final int MAIN = 0, SECOND = 1, THIRD = 10;

    private Wheel() {}

    /** What each sector offers for a target of {@code kind}; null where nothing is. A new array each call. */
    public static @Nullable WheelEntry[] slots(PingKind kind) {
        WheelEntry[] s = new WheelEntry[SLOTS];
        s[2] = WheelEntry.FOLLOW;
        s[3] = WheelEntry.HOLD_HERE;
        s[4] = WheelEntry.REGROUP;
        s[5] = WheelEntry.RETREAT;
        // Nothing to mark in the sky.
        s[6] = kind == PingKind.NOTHING ? null : WheelEntry.MARK;
        s[7] = WheelEntry.HOLD_FIRE;
        s[8] = WheelEntry.ON_MY_LEAD;
        s[9] = WheelEntry.FREE_FIRE;
        switch (kind) {
            case GROUND -> s[MAIN] = WheelEntry.MOVE_THERE;
            case ENEMY -> s[MAIN] = WheelEntry.FOCUS_FIRE;
            case DOOR -> {
                s[MAIN] = WheelEntry.STACK;
                s[SECOND] = WheelEntry.HOLD_DOOR;
                s[THIRD] = WheelEntry.BREACH;
            }
            case DOWNED -> s[MAIN] = WheelEntry.HELP_UP;
            case MINE -> {
                s[MAIN] = WheelEntry.SELECT;
                s[SECOND] = WheelEntry.HER_FOLLOW;
                s[THIRD] = WheelEntry.HER_HOLD;
            }
            case FRIEND, ITEM, NOTHING -> {}
        }
        return s;
    }

    /** Whether the wheel offers {@code entry}, and it can be given, for a target of {@code kind}. */
    public static boolean offers(PingKind kind, WheelEntry entry) {
        return entry.enabled() && Arrays.asList(slots(kind)).contains(entry);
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
