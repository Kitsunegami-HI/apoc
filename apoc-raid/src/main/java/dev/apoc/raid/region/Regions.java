package dev.apoc.raid.region;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.noise.PlayerSide;
import dev.apoc.raid.surge.Surges;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Region state (design doc: apoc-raid, region state): miasma, depletion, tier and epoch for each region of the
 * dimensions in {@link RegionRules#dimensions()}, which raid answers {@link RegionQuery} with. Nothing ticks per region:
 * values are worked out when asked for, from the last settled state and the world's active time ({@link WorldClock}).
 * The only regular work is cheap: once a second, the regions the online players stand in are compared with those
 * marked occupied, and whoever came or went settles that region.
 *
 * <p>Each region has a profile ({@link RegionProfiles}: by its biome, or pinned by hand): its type, tier bonus, base
 * miasma and whether it is a safe zone.
 *
 * <p>What moves a region: someone in it raises miasma; noise in it raises miasma; depletion added to it (an opened
 * container, a {@link RegionImpactEvent}) raises miasma too; standing empty brings miasma back to its base and depletion
 * down to 0 (not while the ark is anchored over it), and ticks the epoch over every few active hours. The end of a surge
 * ticks every region's epoch over.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Regions {
    private static final Logger LOG = LogUtils.getLogger();

    /** How often the regions players stand in are looked at, in server ticks. */
    public static final int SAMPLE_EVERY_TICKS = 20;

    private static final Map<ResourceKey<Level>, RegionStore> STORES = new ConcurrentHashMap<>();
    private static volatile @Nullable WorldClock clock;
    /** The regions under the ark at the last look; null before the first. */
    private static @Nullable Set<RegionPos> arkWas;

    private Regions() {}

    /** {@link RegionQuery}: the region {@code pos} is in, now. Neutral outside the dimensions cut into regions, but for {@link #standing}. */
    public static RegionQuery.Info info(ServerLevel level, BlockPos pos) {
        RegionRules rules = RaidConfig.regions();
        if (!tracks(level, rules)) return RegionQuery.Info.NEUTRAL.withEpoch(standing(level, pos));
        RegionPos region = RegionPos.of(pos);
        Optional<RegionProfile> profile = RegionProfiles.of(level, region);
        RegionState s = stateAt(level, region, now(level.getServer()), rules);
        return new RegionQuery.Info(s.miasma(), s.depletion(), tier(region, rules, profile), profile.map(RegionProfile::regionType),
                Surges.phase(level.getServer()), profile.map(RegionProfile::safeZone).orElse(false), epoch(level.getServer(), s));
    }

    /**
     * The epoch of a place where there are no regions: that of the building there which says its own tier, one put up for a
     * while (an instance), and 0 where none is. So one that is over, or another on the same ground, is a new epoch: whoever
     * lies there waiting to be rescued is not saved, and what was brought or searched there is brought and searched anew.
     */
    private static long standing(ServerLevel level, BlockPos pos) {
        BuildingQuery buildings = BuildingQuery.get();
        return buildings.tierAt(level, pos).isEmpty() ? 0 : buildings.at(level, pos).map(BuildingQuery.Building::key).orElse(0L);
    }

    /**
     * What loot at {@code pos} is rolled by: the region it is in, with the epoch its building goes by
     * ({@link RegionQuery#epochAt}), so that one over a border has its containers fill together, and the tier its building
     * says, if it does ({@link BuildingQuery#tierAt}).
     */
    public static RegionQuery.Info forLoot(ServerLevel level, BlockPos pos) {
        return ofItsBuilding(level, pos).withEpoch(RegionQuery.get().epochAt(level, pos));
    }

    /** The region {@code pos} is in, but with the tier its building says, if it does: what is found there goes by that. */
    public static RegionQuery.Info ofItsBuilding(ServerLevel level, BlockPos pos) {
        RegionQuery.Info r = RegionQuery.get().at(level, pos);
        OptionalInt tier = BuildingQuery.get().tierAt(level, pos);
        return tier.isEmpty() ? r : new RegionQuery.Info(r.miasma(), r.depletion(), tier.getAsInt(), r.regionType(), r.surge(), r.safeZone(), r.epoch());
    }

    /** The region at active tick {@code now}, worked out from what it last settled at (its base, if it has no state). */
    public static RegionState stateAt(ServerLevel level, RegionPos region, long now, RegionRules rules) {
        float base = baseMiasma(level, region);
        RegionState stored = store(level).get(region);
        return stored == null ? RegionState.fresh(now, base) : stored.at(now, rules, base);
    }

    /**
     * A region's epoch: the surges ended on the server, the times it has stood empty long enough, and the disasters whose
     * eye cleared over it.
     */
    public static long epoch(MinecraftServer server, RegionState state) {
        return clock(server).surgeEpochs() + state.emptyEpochs() + state.refreshes();
    }

    /** The region's tier: by its distance from 0,0, plus its profile's bonus. */
    public static int tier(RegionPos region, RegionRules rules, Optional<RegionProfile> profile) {
        BlockPos centre = region.center(0);
        int byDistance = rules.tierAt(centre.getX(), centre.getZ());
        return profile.map(p -> p.tier(byDistance)).orElse(byDistance);
    }

    /** Whether {@code level} is cut into regions. */
    public static boolean tracks(ServerLevel level) {
        return tracks(level, RaidConfig.regions());
    }

    private static boolean tracks(ServerLevel level, RegionRules rules) {
        return rules.dimensions().contains(level.dimension().location());
    }

    /** A surge has ended: every region's epoch ticks over at once. */
    public static void endSurge(MinecraftServer server) {
        clock(server).endSurge();
    }

    /** How many surges have ended: each time, every region's epoch has ticked over, and the map is new. */
    public static long surgeEpochs(MinecraftServer server) {
        return clock(server).surgeEpochs();
    }

    /** The world's active time, in ticks. */
    public static long now(MinecraftServer server) {
        return clock(server).activeTicks();
    }

    /**
     * Adds miasma and depletion to a region now (negative takes away), as a {@link RegionImpactEvent} does; for raid's own
     * use. Does nothing outside the dimensions cut into regions. Server thread only.
     *
     * @return the region afterwards, if it is tracked
     */
    public static Optional<RegionState> add(ServerLevel level, RegionPos region, float miasma, float depletion) {
        RegionRules rules = RaidConfig.regions();
        if (!tracks(level, rules) || !Float.isFinite(miasma) || !Float.isFinite(depletion) || (miasma == 0 && depletion == 0)) {
            return Optional.empty();
        }
        long now = now(level.getServer());
        float base = baseMiasma(level, region);
        return Optional.of(store(level).update(region, now, base, s -> s.plus(miasma, depletion, now, rules, base)));
    }

    /**
     * Ticks one region's epoch over now, as a disaster's eye clears over it: its containers roll anew. Does nothing outside
     * the dimensions cut into regions. Server thread only.
     */
    public static void refresh(ServerLevel level, RegionPos region) {
        RegionRules rules = RaidConfig.regions();
        if (!tracks(level, rules)) return;
        long now = now(level.getServer());
        float base = baseMiasma(level, region);
        store(level).update(region, now, base, s -> s.refreshed(now, rules, base));
    }

    /** The miasma a region drifts back to when empty, from its profile; 0 without one. */
    static float baseMiasma(ServerLevel level, RegionPos region) {
        return RegionProfiles.of(level, region).map(RegionProfile::baseMiasma).orElse(0f);
    }

    /**
     * Pins a profile to a region by hand, or with empty takes the pin away, so the region's biome decides again. Kept with
     * the dimension's region states. Server thread only.
     *
     * @return the profile pinned before
     */
    public static Optional<ResourceLocation> pin(ServerLevel level, RegionPos region, Optional<ResourceLocation> profile) {
        long now = now(level.getServer());
        RegionRules rules = RaidConfig.regions();
        RegionStore store = store(level);
        // Settle under the old profile first: its base is what the region drifted towards until now.
        if (store.get(region) != null) store.update(region, now, baseMiasma(level, region), s -> s.at(now, rules, baseMiasma(level, region)));
        Optional<ResourceLocation> was = store.setPin(region, profile);
        RegionProfiles.forget(level, region);
        return was;
    }

    /** The level's region states. */
    public static RegionStore store(ServerLevel level) {
        RegionStore store = STORES.get(level.dimension());
        if (store != null) return store;
        // Loaded with the level (LevelEvent.Load); only the server thread may load saved data.
        if (!level.getServer().isSameThread()) return new RegionStore();
        return STORES.computeIfAbsent(level.dimension(), d -> RegionStore.of(level));
    }

    static WorldClock clock(MinecraftServer server) {
        WorldClock c = clock;
        if (c != null) return c;
        if (!server.isSameThread()) return new WorldClock();
        c = WorldClock.of(server);
        clock = c;
        return c;
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        clock(server).tick(server.getPlayerCount() > 0);
        if (server.getTickCount() % SAMPLE_EVERY_TICKS == 0) sample(server);
    }

    /** Settles the regions people came to or left since the last look, and the ark's anchorage if it moved. */
    static void sample(MinecraftServer server) {
        RegionRules rules = RaidConfig.regions();
        long now = now(server);
        // All that its landing area reaches into: round the world spawn, where four regions meet, that is four.
        Set<RegionPos> ark = Set.copyOf(ArkQuery.get().arkRegions(server));
        boolean arkMoved = !ark.equals(arkWas);
        for (ServerLevel level : server.getAllLevels()) {
            if (!tracks(level, rules)) continue;
            LongSet present = new LongOpenHashSet();
            for (ServerPlayer p : level.players()) {
                if (p.isAlive() && !p.isSpectator()) present.add(RegionPos.of(p.blockPosition()).asLong());
            }
            RegionStore store = store(level);
            store.updateOccupancy(present, now, rules, region -> baseMiasma(level, region));
            if (arkMoved) store.setArkAnchors(ark, now, rules, region -> baseMiasma(level, region));
        }
        arkWas = ark;
    }

    @SubscribeEvent
    static void onImpact(RegionImpactEvent event) {
        if (add(event.level(), event.region(), event.miasma(), event.depletion()).isEmpty()) {
            LOG.debug("Region impact {} on {} in {} ignored: not a region-tracked dimension, or nothing to add", event.cause(),
                    event.region(), event.level().dimension().location());
        }
    }

    /** Only the players' side raises miasma with noise: a noise with a source must come from it (as for noise heat). */
    @SubscribeEvent
    static void onNoise(NoiseEvent event) {
        if (event.source() != null && !PlayerSide.is(event.source())) return;
        double perBlock = RaidConfig.regions().miasmaPerNoise();
        if (perBlock <= 0 || !Float.isFinite(event.loudness()) || event.loudness() <= 0 || !Double.isFinite(event.pos().x)
                || !Double.isFinite(event.pos().z)) {
            return;
        }
        // In a disaster's wind (an ash storm) it carries less far, and draws less miasma in.
        double factor = Disasters.noiseFactor(event.level(), event.pos().x, event.pos().z);
        add(event.level(), RegionPos.of(BlockPos.containing(event.pos())), (float) (event.loudness() * perBlock * factor), 0);
    }

    @SubscribeEvent
    static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) STORES.put(level.dimension(), RegionStore.of(level));
    }

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        clock = WorldClock.of(event.getServer());
        arkWas = null;
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        STORES.clear();
        clock = null;
        arkWas = null;
    }
}
