package dev.apoc.fx.atmosphere;

/**
 * The mist's arithmetic, as the shader does it ({@code shaders/include/mist.glsl}), here for the tests. Bandits and
 * infected see through haze and mist as if there were none, so a player must see them too: nothing within {@link #CLEAR}
 * blocks is more than half covered by the two together, and what stands up from the ground less. Further off the ground
 * goes quickly, who stands on it slowly. (A haze that is thicker than that by itself, a storm's, leaves no room for mist.)
 */
public final class MistMath {
    public static final float CLEAR = 30;
    /** The most haze and mist, as an optical depth, before the ground within {@link #CLEAR} blocks (half covered), and how much more for every block further. */
    public static final float GROUND = 0.693f, FURTHER = 0.09f;
    /** The same before what is a block and a half and more over the ground (a third), as much again for every {@link #CLEAR} blocks. */
    public static final float STANDS = 0.44f;
    /** The density of a pool, per block: from a height one looks on a white floor. Within it {@link #room} keeps it thin. */
    public static final float POOL_DENSITY = 0.055f;

    private MistMath() {}

    /** The most optical depth the mist may have before what is {@code distance} away and {@code height} over the ground, behind a haze of the depth {@code haze}. */
    public static double room(double distance, double height, double haze) {
        double ground = GROUND + FURTHER * Math.max(distance - CLEAR, 0), stands = STANDS * Math.max(distance, CLEAR) / CLEAR;
        return Math.max(0, ground + (stands - ground) * Math.clamp(height - 0.5, 0, 1) - haze);
    }

    /** A mist of the depth {@code mist} as it is drawn where there is room for {@code room}: little changes a thin one, and none is over it. */
    public static double drawn(double mist, double room) {
        return room <= 0 ? 0 : room * (1 - Math.exp(-mist / room));
    }
}
