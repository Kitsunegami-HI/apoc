package dev.apoc.lib.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.region.SurgePhase;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * The state of the region a position is in. Provided by apoc-raid, which owns regions; without it every place is
 * neutral ({@link Info#NEUTRAL}).
 */
public interface RegionQuery {
    Info at(ServerLevel level, BlockPos pos);

    /**
     * The epoch what stands at {@code pos} goes by: that of the building it is in ({@link BuildingQuery#home}), so that all
     * of it refreshes at once wherever a region ends; in no building that of its own region. The rest (tier, miasma,
     * depletion) goes by the place. Lib 1.47.0.
     */
    default long epochAt(ServerLevel level, BlockPos pos) {
        return at(level, BuildingQuery.get().home(level, pos)).epoch();
    }

    /**
     * The disasters on at {@code pos} (not the surge, which is in {@link Info#surge()}), each with its phase and its
     * strength there. None by default. Lib 1.2.0, contract request #111.
     */
    default List<ActiveDisaster> disasters(ServerLevel level, BlockPos pos) {
        return List.of();
    }

    /**
     * Whether {@code pos} is in the danger zone, where sorties happen: by apoc-raid's config, whatever region it is in (a
     * region's safe zone in there is in it too). Nowhere without apoc-raid, or with its extraction layer off. The chunk need
     * not be loaded. Lib 1.52.0.
     */
    default boolean risk(ServerLevel level, BlockPos pos) {
        return false;
    }

    /**
     * Where the map's clock stands at {@code pos}: how long since everything there was last made new, and how long until it
     * will be, in ticks of play; empty where nobody keeps one. For what is to happen early or late in the time between two
     * refreshes; whether there has been one is told by the epoch ({@link #epochAt}) alone. Lib 1.59.0.
     */
    default Optional<Cycle> cycle(ServerLevel level, BlockPos pos) {
        return Optional.empty();
    }

    /**
     * @param since ticks of play since the last refresh
     * @param until ticks of play until the next, as far as it is settled by now
     */
    record Cycle(long since, long until) {}

    /**
     * @param disaster  which disaster, such as {@code apoc_raid:ash_storm}
     * @param phase     where it stands
     * @param intensity 0–1, by the region type here
     */
    record ActiveDisaster(ResourceLocation disaster, DisasterEvent.Phase phase, float intensity) {}

    /**
     * @param miasma     0–100: drives the spawn budget, elite odds and fog (浊气浓度 standalone, 瘴气 in the pack)
     * @param depletion  0–100: how picked over the region is; fewer and plainer finds
     * @param tier       1–5: loot tier and monster strength
     * @param regionType the region type (a key of the {@code apoc:region_type} registry), if the region has one
     * @param surge      where the surge clock stands
     * @param safeZone   inside a safe zone: no spawns, no combat
     * @param epoch      bumps when a surge ends or the region stands empty long enough; containers and extraction points
     *                   reset by it. For what may stand in a building ask {@link RegionQuery#epochAt}
     */
    record Info(float miasma, float depletion, int tier, Optional<ResourceLocation> regionType, SurgePhase surge,
                boolean safeZone, long epoch) {
        /** The same, but in {@code epoch}. Lib 1.47.0. */
        public Info withEpoch(long epoch) {
            return new Info(miasma, depletion, tier, regionType, surge, safeZone, epoch);
        }

        public static final Info NEUTRAL = new Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, 0);
        public static final Codec<Info> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("miasma").forGetter(Info::miasma),
                Codec.FLOAT.fieldOf("depletion").forGetter(Info::depletion),
                Codec.INT.fieldOf("tier").forGetter(Info::tier),
                ResourceLocation.CODEC.optionalFieldOf("region_type").forGetter(Info::regionType),
                SurgePhase.CODEC.fieldOf("surge").forGetter(Info::surge),
                Codec.BOOL.fieldOf("safe_zone").forGetter(Info::safeZone),
                Codec.LONG.fieldOf("epoch").forGetter(Info::epoch)
        ).apply(i, Info::new));
    }

    RegionQuery ABSENT = (level, pos) -> Info.NEUTRAL;
    ServiceKey<RegionQuery> KEY = new ServiceKey<>(ApocLib.id("region_query"), RegionQuery.class, ABSENT);

    static RegionQuery get() {
        return ApocServices.get(KEY);
    }
}
