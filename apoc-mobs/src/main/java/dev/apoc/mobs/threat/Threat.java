package dev.apoc.mobs.threat;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.MobsConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/**
 * The threat level T, 0–100 (design doc, mobs: the threat level and the ladder of abilities). It replaces days as what
 * drives the infected: in the pack it is the region's miasma; on its own the mod reckons it from the world's age and
 * how long players have spent in the chunk, so the places you live in grow the cleverest infected. An infected takes the
 * T of where it spawns and keeps it.
 */
public final class Threat {
    public static final float MAX = 100;

    private Threat() {}

    public enum Source {
        /** The region's miasma when some mod provides region queries, otherwise {@link #LOCAL}. */
        AUTO,
        /** The region's miasma ({@link RegionQuery}); 0 everywhere without a provider. */
        REGION,
        /** The world's age and the chunk's inhabited time. */
        LOCAL
    }

    /**
     * The local reckoning: half of T from the world's age, half from the time players have spent in the chunk.
     *
     * @param daysForHalf  in-game days for the age to give its 50
     * @param hoursForHalf hours in the chunk for the other 50
     */
    public record Local(double daysForHalf, double hoursForHalf) {
        public static final Local DEFAULT = new Local(100, 50);

        /** T from a world {@code dayTime} ticks old and a chunk players have spent {@code inhabitedTicks} in. */
        public float of(long dayTime, long inhabitedTicks) {
            double days = Math.max(0, dayTime) / 24000.0;
            double hours = Math.max(0, inhabitedTicks) / 72000.0;
            double age = Math.min(1, days / daysForHalf) * 50;
            double lived = Math.min(1, hours / hoursForHalf) * 50;
            return (float) Mth.clamp(age + lived, 0, MAX);
        }
    }

    /** Where T comes from here, with {@link Source#AUTO} settled. */
    public static Source source() {
        Source s = MobsConfig.threatSource();
        if (s != Source.AUTO) return s;
        return ApocServices.present(RegionQuery.KEY) ? Source.REGION : Source.LOCAL;
    }

    /** T at {@code pos}, now. */
    public static float at(ServerLevel level, BlockPos pos) {
        if (source() == Source.REGION) {
            return Mth.clamp(RegionQuery.get().at(level, pos).miasma(), 0, MAX);
        }
        long inhabited = level.isLoaded(pos) ? level.getChunkAt(pos).getInhabitedTime() : 0;
        return MobsConfig.local().of(level.getDayTime(), inhabited);
    }
}
