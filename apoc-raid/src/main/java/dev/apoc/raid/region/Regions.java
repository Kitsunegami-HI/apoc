package dev.apoc.raid.region;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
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
    /** Where the ark was anchored at the last look; null before the first. */
    private static @Nullable Optional<RegionPos> arkWas;

    private Regions() {}

    /** {@link RegionQuery}: the region {@code pos} is in, now. Neutral outside the dimensions cut into regions. */
    public static RegionQuery.Info info(ServerLevel level, BlockPos pos) {
        RegionRules rules = RaidConfig.regions();
        if (!tracks(level, rules)) return RegionQuery.Info.NEUTRAL;
        RegionPos region = RegionPos.of(pos);
        RegionState s = stateAt(level, region, now(level.getServer()), rules);
        return new RegionQuery.Info(s.miasma(), s.depletion(), tier(region, rules), Optional.empty(), SurgePhase.CALM, false,
                epoch(level.getServer(), s));
    }

    /** The region at active tick {@code now}, worked out from what it last settled at (its base, if it has no state). */
    public static RegionState stateAt(ServerLevel level, RegionPos region, long now, RegionRules rules) {
        float base = baseMiasma(level, region);
        RegionState stored = store(level).get(region);
        return stored == null ? RegionState.fresh(now, base) : stored.at(now, rules, base);
    }

    /** A region's epoch: the surges ended on the server, and the times it has stood empty long enough. */
    public static long epoch(MinecraftServer server, RegionState state) {
        return clock(server).surgeEpochs() + state.emptyEpochs();
    }

    public static int tier(RegionPos region, RegionRules rules) {
        BlockPos centre = region.center(0);
        return rules.tierAt(centre.getX(), centre.getZ());
    }

    /** Whether {@code level} is cut into regions. */
    public static boolean tracks(ServerLevel level) {
        return tracks(level, RaidConfig.regions());
    }

    private static boolean tracks(ServerLevel level, RegionRules rules) {
        return rules.dimensions().contains(level.dimension().location());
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
     * The miasma a region drifts back to when empty. 0 for now; region profiles will raise it for some region types.
     */
    static float baseMiasma(ServerLevel level, RegionPos region) {
        return 0;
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
        Optional<RegionPos> ark = ArkQuery.get().arkRegion(server);
        boolean arkMoved = arkWas == null || !arkWas.equals(ark);
        for (ServerLevel level : server.getAllLevels()) {
            if (!tracks(level, rules)) continue;
            LongSet present = new LongOpenHashSet();
            for (ServerPlayer p : level.players()) {
                if (p.isAlive() && !p.isSpectator()) present.add(RegionPos.of(p.blockPosition()).asLong());
            }
            RegionStore store = store(level);
            store.updateOccupancy(present, now, rules, region -> baseMiasma(level, region));
            if (arkMoved) {
                if (arkWas != null) {
                    arkWas.filter(r -> store.get(r) != null).ifPresent(r -> anchor(level, store, r, false, now, rules));
                } else {
                    // First look since the server started: where the ark was is not known (it may have moved just before
                    // the server stopped, or apoc-ark may be gone), so every other region marked with it lets go.
                    store.clearArkAnchors(ark.orElse(null), now, rules, region -> baseMiasma(level, region));
                }
                ark.ifPresent(r -> anchor(level, store, r, true, now, rules));
            }
        }
        arkWas = ark;
    }

    private static void anchor(ServerLevel level, RegionStore store, RegionPos region, boolean on, long now, RegionRules rules) {
        float base = baseMiasma(level, region);
        store.update(region, now, base, s -> s.withArkAnchored(on, now, rules, base));
    }

    @SubscribeEvent
    static void onImpact(RegionImpactEvent event) {
        if (add(event.level(), event.region(), event.miasma(), event.depletion()).isEmpty()) {
            LOG.debug("Region impact {} on {} in {} ignored: not a region-tracked dimension, or nothing to add", event.cause(),
                    event.region(), event.level().dimension().location());
        }
    }

    @SubscribeEvent
    static void onNoise(NoiseEvent event) {
        double perBlock = RaidConfig.regions().miasmaPerNoise();
        if (perBlock <= 0 || !Float.isFinite(event.loudness()) || event.loudness() <= 0 || !Double.isFinite(event.pos().x)
                || !Double.isFinite(event.pos().z)) {
            return;
        }
        add(event.level(), RegionPos.of(BlockPos.containing(event.pos())), (float) (event.loudness() * perBlock), 0);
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
