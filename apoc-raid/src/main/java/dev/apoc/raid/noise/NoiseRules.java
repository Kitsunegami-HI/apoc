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
 * @param gunshot             a gun of a gun mod's fired by the players' side (heard once a second)
 * @param silencedGunshot     the same with a silencer on
 * @param music               an instrument played by a player (heard every two seconds) or by itself (every five)
 */
public record NoiseRules(double sprint, int sprintIntervalTicks, double blockBreak, double explosion, double flare, double gunshot,
                         double silencedGunshot, double music) {
    public static final NoiseRules DEFAULT = new NoiseRules(8, 20, 12, 96, 96, 64, 16, 32);
}
