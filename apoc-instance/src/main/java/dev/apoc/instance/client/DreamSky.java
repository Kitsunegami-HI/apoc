package dev.apoc.instance.client;

import dev.apoc.instance.world.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

/**
 * The sky over the last tram's dream. Its stations all stand in one dimension, and each has an hour of its own that never
 * moves: so their clients are told which, and go by it there ({@link dev.apoc.instance.mixin.client.ClientLevelHourMixin}), a
 * shader pack's sky too. To the server it is always night.
 */
public final class DreamSky {
    private static int hour = 18000;

    private DreamSky() {}

    /** From now on it is so late there, in the day's ticks. */
    public static void hour(int ticks) {
        hour = ticks;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) level.setDayTime(level.getDayTime());
    }

    public static boolean over(ClientLevel level) {
        return level.dimension() == Setting.DREAM.dimension();
    }

    /** The day's time there, as {@link ClientLevel#setDayTime} takes one that stands still. */
    public static long standing() {
        return -Math.max(1, hour);
    }

    /** How far round the sun is, as {@link net.minecraft.world.level.dimension.DimensionType#timeOfDay} has it. */
    public static float sun() {
        double day = Mth.frac(hour / 24000.0 - 0.25);
        return (float) (day * 2 + 0.5 - Math.cos(day * Math.PI) / 2) / 3;
    }
}
