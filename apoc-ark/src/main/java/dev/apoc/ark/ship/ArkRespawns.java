package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;

/**
 * The pack's rules for coming aboard (#130), both off on their own ({@code [aboard]}):
 *
 * <ul>
 *   <li>{@code respawnAboard}: a player with no valid respawn point respawns aboard, in the infirmary, or the arrivals
 *   hall while the infirmary is out of action ({@link ArkQueryImpl#INFIRMARY}). Valid means set, its block still
 *   there (vanilla's check: a bed, an anchor with charge, or a free spot for a forced one), and in one of the ark's
 *   dimensions; aboard, only the infirmary's beds set one ({@link ArkRules}). A bed on the surface does not count.</li>
 *   <li>{@code startAboard}: a player joining the server for the first time starts aboard, in the arrivals hall, with a
 *   permit from {@link #START_ISSUER}. The first time is told by vanilla's statistics: they have never left the game.</li>
 * </ul>
 *
 * Neither does anything without a hull. Coming back from a sortie is apoc-raid's ({@link ArkQuery#returnPoint}), as
 * before.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkRespawns {
    /** Who issues the permit for a first arrival. */
    public static final ResourceLocation START_ISSUER = ApocArk.id("start_aboard");

    private ArkRespawns() {}

    /** Late, and only if nobody has moved the respawn already: another mod's choice stands. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onRespawnPosition(PlayerRespawnPositionEvent event) {
        if (!ArkConfig.aboard().respawnAboard() || !(event.getEntity() instanceof ServerPlayer player)) return;
        DimensionTransition original = event.getOriginalDimensionTransition();
        if (event.getDimensionTransition() != original || validRespawnAboard(player, original)) return;
        ServerLevel ark = ArkDimension.level(player.server);
        Optional<ArkState.Spot> spot = respawnSpot(player.server);
        if (ark == null || spot.isEmpty()) return;
        event.setDimensionTransition(new DimensionTransition(ark, Vec3.atBottomCenterOf(spot.get().pos()), Vec3.ZERO, spot.get().yaw(), 0,
                original.missingRespawnBlock(), original.postDimensionTransition()));
    }

    /** Whether {@code player} respawns at a point of their own aboard: set, still there, in an ark dimension. */
    static boolean validRespawnAboard(ServerPlayer player, DimensionTransition original) {
        return player.getRespawnPosition() != null
                && !original.missingRespawnBlock()
                && ArkConfig.rules().isArk(player.getRespawnDimension())
                && original.newLevel().dimension().equals(player.getRespawnDimension());
    }

    /** Where a player with no valid respawn point respawns: the infirmary if it works, otherwise the arrivals hall. */
    public static Optional<ArkState.Spot> respawnSpot(MinecraftServer server) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return Optional.empty();
        Optional<ArkState.Spot> infirmary = ArkQuery.get().moduleAvailable(server, ArkQueryImpl.INFIRMARY) ? state.spot(ArkPoint.INFIRMARY) : Optional.empty();
        return infirmary.or(() -> state.spot(ArkPoint.ARRIVALS));
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ArkConfig.aboard().startAboard() || !(event.getEntity() instanceof ServerPlayer player) || !firstTime(player)) return;
        ArkQueryImpl.spot(player.server, ArkQuery.Return.EXTRACTED).ifPresent(arrivals -> ArkTravel.bringAboard(player, arrivals, START_ISSUER));
    }

    /** Whether this is the first time {@code player} is on the server: they have never left it. */
    static boolean firstTime(ServerPlayer player) {
        return player.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) == 0;
    }
}
