package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * apoc-ark's answer to the lib's {@link ArkQuery}. In M1 the ark stays over the region in the config ({@code [ark]
 * region}); sailing and votes come in M3a. Its modules are the rooms the hull has: {@link #POD_BAY} and
 * {@link #INFIRMARY} are available when the hull has that room (module damage comes in M3a).
 */
public final class ArkQueryImpl implements ArkQuery {
    /** The pod bay module: standard pods need it working. */
    public static final ResourceLocation POD_BAY = ApocArk.id("pod_bay");
    /** The infirmary module: treatment, respawning and surgery aboard need it working. */
    public static final ResourceLocation INFIRMARY = ApocArk.id("infirmary");

    @Override
    public Optional<RegionPos> arkRegion(MinecraftServer server) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        return Optional.of(ArkConfig.ship().region());
    }

    /** The middle of the region; y is the surface's sea level, not the ground: find the ground yourself. */
    @Override
    public Optional<GlobalPos> anchorage(MinecraftServer server) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        ArkConfig.Ship ship = ArkConfig.ship();
        ServerLevel surface = server.getLevel(ship.surface());
        if (surface == null) return Optional.empty();
        return Optional.of(GlobalPos.of(ship.surface(), ship.region().center(surface.getChunkSource().getGenerator().getSeaLevel())));
    }

    /** Extracted: the arrivals hall. Infected: the quarantine deck. Casualties: the infirmary. Each falls back to arrivals. */
    @Override
    public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
        return spot(player.server, reason).map(s -> GlobalPos.of(ArkDimension.key(), s.pos()));
    }

    /** Where a player who comes back for {@code reason} stands, and which way they face. */
    public static Optional<ArkState.Spot> spot(MinecraftServer server, Return reason) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return Optional.empty();
        ArkPoint point = switch (reason) {
            case EXTRACTED -> ArkPoint.ARRIVALS;
            case INFECTED -> ArkPoint.QUARANTINE;
            case CASUALTY -> ArkPoint.INFIRMARY;
        };
        return state.spot(point).or(() -> state.spot(ArkPoint.ARRIVALS));
    }

    @Override
    public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
        if (ArkDimension.level(server) == null) return false;
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return false;
        if (module.equals(POD_BAY)) return state.spot(ArkPoint.POD_BAY).isPresent();
        if (module.equals(INFIRMARY)) return state.spot(ArkPoint.INFIRMARY).isPresent();
        return false;
    }
}
