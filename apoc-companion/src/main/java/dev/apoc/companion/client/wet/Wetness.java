package dev.apoc.companion.client.wet;

/** Client-only water retained by each material, in vertical bands measured up from the feet. */
public final class Wetness {
    public enum Material {
        SKIN(40), FABRIC(80), FUR(120);
        final int seconds;
        Material(int seconds) { this.seconds = seconds; }
    }

    public static final int BANDS = 9;
    private final float[][] amount = new float[Material.values().length][BANDS];
    private final float[] beads = new float[BANDS];
    private boolean immersed;
    private int deepTicks;
    private float peak;
    private int shore = 1000;

    public static int band(float modelY) {
        return Math.clamp((int) (modelY / 5), 0, BANDS - 1);
    }

    public float at(Material m, int band) { return amount[m.ordinal()][band]; }
    public float beads(int band) { return beads[band]; }
    public boolean active() { return peak > 0; }
    public int shoreTicks() { return shore; }

    /** One game tick. Water depth in blocks. The low bands can be saturated while the upper ones stay dry. */
    public void tick(double depth, boolean rain, boolean warm) {
        peak = 0;
        float drying = (warm ? 2.5F : 1) / 20;
        for (int i = 0; i < BANDS; i++) {
            float contact = (float) Math.clamp((depth * 32 - 5 * i) / 4, 0, 1);
            float gain = contact > 0 ? .05F * contact : rain ? 1F / 600 : 0;
            for (Material m : MATERIALS) {
                float[] row = amount[m.ordinal()];
                row[i] = gain > 0 ? Math.min(1, row[i] + gain) : Math.max(0, row[i] - drying / m.seconds);
                peak = Math.max(peak, row[i]);
            }
            beads[i] = gain > 0 ? Math.min(1, beads[i] + gain * (rain ? 3 : 1))
                    : Math.max(0, beads[i] - drying / 15);
        }
        // Retained moisture alone must not re-arm the gesture on every bob at the waterline.
        deepTicks = depth > .82 ? Math.min(11, deepTicks + 1) : 0;
        if (deepTicks >= 11) immersed = true;
        if (immersed && depth < .18) {
            shore = 0;
            immersed = false;
        } else if (depth > .35) shore = 1000;
        else if (shore < 1000) shore++;
    }

    public boolean dampFur(boolean tail) {
        for (int i = tail ? 2 : 6; i < (tail ? 6 : BANDS); i++)
            if (at(Material.FUR, i) > .025f) return true;
        return false;
    }

    /** A dry towel only wicks water from fur in the selected height bands. */
    public void groom(boolean tail) {
        float[] row = amount[Material.FUR.ordinal()];
        for (int i = tail ? 2 : 6; i < (tail ? 6 : BANDS); i++)
            row[i] = Math.max(0, row[i] - .006f);
    }

    private static final Material[] MATERIALS = Material.values();
}
