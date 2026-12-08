package dev.apoc.ark.landing;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.map.TerrainSummary;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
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
 * <p>When the server starts, the ark's region on the surface is surveyed (apoc-map reads the chunks that exist, and
 * never generates any), so ground generated before apoc-map was there shows on the map too.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodScreens {
    private static final Logger LOG = LogUtils.getLogger();
    /** How close to a pod the player must stand for their choice to count: about a block's reach. */
    static final double REACH = 6;

    private PodScreens() {}

    /** A player used the pod at {@code pod}: opens the pod screen on their client. */
    public static void open(ServerPlayer player, BlockPos pod) {
        if (!player.level().dimension().equals(ArkDimension.key())) {
            player.displayClientMessage(Component.translatable("apoc_ark.pod.not_aboard"), true);
            return;
        }
        boolean standard = ArkQuery.get().moduleAvailable(player.server, ArkQueryImpl.POD_BAY);
        PacketDistributor.sendToPlayer(player, new PodPayloads.OpenPodScreen(pod, ArkConfig.ship().surface(), ArkConfig.ship().region(), standard));
    }

    /** The player's choice on the pod screen. Ignored unless they stand at a landing pod aboard. */
    public static boolean choose(ServerPlayer player, PodPayloads.PodChoice choice) {
        BlockPos pod = choice.pod();
        if (!player.level().getBlockState(pod).is(ArkBlocks.LANDING_POD.get())
                || player.distanceToSqr(pod.getCenter()) > REACH * REACH) {
            player.displayClientMessage(Component.translatable("apoc_ark.pod.too_far"), true);
            return false;
        }
        if (choice.kind().equals(PodLaunches.EMERGENCY)) return PodLaunches.launch(player, PodLaunches.EMERGENCY);
        if (choice.kind().equals(PodLaunches.STANDARD)) return PodLaunches.launchStandard(player, choice.x(), choice.z());
        return false;
    }

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel surface = PodLaunches.surface(server);
        if (surface == null) return;
        RegionPos region = ArkConfig.ship().region();
        ChunkPos from = new ChunkPos(region.minBlockX() >> 4, region.minBlockZ() >> 4);
        ChunkPos to = new ChunkPos(from.x + RegionPos.sizeChunks() - 1, from.z + RegionPos.sizeChunks() - 1);
        TerrainSummary.survey(surface, from, to).thenAccept(report -> LOG.info("Surveyed the ark's region {} on {}: {}",
                region, surface.dimension().location(), report));
    }
}
