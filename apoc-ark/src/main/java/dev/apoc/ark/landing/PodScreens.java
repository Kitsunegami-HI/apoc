package dev.apoc.ark.landing;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.map.TerrainAccessEvent;
import dev.apoc.map.TerrainSummary;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * The server side of the pod screen. Using a landing pod opens it ({@link #open}): the map of the surface around the
 * ark's region (apoc-map), an emergency drop, and a standard pod to the point picked on the map. The choice comes back
 * as a packet ({@link #choose}), and goes ahead only for a player standing at a landing pod aboard; the launch itself
 * checks the rest ({@link PodLaunches}).
 *
 * <p>The map is for the ark: only players in an ark dimension may download the terrain summary
 * ({@link TerrainAccessEvent}); players on the surface, on a sortie among them, get nothing (raid may sell maps later).
 * The first time a world's ark hovers over a region, that region is surveyed (apoc-map reads the chunks that exist, and
 * never generates any), so ground generated before apoc-map was there shows on the map too; afterwards apoc-map's
 * passive survey keeps it up to date.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodScreens {
    private static final Logger LOG = LogUtils.getLogger();
    /** How close to a pod the player must stand for their choice to count: about a block's reach. */
    static final double REACH = 6;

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
        if (player.connection == null || !player.connection.hasChannel(PodPayloads.OpenPodScreen.TYPE)) return;
        boolean standard = ArkQuery.get().moduleAvailable(player.server, ArkQueryImpl.POD_BAY);
        PacketDistributor.sendToPlayer(player, new PodPayloads.OpenPodScreen(pod, ArkConfig.ship().surface(), ArkConfig.ship().region(), standard));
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
        if (choice.kind().equals(PodLaunches.EMERGENCY)) return PodLaunches.launch(player, PodLaunches.EMERGENCY);
        if (choice.kind().equals(PodLaunches.STANDARD)) return PodLaunches.launchStandard(player, choice.x(), choice.z());
        return false;
    }

    /** Only players in an ark dimension download the terrain summary. */
    @SubscribeEvent
    static void onTerrainAccess(TerrainAccessEvent event) {
        if (!ArkConfig.rules().isArk(event.getPlayer().level().dimension())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        surveyRegion(event.getServer());
    }

    /** Surveys the ark's region, unless this world has done so already. */
    public static void surveyRegion(MinecraftServer server) {
        ServerLevel surface = PodLaunches.surface(server);
        if (surface == null) return;
        RegionPos region = ArkConfig.ship().region();
        ArkState state = ArkState.get(server);
        if (state.regionSurveyed(surface.dimension(), region)) return;
        ChunkPos from = new ChunkPos(region.minBlockX() >> 4, region.minBlockZ() >> 4);
        ChunkPos to = new ChunkPos(from.x + RegionPos.sizeChunks() - 1, from.z + RegionPos.sizeChunks() - 1);
        TerrainSummary.survey(surface, from, to).thenAccept(report -> {
            state.markRegionSurveyed(surface.dimension(), region);
            LOG.info("Surveyed the ark's region {} on {}: {}", region, surface.dimension().location(), report);
        });
    }
}
