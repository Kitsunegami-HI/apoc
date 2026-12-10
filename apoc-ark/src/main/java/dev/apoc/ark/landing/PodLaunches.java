package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.Safehouses;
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
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Landing pods on their way down. Where they go (#183):
 *
 * <ul>
 *   <li>The camp right under the ark ({@link #CAMP}, {@link #launchToCamp}): free, and always available.</li>
 *   <li>A point the player picks on the map ({@link #STANDARD}, {@link #launchStandard}): uses up one drop pod
 *   ({@link ArkItems#DROP_POD}); it needs the pod bay working, and the point inside the landing area
 *   ({@link LandingArea}) on ground apoc-map has surveyed.</li>
 *   <li>A safehouse that is on ({@link #SAFEHOUSE}, {@link #launchToSafehouse}), with its generator in the landing area:
 *   free (#185).</li>
 * </ul>
 *
 * <p>A launch, from aboard, goes:
 *
 * <ol>
 *   <li>The pod seals: a camera shot from behind the player (letterbox, film grade, controls locked) while the chunks
 *   round the target load in the background and the site is found among them ({@link #site}). The site's chunk stays
 *   loaded until the drop. The shot is sent again until the site is ready, so a slow server only lengthens it; after
 *   {@value #MAX_WAIT} ticks, or with no site to be had, the launch is called off and the player stays aboard.</li>
 *   <li>The drop: once there is a site and the shot has run at least {@value #MIN_SHOT} ticks, the screen fades to white
 *   (the clouds). When it is full the site is checked again (water may have run onto it) and the launch asked for again
 *   (the player may have been downed meanwhile), and for the standard pod the pod bay and the drop pod, and whether the
 *   safehouse is still on: a spoilt site sends the search on, anything else calls the launch off. Otherwise the player gets a {@link TravelPermit} and goes
 *   down, the standard pod's drop pod used up; the white stays over the change of dimension (apoc-fx #78) and fades
 *   out on the ground.</li>
 *   <li>Landed: the lib's {@link LandingEvent}, where apoc-raid starts the sortie.</li>
 * </ol>
 *
 * All of them land only inside the surface's world border too ({@link #landable}).
 *
 * Followers come along by the companion rules. Someone who dies, logs out or leaves the ark before the drop is not
 * launched.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class PodLaunches {
    /** To the camp right under the ark: free. */
    public static final ResourceLocation CAMP = ApocArk.id("camp");
    /** The standard pod, to a point the player picks on the map, in the landing area: uses up a drop pod. */
    public static final ResourceLocation STANDARD = ApocArk.id("standard");
    /** To a safehouse that is on: free. */
    public static final ResourceLocation SAFEHOUSE = ApocArk.id("safehouse");
    /** The action posted as a {@link PlayerActionEvent} before a launch, so other mods can refuse it. */
    public static final ResourceLocation LAUNCH_ACTION = ApocArk.id("launch_pod");
    /** Who issues the travel permit for the drop. */
    public static final ResourceLocation ISSUER = ApocArk.id("landing_pod");

    /** How far from the picked point a standard pod may set its player down. */
    public static final int NEAR = 12;
    /** How far from the anchor, along x and along z, the camp may be: as far as apoc-raid's camp settles. */
    public static final int CAMP_NEAR = 8;
    /** How far from a safehouse's generator its pods land. */
    public static final int SAFEHOUSE_NEAR = 4;
    static final int MIN_SHOT = 40, MAX_WAIT = 600;
    static final int SHOT_IN = 15, SHOT_HOLD = 60, SHOT_OUT = 15;
    static final int COVER_IN = 15, COVER_HOLD = 20, COVER_OUT = 20;
    static final int PERMIT_TICKS = 200;
    /** One player's ticket, so a launch letting go of a chunk leaves it loaded for another player's bound for it too. */
    private static final TicketType<UUID> TICKET = TicketType.create("apoc_ark_landing", UUID::compareTo, MAX_WAIT + 200);

    private static final Map<UUID, Launch> LAUNCHES = new HashMap<>();

    private PodLaunches() {}

    private static final class Launch {
        final UUID player;
        final ResourceLocation pod;
        /** What it heads for: the anchor or the point picked (their y does not count), or the safehouse's generator. */
        final BlockPos target;
        final long started;
        /** The chunks round the target it lands in, once asked for; null before that. */
        @Nullable Set<ChunkPos> near;
        /** Those asked for and not looked at yet, each holding a ticket. */
        final List<ChunkPos> loading = new ArrayList<>();
        @Nullable BlockPos site;
        /** The site's chunk, which keeps its ticket until the drop. */
        @Nullable ChunkPos siteChunk;
        long dropAt = -1;
        long shotUntil;

        Launch(UUID player, ResourceLocation pod, BlockPos target, long started) {
            this.player = player;
            this.pod = pod;
            this.target = target;
            this.started = started;
        }

        boolean standard() {
            return pod.equals(STANDARD);
        }

        boolean safehouse() {
            return pod.equals(SAFEHOUSE);
        }

        int reach() {
            return standard() ? NEAR : safehouse() ? SAFEHOUSE_NEAR : CAMP_NEAR;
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

    /** How many drop pods {@code player} carries. */
    public static int dropPods(Player player) {
        return player.getInventory().countItem(ArkItems.DROP_POD.get());
    }

    /**
     * Launches {@code player}'s pod for the camp under the ark, if they are aboard and nobody refuses it. False, with a
     * line on their action bar, if it did not launch.
     */
    public static boolean launchToCamp(ServerPlayer player) {
        return start(player, CAMP, LandingArea.current(player.server).map(a -> new BlockPos(a.centerX(), 0, a.centerZ())).orElse(BlockPos.ZERO));
    }

    /**
     * Launches {@code player}'s standard pod for the point {@code x, z}: false, with a line on their action bar, unless
     * they carry a drop pod, the pod bay works, the point is in the landing area and its chunk has been surveyed (the
     * map showed it), and the launch would go ahead as {@link #launchToCamp} does.
     */
    public static boolean launchStandard(ServerPlayer player, int x, int z) {
        MinecraftServer server = player.server;
        ServerLevel surface = surface(server);
        if (!ArkQuery.get().moduleAvailable(server, ArkQueryImpl.POD_BAY)) return refuse(player, Component.translatable("apoc_ark.pod.bay_down"));
        if (dropPods(player) == 0) return refuse(player, Component.translatable("apoc_ark.pod.no_drop_pod"));
        BlockPos pick = new BlockPos(x, 0, z);
        boolean landable = LandingArea.current(server).map(a -> a.contains(pick)).orElse(false)
                && (surface == null || surface.getWorldBorder().isWithinBounds(pick));
        if (!landable) return refuse(player, Component.translatable("apoc_ark.pod.outside_area"));
        if (surface != null && !TerrainSummary.surveyed(surface, new ChunkPos(pick))) return refuse(player, Component.translatable("apoc_ark.pod.not_surveyed"));
        return start(player, STANDARD, pick);
    }

    /**
     * Launches {@code player}'s pod for the safehouse whose generator stands at {@code generator}: false, with a line on
     * their action bar, unless it is on and under the ark ({@link Safehouses#underTheArk}), and the launch would go ahead
     * as {@link #launchToCamp} does.
     */
    public static boolean launchToSafehouse(ServerPlayer player, BlockPos generator) {
        if (!Safehouses.underTheArk(player.server).contains(generator)) return refuse(player, Component.translatable("apoc_ark.pod.safehouse_down"));
        return start(player, SAFEHOUSE, generator);
    }

    private static boolean start(ServerPlayer player, ResourceLocation pod, BlockPos target) {
        if (launching(player)) return refuse(player, Component.translatable("apoc_ark.pod.busy"));
        if (!player.level().dimension().equals(ArkDimension.key())) return refuse(player, Component.translatable("apoc_ark.pod.not_aboard"));
        if (surface(player.server) == null) return refuse(player, Component.translatable("apoc_ark.pod.no_surface"));
        Component refused = refusal(player);
        if (refused != null) return refuse(player, refused);
        Launch launch = new Launch(player.getUUID(), pod, target, player.server.getTickCount());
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
                if (launch.site == null) search(launch, surface, area);
                if (launch.site == null && (launch.loading.isEmpty() || now - launch.started > MAX_WAIT)) {
                    end(launch, surface, player, Component.translatable(launch.standard() ? "apoc_ark.pod.no_site_near" : "apoc_ark.pod.no_site"));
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

    /** Asks for the chunks round the target; once they have loaded, finds the site in them. */
    private static void search(Launch launch, ServerLevel surface, LandingArea area) {
        if (launch.near == null) {
            launch.near = new HashSet<>();
            int reach = launch.reach();
            ChunkPos from = new ChunkPos(launch.target.offset(-reach, 0, -reach)), to = new ChunkPos(launch.target.offset(reach, 0, reach));
            for (int cx = from.x; cx <= to.x; cx++) {
                for (int cz = from.z; cz <= to.z; cz++) {
                    ChunkPos chunk = new ChunkPos(cx, cz);
                    // A standard pod lands only on surveyed ground, so it never generates a chunk; one not surveyed yet
                    // is left out even if it exists.
                    if (launch.standard() && !TerrainSummary.surveyed(surface, chunk)) continue;
                    launch.near.add(chunk);
                    hold(launch, surface, chunk);
                }
            }
            return;
        }
        for (ChunkPos pos : launch.loading) {
            if (surface.getChunkSource().getChunkNow(pos.x, pos.z) == null) return;
        }
        Predicate<BlockPos> landable = landable(area, surface.getWorldBorder());
        Set<ChunkPos> near = launch.near;
        site(launch, surface, p -> landable.test(p) && near.contains(new ChunkPos(p))).ifPresent(site -> {
            launch.site = site;
            launch.siteChunk = new ChunkPos(site);
            launch.loading.remove(launch.siteChunk);
        });
        releaseLoading(launch, surface);
    }

    /**
     * The site, among the columns {@code allowed}. The camp: where apoc-raid's extraction circle settles by the anchor.
     * The standard pod: the nearest standable column to the point picked. A safehouse: by its generator.
     */
    private static Optional<BlockPos> site(Launch launch, ServerLevel surface, Predicate<BlockPos> allowed) {
        if (launch.safehouse()) return LandingSites.inSightOf(surface, launch.target, SAFEHOUSE_NEAR, allowed);
        return launch.standard() ? LandingSites.nearest(surface, launch.target, NEAR, allowed)
                : LandingSites.camp(surface, launch.target, CAMP_NEAR, allowed);
    }

    /** Whether the launch's site, on {@code top}, is still one. */
    private static boolean fits(Launch launch, ServerLevel surface, BlockPos top) {
        return launch.standard() ? LandingSites.standable(surface, top) : LandingSites.firm(surface, top);
    }

    private static void hold(Launch launch, ServerLevel surface, ChunkPos pos) {
        launch.loading.add(pos);
        surface.getChunkSource().addRegionTicket(TICKET, pos, 0, launch.player);
    }

    /** The screen is white: checks the site and the launch once more, then sends the player down. */
    private static void drop(Launch launch, ServerLevel surface, ServerPlayer player) {
        BlockPos site = launch.site;
        if (site == null || !fits(launch, surface, site.below())) {
            // Spoilt while the pod sealed (water ran onto it, someone built there): look again, still aboard.
            releaseSite(launch, surface);
            launch.near = null;
            launch.dropAt = -1;
            playShot(player, launch);
            return;
        }
        // The pod bay may have been put out of action while the pod sealed (module damage, M3a).
        if (launch.standard() && !ArkQuery.get().moduleAvailable(player.server, ArkQueryImpl.POD_BAY)) {
            end(launch, surface, player, Component.translatable("apoc_ark.pod.bay_down"));
            return;
        }
        if (launch.standard() && dropPods(player) == 0) {
            end(launch, surface, player, Component.translatable("apoc_ark.pod.no_drop_pod"));
            return;
        }
        if (launch.safehouse() && !Safehouses.underTheArk(player.server).contains(launch.target)) {
            end(launch, surface, player, Component.translatable("apoc_ark.pod.safehouse_down"));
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
        if (launch.standard()) ContainerHelper.clearOrCountMatchingItems(player.getInventory(), s -> s.is(ArkItems.DROP_POD.get()), 1, false);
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
        for (ChunkPos pos : launch.loading) surface.getChunkSource().removeRegionTicket(TICKET, pos, 0, launch.player);
        launch.loading.clear();
    }

    private static void releaseSite(Launch launch, ServerLevel surface) {
        if (launch.siteChunk != null) surface.getChunkSource().removeRegionTicket(TICKET, launch.siteChunk, 0, launch.player);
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
