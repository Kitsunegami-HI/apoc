package dev.apoc.raid.supply;

/**
 * The supply drops' numbers (design doc: apoc-raid, supply drops), from {@code [supply]} in the server config; tests pass
 * their own. Minutes are of the world's active time.
 *
 * @param scheduled     whether survivors' supplies come by themselves; flares and commands bring them all the same
 * @param roundMinutes  how long a round is while the surge is off; with it on, one ends as a surge does
 * @param firstFrom     the first of a round's two rolls comes this long into it at the earliest...
 * @param firstTo       ...and at the latest
 * @param secondFrom    the same for the second
 * @param secondTo      the same for the second
 * @param chance        the chance of a drop in each roll...
 * @param chanceSpread  ...give or take up to this much, drawn anew for each
 * @param siteRadius    how far from the ark's anchorage they come down, along x and along z
 * @param flareRadius   how far from where a survivors' flare was fired its drop comes down
 * @param flareLoudness how loud that flare is
 * @param loudness      how loud a crate is as it lands
 * @param waveSize      the horde it asks apoc-mobs for; without one, the director looks around whoever is there
 * @param planeSpeed    how fast the plane flies, in blocks a second
 * @param fallHeight    how high over the ground the crate's parachute opens
 * @param fallSpeed     how fast it comes down, in blocks a second
 * @param aloneRange    a crate is alone while no player is this near...
 * @param guardMinutes  ...and, never opened, has a squad of bandits by it after being alone this long...
 * @param emptyMinutes  ...and is emptied by them after this long
 * @param taken         how many of the dearest things in it the squad's leader has then
 * @param jackpot       the chance of a mythic item in a crate
 * @param smokeHeight   how high the red smoke over it stands
 */
public record SupplyRules(boolean scheduled, double roundMinutes, double firstFrom, double firstTo, double secondFrom, double secondTo,
                          double chance, double chanceSpread, int siteRadius, int flareRadius, double flareLoudness, double loudness,
                          int waveSize, double planeSpeed, int fallHeight, double fallSpeed, int aloneRange, double guardMinutes,
                          double emptyMinutes, int taken, double jackpot, int smokeHeight) {
    public static final SupplyRules DEFAULT = new SupplyRules(true, 130, 10, 25, 50, 70, 0.4, 0.1, 256, 48, 48, 96, 12, 70, 120, 6, 64, 5, 10, 3,
            0.015, 90);

    static final int TICKS_PER_MINUTE = 20 * 60;

    static long ticks(double minutes) {
        return Math.round(minutes * TICKS_PER_MINUTE);
    }
}
