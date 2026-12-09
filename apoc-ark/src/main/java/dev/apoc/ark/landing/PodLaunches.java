package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.CameraShots;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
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
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Landing pods on their way down. Two kinds in M1:
 *
 * <ul>
 *   <li>The emergency pod ({@link #launch}): a random site anywhere in the landing area round the ark's anchor
 *   ({@link LandingArea}), always available.</li>
 *   <li>The standard pod ({@link #launchStandard}): the player picks a point on the map (the pod screen); it needs the
 *   pod bay working, and the point inside the landing area on ground apoc-map has surveyed. The site is the standable
 *   column nearest the point, within {@value #NEAR} blocks and inside the area.</li>
 * </ul>
 *
 * A launch, from aboard, goes:
 *
 * <ol>
 *   <li>The pod seals: a camera shot from behind the player (letterbox, film grade, controls locked) while the site is
 *   found. Chunks are loaded in the background: for the emergency pod a few random ones in the area at a time
 *   ({@value #BATCH}, up to {@value #MAX_BATCHES} times), the first standable column ({@link LandingSites}) being the
 *   site; for the standard pod those around the point. The site's chunk stays loaded until the drop. The shot is sent
 *   again until the site is ready, so a slow server only lengthens it; after {@value #MAX_WAIT} ticks, or with no site
 *   to be had, the launch is called off and the player stays aboard.</li>
 *   <li>The drop: once there is a site and the shot has run at least {@value #MIN_SHOT} ticks, the screen fades to white
 *   (the clouds). When it is full the site is checked again (water may have run onto it) and the launch asked for again
 *   (the player may have been downed meanwhile), and for the standard pod the pod bay: a spoilt site sends the search
 *   on, a refusal or a pod bay out of action calls the launch off. Otherwise the player gets a {@link TravelPermit}
 *   and goes down; the white stays over the change of dimension (apoc-fx #78) and fades out on the ground.</li>
 *   <li>Landed: the lib's {@link LandingEvent}, where apoc-raid starts the sortie.</li>
 * </ol>
 *
 * Either kind lands only inside the surface's world border too ({@link #landable}).
 *
 * Followers come along by the companion rules. Someone who dies, logs out or leaves the ark before the drop is not
 * launched.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodLaunches {
    /** The emergency pod: a random site in the landing area, one player and one follower. */
    public static final ResourceLocation EMERGENCY = ApocArk.id("emergency");
    /** The standard pod: a site the player picks on the map, in the landing area. */
    public static final ResourceLocation STANDARD = ApocArk.id("standard");
    /** The action posted as a {@link PlayerActionEvent} before a launch, so other mods can refuse it. */
    public static final ResourceLocation LAUNCH_ACTION = ApocArk.id("launch_pod");
    /** Who issues the travel permit for the drop. */
    public static final ResourceLocation ISSUER = ApocArk.id("landing_pod");

    static final int BATCH = 4, MAX_BATCHES = 6;
    /**
     * The emergency pod picks its chunks round columns at least this far inside the landing area's edge (or a quarter of
     * its radius, if less); a site is never outside the area either way.
     */
    static final int MARGIN = 32;
    /** How far from the picked point a standard pod may set its player down. */
    public static final int NEAR = 12;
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
        /** The standard pod's point, or null for a random site. */
        final @Nullable BlockPos pick;
        final long started;
        /** Chunks asked for and not looked at yet, each holding a ticket. */
        final List<ChunkPos> loading = new ArrayList<>();
        int batches;
        @Nullable BlockPos site;
        /** The site's chunk, which keeps its ticket until the drop. */
        @Nullable ChunkPos siteChunk;
        /** The standard pod's chunks near its point that apoc-map has surveyed: the only ones it loads or lands in. */
        final Set<ChunkPos> surveyedNear = new HashSet<>();
        long dropAt = -1;
        long shotUntil;

        Launch(UUID player, ResourceLocation pod, @Nullable BlockPos pick, long started) {
            this.player = player;
            this.pod = pod;
            this.pick = pick;
            this.started = started;
        }

        int maxBatches() {
            return pick != null ? 1 : MAX_BATCHES;
        }

        Set<ChunkPos> tickets() {
            Set<ChunkPos> held = new HashSet<>(loading);
            if (siteChunk != null) held.add(siteChunk);
            return held;
        }
    }

    /** Whether {@code player} has a pod on its way. */
    public static boolean launching(ServerPlayer player) {
        return LAUNCHES.containsKey(player.getUUID());
    }

    /** Where {@code player}'s pod is headed, once a site is found. */
    public static Optional<BlockPos> site(ServerPlayer player) {
        Launch launch = LAUNCHES.get(player.getUUID());
        return launch == null ? Optional.empty() : Optional.ofNullable(launch.site);
    }

    /** The surface chunks {@code player}'s launch keeps loaded (ticket {@code apoc_ark_landing}); for GameTests and debugging. */
    public static Set<ChunkPos> ticketChunks(ServerPlayer player) {
        Launch launch = LAUNCHES.get(player.getUUID());
        return launch == null ? Set.of() : launch.tickets();
    }

    /**
     * Launches {@code player}'s emergency pod (or another kind with a random site), if they are aboard and nobody
     * refuses it. False, with a line on their action bar, if it did not launch.
     */
    public static boolean launch(ServerPlayer player, ResourceLocation pod) {
        return start(player, pod, null);
    }

    /**
     * Launches {@code player}'s standard pod for the point {@code x, z}: false, with a line on their action bar, unless
     * the pod bay works, the point is in the landing area and its chunk has been surveyed (the map showed it), and the
     * launch would go ahead as {@link #launch} does.
     */
    public static boolean launchStandard(ServerPlayer player, int x, int z) {
        MinecraftServer server = player.server;
        ServerLevel surface = surface(server);
        if (!ArkQuery.get().moduleAvailable(server, ArkQueryImpl.POD_BAY)) return refuse(player, Component.translatable("apoc_ark.pod.bay_down"));
        BlockPos pick = new BlockPos(x, 0, z);
        boolean landable = LandingArea.current(server).map(a -> a.contains(pick)).orElse(false)
                && (surface == null || surface.getWorldBorder().isWithinBounds(pick));
        if (!landable) return refuse(player, Component.translatable("apoc_ark.pod.outside_area"));
        if (surface != null && !TerrainSummary.surveyed(surface, new ChunkPos(pick))) return refuse(player, Component.translatable("apoc_ark.pod.not_surveyed"));
        return start(player, STANDARD, pick);
    }

    private static boolean start(ServerPlayer player, ResourceLocation pod, @Nullable BlockPos pick) {
        if (launching(player)) return refuse(player, Component.translatable("apoc_ark.pod.busy"));
        if (!player.level().dimension().equals(ArkDimension.key())) return refuse(player, Component.translatable("apoc_ark.pod.not_aboard"));
        if (surface(player.server) == null) return refuse(player, Component.translatable("apoc_ark.pod.no_surface"));
        Component refused = refusal(player);
        if (refused != null) return refuse(player, refused);
        Launch launch = new Launch(player.getUUID(), pod, pick, player.server.getTickCount());
        LAUNCHES.put(launch.player, launch);
        player.displayClientMessage(Component.translatable("apoc_ark.pod.launching"), true);
        playShot(player, launch);
        return true;
    }

    /** Why another mod refuses the launch now (a downed player, a safe zone), or null if nobody does. */
    private static @Nullable Component refusal(ServerPlayer player) {
        PlayerActionEvent check = PlayerActionEvent.check(player, LAUNCH_ACTION);
        if (!check.isCanceled()) return null;
        Component reason = check.reason();
        return reason != null ? reason : Component.translatable("apoc_ark.pod.refused");
    }

    private static boolean refuse(ServerPlayer player, Component why) {
        player.displayClientMessage(why, true);
        return false;
    }

    /** Where a pod may set someone down: in the landing area, and inside the surface's world border. */
    public static Predicate<BlockPos> landable(LandingArea area, WorldBorder border) {
        return p -> area.contains(p) && border.isWithinBounds(p);
    }

    static @Nullable ServerLevel surface(MinecraftServer server) {
        return server.getLevel(ArkConfig.ship().surface());
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (LAUNCHES.isEmpty()) return;
        MinecraftServer server = event.getServer();
        ServerLevel surface = surface(server);
        LandingArea area = LandingArea.current(server).orElse(null);
        long now = server.getTickCount();
        for (Launch launch : List.copyOf(LAUNCHES.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(launch.player);
            if (player == null || !player.isAlive() || surface == null || area == null || !player.level().dimension().equals(ArkDimension.key())) {
                end(launch, surface, player, Component.translatable("apoc_ark.pod.aborted"));
            } else if (launch.dropAt >= 0) {
                if (now >= launch.dropAt) drop(launch, surface, player);
            } else {
                search(launch, surface, area, player.getRandom());
                if (launch.site == null && ((launch.loading.isEmpty() && launch.batches >= launch.maxBatches()) || now - launch.started > MAX_WAIT)) {
                    end(launch, surface, player, Component.translatable(launch.pick != null ? "apoc_ark.pod.no_site_near" : "apoc_ark.pod.no_site"));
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
    private static void search(Launch launch, ServerLevel surface, LandingArea area, RandomSource random) {
        if (launch.pick != null) {
            searchNear(launch, surface, area, launch.pick);
            return;
        }
        for (Iterator<ChunkPos> it = launch.loading.iterator(); it.hasNext() && launch.site == null; ) {
            ChunkPos pos = it.next();
            LevelChunk chunk = surface.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) continue;
            it.remove();
            Optional<BlockPos> site = LandingSites.find(chunk, random, landable(area, surface.getWorldBorder()));
            if (site.isPresent()) {
                launch.site = site.get();
                launch.siteChunk = pos;
            } else {
                surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
            }
        }
        if (launch.site != null) {
            releaseLoading(launch, surface);
        } else if (launch.loading.isEmpty() && launch.batches < MAX_BATCHES) {
            launch.batches++;
            int margin = Math.min(MARGIN, area.radius() / 4);
            int span = 2 * (area.radius() - margin) + 1;
            for (int i = 0; i < BATCH; i++) {
                ChunkPos pos = new ChunkPos(new BlockPos(area.minX() + margin + random.nextInt(span), 0,
                        area.minZ() + margin + random.nextInt(span)));
                // A chunk past the world border would be generated for nothing.
                if (launch.loading.contains(pos) || !surface.getWorldBorder().isWithinBounds(pos.getMiddleBlockPosition(0))) continue;
                hold(launch, surface, pos);
            }
        }
    }

    /**
     * The standard pod: loads the surveyed chunks within {@value #NEAR} blocks of the point, then takes the nearest
     * standable column in them. Landing only on surveyed ground, it never generates a chunk; a chunk not surveyed yet
     * is left out even if it exists.
     */
    private static void searchNear(Launch launch, ServerLevel surface, LandingArea area, BlockPos pick) {
        if (launch.batches == 0) {
            launch.batches = 1;
            launch.surveyedNear.clear();
            ChunkPos from = new ChunkPos(pick.offset(-NEAR, 0, -NEAR)), to = new ChunkPos(pick.offset(NEAR, 0, NEAR));
            for (int cx = from.x; cx <= to.x; cx++) {
                for (int cz = from.z; cz <= to.z; cz++) {
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    if (!TerrainSummary.surveyed(surface, chunk)) continue;
                    launch.surveyedNear.add(chunk);
                    hold(launch, surface, chunk);
                }
            }
            return;
        }
        for (ChunkPos pos : launch.loading) {
            if (surface.getChunkSource().getChunkNow(pos.x, pos.z) == null) return;
        }
        Predicate<BlockPos> landable = landable(area, surface.getWorldBorder());
        Optional<BlockPos> site = LandingSites.nearest(surface, pick, NEAR, p -> landable.test(p) && launch.surveyedNear.contains(new ChunkPos(p)));
        if (site.isPresent()) {
            launch.site = site.get();
            launch.siteChunk = new ChunkPos(site.get());
            launch.loading.remove(launch.siteChunk);
        }
        releaseLoading(launch, surface);
    }

    private static void hold(Launch launch, ServerLevel surface, ChunkPos pos) {
        launch.loading.add(pos);
        surface.getChunkSource().addRegionTicket(TICKET, pos, 0, pos);
    }

    /** The screen is white: checks the site and the launch once more, then sends the player down. */
    private static void drop(Launch launch, ServerLevel surface, ServerPlayer player) {
        BlockPos site = launch.site;
        if (site == null || !LandingSites.standable(surface, site.below())) {
            // Spoilt while the pod sealed (water ran onto it, someone built there): look again, still aboard.
            releaseSite(launch, surface);
            if (launch.pick != null) launch.batches = 0;
            launch.dropAt = -1;
            playShot(player, launch);
            return;
        }
        // The pod bay may have been put out of action while the pod sealed (module damage, M3a).
        if (launch.pod.equals(STANDARD) && !ArkQuery.get().moduleAvailable(player.server, ArkQueryImpl.POD_BAY)) {
            end(launch, surface, player, Component.translatable("apoc_ark.pod.bay_down"));
            return;
        }
        Component refused = refusal(player);
        if (refused != null) {
            end(launch, surface, player, refused);
            return;
        }
        LAUNCHES.remove(launch.player);
        TravelPermit.grant(player, surface.dimension(), PERMIT_TICKS, ISSUER);
        player.teleportTo(surface, site.getX() + 0.5, site.getY(), site.getZ() + 0.5, Set.of(), player.getYRot(), 0);
        // The teleport put the player's own ticket on the chunk; the pod's can go.
        releaseSite(launch, surface);
        if (player.level() != surface) {
            CameraShots.stop(player);
            player.displayClientMessage(Component.translatable("apoc_ark.pod.refused"), true);
            return;
        }
        player.resetFallDistance();
        NeoForge.EVENT_BUS.post(new LandingEvent(player, site, launch.pod));
    }

    /** Calls a launch off: the camera comes back and the player is told why. */
    private static void end(Launch launch, @Nullable ServerLevel surface, @Nullable ServerPlayer player, Component why) {
        LAUNCHES.remove(launch.player);
        if (surface != null) {
            releaseLoading(launch, surface);
            releaseSite(launch, surface);
        }
        if (player != null) {
            CameraShots.stop(player);
            player.displayClientMessage(why, true);
        }
    }

    private static void releaseLoading(Launch launch, ServerLevel surface) {
        for (ChunkPos pos : launch.loading) surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, pos);
        launch.loading.clear();
    }

    private static void releaseSite(Launch launch, ServerLevel surface) {
        if (launch.siteChunk != null) surface.getChunkSource().removeRegionTicket(TICKET, launch.siteChunk, 0, launch.siteChunk);
        launch.siteChunk = null;
        launch.site = null;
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
