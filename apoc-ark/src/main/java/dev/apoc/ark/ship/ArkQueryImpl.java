package dev.apoc.ark.ship;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * apoc-ark's answer to the lib's {@link ArkQuery}. The ark is anchored over one point, the middle of its
 * {@link LandingArea}: {@code [ark] anchor} (the world spawn by default) until it sails, then where it last moored. Under
 * way it is still the anchor it left, until it moors at the next ({@code Voyages}). Its modules ({@link HullModule}) are
 * available when a hull is placed, has the module's room if it has one, and the module is in working order
 * ({@link HullModules}).
 */
public final class ArkQueryImpl implements ArkQuery {
    /** The engine: voyages need it working. */
    public static final ResourceLocation ENGINE = HullModule.ENGINE.id();
    /** The pod bay module: standard pods and the ferry to safehouses need it working. */
    public static final ResourceLocation POD_BAY = HullModule.POD_BAY.id();
    /** The infirmary module: treatment, respawning and surgery aboard need it working. */
    public static final ResourceLocation INFIRMARY = HullModule.INFIRMARY.id();

    /** Modules out of action whatever the hull has: for GameTests, until module damage comes in M3a. */
    private static volatile Set<ResourceLocation> outOfAction = Set.of();

    /** The region the anchor is in. The landing area round it may reach into the regions next to it. */
    @Override
    public Optional<RegionPos> arkRegion(MinecraftServer server) {
        return LandingArea.current(server).map(LandingArea::region);
    }

    /** Every region the landing area reaches into: the anchor's, and those next to it that the area reaches. */
    @Override
    public Set<RegionPos> arkRegions(MinecraftServer server) {
        return LandingArea.current(server).map(LandingArea::regions).orElse(Set.of());
    }

    /** The landing area itself, at any height. */
    @Override
    public Optional<BoundingBox> landingArea(MinecraftServer server) {
        return LandingArea.current(server).map(a -> new BoundingBox(a.minX(), DimensionType.MIN_Y, a.minZ(), a.maxX(), DimensionType.MAX_Y, a.maxZ()));
    }

    /** The anchor (the world spawn by default); y is the surface's sea level, not the ground: find the ground yourself. */
    @Override
    public Optional<GlobalPos> anchorage(MinecraftServer server) {
        return LandingArea.current(server).map(area -> {
            ServerLevel surface = server.getLevel(area.surface());
            int seaLevel = surface == null ? 63 : surface.getChunkSource().getGenerator().getSeaLevel();
            return GlobalPos.of(area.surface(), new BlockPos(area.centerX(), seaLevel, area.centerZ()));
        });
    }

    /**
     * Extracted: the arrivals hall. Infected: the quarantine deck. Casualties: the infirmary, while it is in working order.
     * Each falls back to arrivals.
     */
    @Override
    public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
        return spot(player.server, reason).map(s -> GlobalPos.of(ArkDimension.key(), s.pos()));
    }

    /** The same for one with no player to ask for (lib 1.27.0): a companion brought aboard on her own. */
    @Override
    public Optional<GlobalPos> returnPoint(MinecraftServer server, Return reason) {
        return spot(server, reason).map(s -> GlobalPos.of(ArkDimension.key(), s.pos()));
    }

    /** Where a player who comes back for {@code reason} stands, and which way they face. */
    public static Optional<ArkState.Spot> spot(MinecraftServer server, Return reason) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return Optional.empty();
        ArkPoint point = switch (reason) {
            case EXTRACTED -> ArkPoint.ARRIVALS;
            case INFECTED -> ArkPoint.QUARANTINE;
            // An infirmary out of action takes nobody in.
            case CASUALTY -> HullModules.working(server, HullModule.INFIRMARY) ? ArkPoint.INFIRMARY : ArkPoint.ARRIVALS;
        };
        return state.spot(point).or(() -> state.spot(ArkPoint.ARRIVALS));
    }

    @Override
    public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
        if (ArkDimension.level(server) == null || outOfAction.contains(module)) return false;
        HullModule m = HullModule.byId(module).orElse(null);
        if (m == null) return false;
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return false;
        if (m.room().isPresent() && state.spot(m.room().get()).isEmpty()) return false;
        return HullModules.working(server, m);
    }

    /** One of the ark's dimensions (lib 1.30.0): {@code arkDimensions}, with the hull's and the cabins'. */
    @Override
    public boolean aboard(Level level) {
        return ArkConfig.rules().isArk(level.dimension());
    }

    /** For GameTests: these modules are out of action whatever the hull has and whatever their condition. */
    public static void outOfActionForTests(Set<ResourceLocation> modules) {
        outOfAction = Set.copyOf(modules);
    }
}
