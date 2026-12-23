package dev.apoc.fx.atmosphere;

/**
 * The mist's arithmetic, as the shader does it ({@code shaders/include/mist.glsl}), here for the tests. Bandits and
 * infected see through haze and mist as if there were none, so a player must see them too: what stands within
 * {@link #CLEAR} blocks is never more than half covered by the two together, and further off by no more than half again
 * for every {@link #CLEAR} blocks. (A haze that is thicker than that by itself, a storm's, leaves no room for mist.)
 */
public final class MistMath {
    public static final float CLEAR = 30;
    /** What of a pool's thickness a block of the way through it is worth. */
    public static final float POOL_DENSITY = 0.023f;

    private MistMath() {}

    /** The most optical depth the mist may have before what is {@code distance} away, behind a haze of the depth {@code haze}. */
    public static double room(double distance, double haze) {
        return Math.max(0, Math.log(2) * Math.max(distance, CLEAR) / CLEAR - haze);
    }

    /** A mist of the depth {@code mist} as it is drawn where there is room for {@code room}: little changes a thin one, and none is over it. */
    public static double drawn(double mist, double room) {
        return room <= 0 ? 0 : room * (1 - Math.exp(-mist / room));
    }
}
