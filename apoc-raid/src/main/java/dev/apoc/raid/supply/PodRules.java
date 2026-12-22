package dev.apoc.raid.supply;

/**
 * The numbers of the ark's supply pods (design doc: apoc-raid, supply drops), from {@code [supply.ark]} in the server
 * config; tests pass their own. What is in one is data ({@link SupplyKit}).
 *
 * @param delaySeconds  how long after its flare was fired a pod is down
 * @param radius        how far from where the flare was fired it comes down
 * @param flareLoudness how loud the flare is
 * @param loudness      how loud a pod is as it lands: less than a survivors' crate
 * @param fallHeight    how high over the ground it is first seen
 * @param fallSpeed     how fast it comes down, in blocks a second; over the last blocks, braking, a third of it
 * @param smokeHeight   how high the white smoke over it stands
 * @param smokeMinutes  how long, in minutes of game time, if nobody opens it
 * @param spread        how much more or less there is of each thing in it, at most, as a share of it
 */
public record PodRules(double delaySeconds, int radius, double flareLoudness, double loudness, int fallHeight, double fallSpeed,
                       int smokeHeight, double smokeMinutes, double spread) {
    public static final PodRules DEFAULT = new PodRules(40, 12, 48, 48, 120, 24, 40, 5, 0.2);

    /** How high over the ground it brakes, and to what share of its speed. */
    static final int BRAKE = 16;
    static final double BRAKED = 1 / 3.0;

    /** How long it is in the air, in ticks. */
    public long fallTicks() {
        double slow = Math.min(BRAKE, fallHeight);
        return Math.round(20 * ((fallHeight - slow) / fallSpeed + slow / (fallSpeed * BRAKED)));
    }

    /** How long from the flare until it is first seen, in ticks. */
    public long inboundTicks() {
        return Math.max(0, Math.round(20 * delaySeconds) - fallTicks());
    }

    long smokeTicks() {
        return SupplyRules.ticks(smokeMinutes);
    }
}
