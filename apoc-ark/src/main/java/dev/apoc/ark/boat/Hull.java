package dev.apoc.ark.boat;

/** What she can take and what it costs her to go on. Points for the hull, ticks of idling for the fuel. */
final class Hull {
    static final float WHOLE = 200;
    /** What is left of one somebody finds at a pier. */
    static final float FOUND = 11;

    private Hull() {}

    static int percent(double left, double full) {
        return (int) Math.ceil(100 * left / full);
    }

    static double pace(float points) {
        return points > WHOLE * 2 / 3 ? 1 : points > WHOLE / 3 ? 0.8 : 0.5;
    }

    /** From the nearest part of her, even when her middle is out of reach; {@code seen} is how much of her nothing stands before. */
    static float blast(double distance, double radius, double seen) {
        double reach = 2 * radius;
        if (reach <= 0 || distance > reach || seen <= 0) return 0;
        double f = (1 - distance / reach) * seen;
        return (float) ((f * f + f) / 2 * 7 * reach + 1);
    }

    static float knock(double speed) {
        double share = speed / Helm.AHEAD;
        return Math.abs(speed) < 4 / 20.0 ? 0 : (float) (30 * share * share);
    }

    static double descent(int ticks) {
        return Math.min(0.08, ticks * 0.002);
    }

    /** Four canisters. Counting in idle ticks lets even the last drop run out exactly. */
    static int tank(int minutes) {
        return 4 * minutes * 60 * 20 * 4;
    }

    static int burn(int fuel, boolean working) {
        return Math.max(0, fuel - (working ? 4 : 1));
    }

    static int fits(int fuel, int tank, int each) {
        return Math.max(0, tank - fuel) / (tank / 4) / each;
    }
}
