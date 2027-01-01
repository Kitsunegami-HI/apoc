package dev.apoc.mobs.threat;

import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

/**
 * How far out a place is, 0 to 1: 0 near the origin, where the infected are as the rest of the design has them, 1 at the far
 * end, where they are the worst there is ({@code [farEnd]} in the config). It is the region's tier ({@link RegionQuery.Info#tier},
 * by distance; 1 to 5), or what the building there says of itself (an instance), and nothing else: neither how long players have been about nor how well they are armed, which the
 * threat level goes by ({@link Threat}), make it less. All that grows with it grows in a straight line between the two ends.
 * An infected takes that of where it spawns and keeps it.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Peril {
    public static final int TIERS = 5;
    /** The tier everywhere, if a command or a test says so; 0 for the region's own. */
    private static int everywhere;

    private Peril() {}

    public static float at(ServerLevel level, BlockPos pos) {
        return of(tier(level, pos));
    }

    /** The tier the infected go by at {@code pos}. */
    public static int tier(ServerLevel level, BlockPos pos) {
        if (everywhere != 0) return everywhere;
        // An instance is in no region, but says how hard it is.
        return Mth.clamp(BuildingQuery.get().tierAt(level, pos).orElseGet(() -> RegionQuery.get().at(level, pos).tier()), 1, TIERS);
    }

    public static float of(int tier) {
        return (Mth.clamp(tier, 1, TIERS) - 1) / (TIERS - 1F);
    }

    /** What is {@code 1} near the origin and {@code end} at the far end is this at {@code peril}. */
    public static double times(double peril, double end) {
        return 1 + (end - 1) * peril;
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        everywhere = 0;
    }

    /** Has all go by {@code tier}, until the server stops; null for the regions' own again. Returns what it was. */
    public static @Nullable Integer everywhere(@Nullable Integer tier) {
        int was = everywhere;
        everywhere = tier == null ? 0 : Mth.clamp(tier, 1, TIERS);
        return was == 0 ? null : was;
    }
}
