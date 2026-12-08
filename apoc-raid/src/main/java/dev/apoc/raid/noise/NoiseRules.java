package dev.apoc.raid.noise;

/**
 * How loud raid's own noises are, in blocks they carry (design doc: noise and looting); 0 turns one off. The running
 * server reads them from the config ({@code RaidConfig.noise()}).
 *
 * @param sprint              a sprinting player, every {@code sprintIntervalTicks} while they sprint
 * @param sprintIntervalTicks how often a sprinting player is heard
 * @param blockBreak          a block broken by a player
 * @param explosion           an explosion set off by the players' side
 * @param flare               a firework rocket (a flare) sent up by the players' side; not one boosting a glide
 */
public record NoiseRules(double sprint, int sprintIntervalTicks, double blockBreak, double explosion, double flare) {
    public static final NoiseRules DEFAULT = new NoiseRules(8, 20, 12, 96, 96);
}
