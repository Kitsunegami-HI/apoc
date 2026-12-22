package dev.apoc.raid.nest;

/**
 * The server's settings for nests ({@code [nests]} in raid's config).
 *
 * @param enabled      whether nest markers bring any
 * @param step         how loud standing on veins is, once a second (blocks it carries); 0 is not heard
 * @param amplify      how many times as loud whatever someone standing on veins does is
 * @param tear         how loud tearing veins is
 * @param waveCooldown the least time between a nest's waves, in seconds
 */
public record NestSettings(boolean enabled, double step, double amplify, double tear, int waveCooldown) {
    public static final NestSettings DEFAULT = new NestSettings(true, 10, 1.5, 64, 45);
}
