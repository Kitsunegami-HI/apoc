package dev.apoc.companion.client.hub;

import net.minecraft.util.Mth;

/**
 * Which way someone is from the player, for the integrated screen: a point of the compass and an arrow as he faces now,
 * and whether they are near enough to be "with you". Plain arithmetic, so it is unit-tested.
 */
public final class Bearing {
    /** Nearer than this (blocks), she is with you. */
    public static final double WITH_YOU = 16;
    /** Arrows for the eight ways round the player: ahead, ahead and right, right, ... ahead and left. */
    static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private Bearing() {}

    /** The point of the compass toward (dx, dz): 0 north (-Z), 1 north-east, 2 east (+X), ... 7 north-west. */
    public static int compass(double dx, double dz) {
        return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8);
    }

    /**
     * The way toward (dx, dz) for one facing {@code yaw} (Minecraft's: 0 south, 90 west, 180 north): 0 ahead, 2 to the
     * right, 4 behind, 6 to the left, odd ones between.
     */
    public static int relative(double dx, double dz, float yaw) {
        double toward = Math.toDegrees(Math.atan2(-dx, dz));
        return Math.floorMod((int) Math.round(Mth.wrapDegrees(toward - yaw) / 45.0), 8);
    }

    public static String arrow(double dx, double dz, float yaw) {
        return ARROWS[relative(dx, dz, yaw)];
    }
}
