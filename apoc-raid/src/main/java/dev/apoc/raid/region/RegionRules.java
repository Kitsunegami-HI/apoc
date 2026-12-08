package dev.apoc.raid.region;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * The numbers region state follows. The running server reads them from the config ({@code RaidConfig.regions()});
 * tests pass their own. Rates are per active hour: an hour with at least one player online (72,000 ticks of
 * {@link WorldClock#activeTicks()}).
 *
 * @param dimensions                the dimensions cut into regions; elsewhere every place is neutral
 * @param presencePerHour           miasma a region gains per active hour while anyone is in it
 * @param miasmaRecoveryPerHour     miasma an empty region loses (or gains, when below its base) per active hour, until
 *                                  it is back at its base
 * @param depletionRecoveryPerHour  depletion an empty region loses per active hour, down to 0; none while the ark is
 *                                  anchored over it
 * @param miasmaPerNoise            miasma per block of loudness of each noise made in the region
 * @param miasmaPerDepletion        miasma per point of depletion added to the region
 * @param emptyEpochHours           active hours a region must stand empty for its epoch to tick over (again each time)
 * @param tierDistances             distances in blocks from 0,0 to a region's centre where tiers 2, 3, 4 and 5 begin
 */
public record RegionRules(List<ResourceLocation> dimensions, double presencePerHour, double miasmaRecoveryPerHour,
                          double depletionRecoveryPerHour, double miasmaPerNoise, double miasmaPerDepletion,
                          double emptyEpochHours, List<Integer> tierDistances) {
    public static final long TICKS_PER_HOUR = 72_000;

    /** Starting points for play-testing (the design doc gives directions, not numbers). */
    public static final RegionRules DEFAULT = new RegionRules(List.of(ResourceLocation.withDefaultNamespace("overworld")),
            12, 10, 8, 0.001, 0.25, 6, List.of(1024, 2560, 5120, 8192));

    public RegionRules {
        dimensions = List.copyOf(dimensions);
        tierDistances = List.copyOf(tierDistances);
    }

    /** The active ticks a region must stand empty for its epoch to tick over; at least one. */
    public long emptyEpochTicks() {
        return Math.max(1, Math.round(emptyEpochHours * TICKS_PER_HOUR));
    }

    /**
     * The tier of a region whose centre is at {@code centreX}, {@code centreZ}, before its profile: 1 near 0,0, one more
     * for each of {@link #tierDistances} the centre is at least as far as, at most 5.
     */
    public int tierAt(int centreX, int centreZ) {
        double distance = Math.sqrt((double) centreX * centreX + (double) centreZ * centreZ);
        int tier = 1;
        for (int d : tierDistances) if (distance >= d) tier++;
        return Math.min(tier, 5);
    }

    public RegionRules withDimensions(List<ResourceLocation> on) {
        return new RegionRules(on, presencePerHour, miasmaRecoveryPerHour, depletionRecoveryPerHour, miasmaPerNoise,
                miasmaPerDepletion, emptyEpochHours, tierDistances);
    }
}
