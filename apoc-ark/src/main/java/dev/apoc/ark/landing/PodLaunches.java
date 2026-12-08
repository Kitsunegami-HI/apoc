package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.pending.PodLandingEvent;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.CameraShots;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Landing pods on their way down. A launch, from aboard, goes:
 *
 * <ol>
 *   <li>The pod seals: a camera shot from behind the player (letterbox, film grade, controls locked) while a landing site
 *   is found. Chunks in the ark's region are loaded in the background, a few at a time ({@value #BATCH} random chunks,
 *   up to {@value #MAX_BATCHES} times), and the first standable column ({@link LandingSites}) is the site. The shot is
 *   sent again until the site is ready, so a slow server only lengthens it; after {@value #MAX_WAIT} ticks, or with no
 *   site in any chunk tried, the launch is called off and the player stays aboard.</li>
 *   <li>The drop: once there is a site and the shot has run at least {@value #MIN_SHOT} ticks, the screen fades to white
 *   (the clouds) and, when it is full, the player gets a {@link TravelPermit} and goes down. The change of dimension
 *   ends the cover (apoc-fx clears it, #55) and vanilla's terrain screen takes over.</li>
 *   <li>Landed: {@link PodLandingEvent} (the stand-in for the lib's event, #53).</li>
 * </ol>
 *
 * Only the emergency pod exists in M1: a random site anywhere in the ark's region, always available. Followers come
 * along by the companion rules. Someone who dies, logs out or leaves the ark before the drop is not launched.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodLaunches {
    /** The emergency pod: a random site in the ark's region, one player and one follower. */
    public static final ResourceLocation EMERGENCY = ApocArk.id("emergency");
    /** The action posted as a {@link PlayerActionEvent} before a launch, so other mods can refuse it. */
    public static final ResourceLocation LAUNCH_ACTION = ApocArk.id("launch_pod");
    /** Who issues the travel permit for the drop. */
    public static final ResourceLocation ISSUER = ApocArk.id("landing_pod");

    static final int BATCH = 4, MAX_BATCHES = 6;
    /** Columns this close to the region's edge are not tried. */
    static final int MARGIN = 32;
    static final int MIN_SHOT = 40, MAX_WAIT = 600;
    static final int SHOT_IN = 15, SHOT_HOLD = 60, SHOT_OUT = 15;
    static final int COVER_IN = 15, COVER_HOLD = 20, COVER_OUT = 20;
    static final int PERMIT_TICKS = 200;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_landing", Comparator.comparingLong(ChunkPos::toLong), MAX_WAIT + 200);

    private static final Map<UUID, Launch> LAUNCHES = new HashMap<>();

    private PodLaunches() {}

    private static final class Launch {
        final UUID player;
        final ResourceLocation pod;
        final long started;
        final List<ChunkPos> loading = new ArrayList<>();
        int batches;
        @Nullable BlockPos site;
        long dropAt = -1;
        long shotUntil;

        Launch(UUID player, ResourceLocation pod, long started) {
            this.player = player;
            this.pod = pod;
            this.started = started;
        }
    }

    /** Whether {@code player} has a pod on its way. */
    public static boolean launching(ServerPlayer player) {
        return LAUNCHES.containsKey(player.getUUID());
    }

    /**
     * Launches {@code player}'s pod, if they are aboard and nobody refuses it. False, with a line on their action bar,
     * if it did not launch.
     */
    public static boolean launch(ServerPlayer player, ResourceLocation pod) {
        if (launching(player)) return refuse(player, Component.translatable("apoc_ark.pod.busy"));
        if (!player.level().dimension().equals(ArkDimension.key())) return refuse(player, Component.translatable("apoc_ark.pod.not_aboard"));
        if (surface(player.server) == null) return refuse(player, Component.translatable("apoc_ark.pod.no_surface"));
        PlayerActionEvent check = PlayerActionEvent.check(player, LAUNCH_ACTION);
        if (check.isCanceled()) {
            Component reason = check.reason();
            return refuse(player, reason != null ? reason : Component.translatable("apoc_ark.pod.refused"));
        }
        Launch launch = new Launch(player.getUUID(), pod, player.server.getTickCount());
        LAUNCHES.put(launch.player, launch);
        player.displayClientMessage(Component.translatable("apoc_ark.pod.launching"), true);
        playShot(player, launch);
        return true;
    }

    private static boolean refuse(ServerPlayer player, Component why) {
        player.displayClientMessage(why, true);
        return false;
    }

    private static @Nullable ServerLevel surface(MinecraftServer server) {
        return server.getLevel(ArkConfig.ship().surface());
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (LAUNCHES.isEmpty()) return;
        MinecraftServer server = event.getServer();
        ServerLevel surface = surface(server);
        long now = server.getTickCount();
        for (Launch launch : List.copyOf(LAUNCHES.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(launch.player);
            if (player == null || !player.isAlive() || surface == null || !player.level().dimension().equals(ArkDimension.key())) {
                end(launch, surface, player, Component.translatable("apoc_ark.pod.aborted"));
            } else if (launch.dropAt >= 0) {
                if (now >= launch.dropAt) land(launch, surface, player);
            } else {
                search(launch, surface, player.getRandom());
                if (launch.site == null && ((launch.loading.isEmpty() && launch.batches >= MAX_BATCHES) || now - launch.started > MAX_WAIT)) {
                    end(launch, surface, player, Component.translatable("apoc_ark.pod.no_site"));
                } else if (launch.site != null && now - launch.started >= MIN_SHOT) {
                    launch.dropAt = now + COVER_IN;
                    ScreenFx.cover(player, ScreenCover.white(COVER_IN, COVER_HOLD, COVER_OUT));
                    playShot(player, launch);
                } else if (now >= launch.shotUntil) {
                    playShot(player, launch);
                }
            }
        }
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        LAUNCHES.clear();
    }

    /** Looks at the chunks that have loaded; when none are left to wait for, asks for more. */
    private static void search(Launch launch, ServerLevel surface, RandomSource random) {
        for (Iterator<ChunkPos> it = launch.loading.iterator(); it.hasNext() && launch.site == null; ) {
            ChunkPos pos = it.next();
            LevelChunk chunk = surface.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) continue;
            it.remove();
            surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
            launch.site = LandingSites.find(chunk, random).orElse(null);
        }
        if (launch.site != null) {
            releaseTickets(launch, surface);
        } else if (launch.loading.isEmpty() && launch.batches < MAX_BATCHES) {
            launch.batches++;
            RegionPos region = ArkConfig.ship().region();
            int span = Math.max(1, RegionPos.sizeBlocks() - 2 * MARGIN);
            for (int i = 0; i < BATCH; i++) {
                ChunkPos pos = new ChunkPos(new BlockPos(region.minBlockX() + MARGIN + random.nextInt(span), 0,
                        region.minBlockZ() + MARGIN + random.nextInt(span)));
                if (launch.loading.contains(pos)) continue;
                launch.loading.add(pos);
                surface.getChunkSource().addRegionTicket(TICKET, pos, 0, pos);
            }
        }
    }

    private static void land(Launch launch, ServerLevel surface, ServerPlayer player) {
        LAUNCHES.remove(launch.player);
        BlockPos site = launch.site;
        if (site == null) return;
        TravelPermit.grant(player, surface.dimension(), PERMIT_TICKS, ISSUER);
        player.teleportTo(surface, site.getX() + 0.5, site.getY(), site.getZ() + 0.5, Set.of(), player.getYRot(), 0);
        if (player.level() != surface) {
            CameraShots.stop(player);
            player.displayClientMessage(Component.translatable("apoc_ark.pod.refused"), true);
            return;
        }
        player.resetFallDistance();
        NeoForge.EVENT_BUS.post(new PodLandingEvent(player, site, launch.pod));
    }

    /** Calls a launch off: the camera comes back and the player is told why. */
    private static void end(Launch launch, @Nullable ServerLevel surface, @Nullable ServerPlayer player, Component why) {
        LAUNCHES.remove(launch.player);
        if (surface != null) releaseTickets(launch, surface);
        if (player != null) {
            CameraShots.stop(player);
            player.displayClientMessage(why, true);
        }
    }

    private static void releaseTickets(Launch launch, ServerLevel surface) {
        for (ChunkPos pos : launch.loading) surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
        launch.loading.clear();
    }

    /** The pod sealing: from behind and above the player, looking at them. Sent again to hold it. */
    private static void playShot(ServerPlayer player, Launch launch) {
        Vec3 eyes = player.getEyePosition();
        Vec3 behind = Vec3.directionFromRotation(0, player.getYRot()).scale(-3).add(0, 1.2, 0);
        CameraShot shot = CameraShot.of(CameraPoint.world(CameraShots.reach(player.level(), eyes, eyes.add(behind))), CameraPoint.eyes(player))
                .timing(SHOT_IN, SHOT_HOLD, SHOT_OUT)
                .letterbox()
                .cinema();
        CameraShots.play(player, shot);
        launch.shotUntil = player.server.getTickCount() + SHOT_IN + SHOT_HOLD - 5L;
    }
}
