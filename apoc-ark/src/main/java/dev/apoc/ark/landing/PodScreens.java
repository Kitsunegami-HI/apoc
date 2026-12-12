package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.map.TerrainAccessEvent;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server side of the pod screen. Using a landing pod opens it ({@link #open}): the map of the surface round the
 * ark's anchor (apoc-map) with the landing area outlined, and a standard pod to the point picked on it, for one drop
 * pod. The choice comes back as a packet ({@link #choose}), and goes ahead only for a player standing at a landing pod
 * aboard; the launch itself checks the rest ({@link PodLaunches}).
 *
 * <p>The map is for the ark: only players in an ark dimension may download the terrain summary
 * ({@link TerrainAccessEvent}); players on the surface, on a sortie among them, get nothing (raid may sell maps later).
 * The landing area is generated and surveyed the first time the ark stops over it ({@link LandingPregen}); until then
 * the screen says how far that has got.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodScreens {
    /** How close to a pod, or a ferry desk, the player must stand for their choice to count: about a block's reach. */
    public static final double REACH = 6;

    private PodScreens() {}

    /**
     * A player used the pod standing at {@code pod} (its lower half): opens the pod screen on their client, if it has
     * apoc-ark to show it.
     */
    public static void open(ServerPlayer player, BlockPos pod) {
        if (!player.level().dimension().equals(ArkDimension.key())) {
            player.displayClientMessage(Component.translatable("apoc_ark.pod.not_aboard"), true);
            return;
        }
        if (Voyages.underWay(player.server)) {
            player.displayClientMessage(Component.translatable("apoc_ark.voyage.no_deploy"), true);
            return;
        }
        if (player.connection == null || !player.connection.hasChannel(PodPayloads.OpenPodScreen.TYPE)) return;
        Optional<LandingArea> area = LandingArea.current(player.server);
        if (area.isEmpty()) {
            player.displayClientMessage(Component.translatable("apoc_ark.pod.no_surface"), true);
            return;
        }
        boolean standard = ArkQuery.get().moduleAvailable(player.server, ArkQueryImpl.POD_BAY);
        PacketDistributor.sendToPlayer(player, new PodPayloads.OpenPodScreen(pod, area.get(), LandingPregen.surveyingPercent(area.get()), standard,
                Safehouses.underTheArk(player.server)));
    }

    /**
     * The player's choice on the pod screen. Ignored unless they stand at a landing pod aboard. The position comes from
     * the client, so it is checked against where the player is before any block is read: reading a block in a chunk
     * that is not loaded would load, or even generate, that chunk on the server thread.
     */
    public static boolean choose(ServerPlayer player, PodPayloads.PodChoice choice) {
        BlockPos pod = choice.pod();
        Level level = player.level();
        if (!level.dimension().equals(ArkDimension.key())
                || !pod.getCenter().closerThan(player.position(), REACH)
                || !level.isLoaded(pod)
                || !level.getBlockState(pod).is(ArkBlocks.LANDING_POD.get())) {
            player.displayClientMessage(Component.translatable("apoc_ark.pod.too_far"), true);
            return false;
        }
        if (choice.kind().equals(PodLaunches.STANDARD)) return PodLaunches.launchStandard(player, choice.target().getX(), choice.target().getZ());
        return false;
    }

    /**
     * Only players in an ark dimension download the terrain summary, and those falling from a jump off the ark
     * ({@link Jumps#falling}): their client still draws the ground they saw from aboard.
     */
    @SubscribeEvent
    static void onTerrainAccess(TerrainAccessEvent event) {
        ServerPlayer player = event.getPlayer();
        if (!ArkConfig.rules().isArk(player.level().dimension()) && !Jumps.falling(player)) event.setCanceled(true);
    }

}
