package dev.apoc.fx.atmosphere;

/**
 * The mist's arithmetic, as the shader does it ({@code shaders/include/mist.glsl}), here for the tests. Bandits and
 * infected see through haze and mist as if there were none, so a player must see them too: nothing within {@link #CLEAR}
 * blocks is more than half covered by the two together, and what stands up from the ground less. Further off the ground
 * goes quickly, who stands on it slowly; what is higher than a man, a crown or a roof, goes as the ground under it does, or it
 * would stand cut out of the white. Looking up less is gone than looking down: the white floor of a valley is seen from
 * above, and the hill over one who stands in it is not to be whiter than the sky. There the ground itself lies at every
 * height over the map's, which is coarse, so that a man's share would draw dark lines along it: none is made. (A haze that is thicker than that by itself, a storm's, leaves no room for mist.)
 */
public final class MistMath {
    public static final float CLEAR = 30;
    /** The most haze and mist, as an optical depth, before the ground within {@link #CLEAR} blocks (half covered), and how much more for every block further. */
    public static final float GROUND = 0.67f, FURTHER = 0.09f;
    /** How much more for every block further along a line of sight that rises by {@link #RISES} a block or more. */
    public static final float RISING = 0.03f, RISES = 0.2f;
    /** The same before what is a block and a half over the ground (a third), as much again for every {@link #CLEAR} blocks; and the heights between which that goes over into the ground's. */
    public static final float STANDS = 0.44f, MAN = 2.5f, OVER = 4.5f;
    /** The density of a pool, per block: from a height one looks on a white floor. Within it {@link #room} keeps it thin. */
    public static final float POOL_DENSITY = 0.055f;

    private MistMath() {}

    /**
     * The most optical depth the mist may have before what is {@code distance} away and {@code height} over the ground, behind
     * a haze of the depth {@code haze}, along a line of sight that rises by {@code rise} a block.
     */
    public static double room(double distance, double height, double rise, double haze) {
        double rises = smooth(rise / RISES), further = FURTHER + (RISING - FURTHER) * rises;
        double ground = GROUND + further * Math.max(distance - CLEAR, 0), stands = STANDS * Math.max(distance, CLEAR) / CLEAR;
        double man = Math.clamp(height - 0.5, 0, 1) * (1 - smooth((height - MAN) / (OVER - MAN))) * (1 - rises);
        return Math.max(0, ground + (stands - ground) * man - haze);
    }

    private static double smooth(double t) {
        double c = Math.clamp(t, 0, 1);
        return c * c * (3 - 2 * c);
    }

    /** A mist of the depth {@code mist} as it is drawn where there is room for {@code room}: little changes a thin one, and none is over it. */
    public static double drawn(double mist, double room) {
        return room <= 0 ? 0 : room * (1 - Math.exp(-mist / room));
    }
}
