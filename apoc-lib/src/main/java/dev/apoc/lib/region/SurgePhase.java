package dev.apoc.lib.region;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** The phases of the server-wide surge clock (瘴潮; 浊潮 in the standalone mods). apoc-raid runs the clock. */
public enum SurgePhase implements StringRepresentable {
    /** Between surges: the usual director. */
    CALM("calm"),
    /** A few minutes of warning: fog and sky fade in, sleeping is barred. */
    WARNING("warning"),
    /** Waves every 45 seconds with a tripled budget. */
    WAVE("wave"),
    /** What is left withdraws and is carried over. */
    EBB("ebb"),
    /** Halved spawns; the epoch ticks over, anomalies reshuffle, relics regrow. */
    AFTERMATH("aftermath");

    public static final Codec<SurgePhase> CODEC = StringRepresentable.fromEnum(SurgePhase::values);

    private final String name;

    SurgePhase(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
