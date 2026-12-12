package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.service.PickupQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The ferry's berth aboard ({@link ArkPoint#BERTH}, a {@value #SIDE} by {@value #SIDE} square), and going down from it
 * (#222). A ferry stands there. Someone picks where to at the ferry desk, the camp under the ark or a safehouse that is
 * on; {@link #COUNTDOWN} ticks later everyone who stands on the berth goes, for free, whoever picked: not in squads,
 * and whoever has stepped off stays. Each is asked for as a pod launch is ({@link PodLaunches#LAUNCH_ACTION}); one
 * refused stays. They watch themselves take off ({@link FerryTakeOff}), and whoever is still in their seat as the
 * screen goes white is set down; one who has logged out, died or been teleported away meanwhile is not.
 *
 * <p>They are set down on the pad there ({@link PickupQuery}), a block each, aboard a ferry that stands there for a moment
 * before it flies off, or beside it once that is full; and watch themselves arrive ({@link FerryArrival}). One that has
 * come there for a pickup does for both. With no pad it is where a pod would come down: at the camp, or by the
 * safehouse's generator. The ferry at the berth flies off meanwhile, and comes back; nobody leaves while it is away.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class FerryBerth {
    /** Going to a safehouse that is on; to the camp is {@link PodLaunches#CAMP}. */
    public static final ResourceLocation SAFEHOUSE = ApocArk.id("safehouse");
    /** How far from a safehouse's generator it sets people down, when that has no pad. */
    public static final int SAFEHOUSE_NEAR = 4;
    /** Ticks from picking where to until it leaves. */
    public static final int COUNTDOWN = 100;
    private static final int RADIUS = 3, SIDE = 2 * RADIUS + 1;
    /** How much longer it waits for the ground to load there before it gives up. */
    private static final int MAX_WAIT = 600;
    /** Ticks the ferry stands on the pad it has brought people to, once they have their controls back, and takes to come down to its berth again. */
    private static final int STANDS = 120, BACK_IN = 160;
    /** How far below the berth's floor and above it someone still stands on it. */
    private static final double BELOW = 1, ABOVE = 2.5;

    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_ark_ferry", Comparator.comparingLong(ChunkPos::toLong), MAX_WAIT + 400);

    /** The way down under way; null while there is none. */
    private static @Nullable Trip trip;
    /** Where a ferry is berthed, and whether it has flown off from there since. */
    private static @Nullable GlobalPos berthed;
    private static boolean away;
    private static @Nullable PickupQuery testPads;

    private FerryBerth() {}

    /** Going to the camp ({@link PodLaunches#CAMP}) or to the safehouse ({@link #SAFEHOUSE}) whose generator stands at {@code target}. */
    private static final class Trip {
        final ResourceLocation to;
        final BlockPos target;
        final Component name;
        final long leavesAt;
        /** The surface chunks it holds loaded. */
        final Set<ChunkPos> held = new HashSet<>();
        /** Once it has left: who is aboard, and since when. */
        final List<UUID> aboard = new ArrayList<>();
        long leftAt = -1;
        /** The beacon of the pad they are set down on, if any; the way the ferry there faces; and whether it is this one that brings it. */
        @Nullable BlockPos pad;
        Direction facing = Direction.NORTH;
        boolean brings;

        Trip(ResourceLocation to, BlockPos target, Component name, long leavesAt) {
            this.to = to;
            this.target = target;
            this.name = name;
            this.leavesAt = leavesAt;
        }

        boolean safehouse() {
            return to.equals(SAFEHOUSE);
        }

        int reach() {
            return safehouse() ? SAFEHOUSE_NEAR : PodLaunches.CAMP_NEAR;
        }
    }

    // ---- The ferry at the berth.

    /** The berth's middle, where a ferry stands, with the way it faces; empty with no hull, or one that has no berth. */
    public static Optional<ArkState.Spot> berth(MinecraftServer server) {
        ArkState state = ArkState.get(server);
        return ArkDimension.level(server) != null && state.placedIn(ArkDimension.key()) ? state.spot(ArkPoint.BERTH) : Optional.empty();
    }

    /** Sees that a ferry stands at the berth, or is on its way back to it. */
    private static void keepBerthed(MinecraftServer server) {
        ArkState.Spot berth = berth(server).orElse(null);
        GlobalPos at = berth == null ? null : GlobalPos.of(ArkDimension.key(), berth.pos().below());
        if (!Objects.equals(at, berthed)) {
            if (berthed != null) Ferries.dismiss(berthed);
            berthed = at;
            away = false;
        }
        if (at == null || Ferries.visiting(at).isPresent()) return;
        ServerLevel ark = ArkDimension.level(server);
        long now = ark.getGameTime();
        Ferries.visit(ark, at.pos(), berth.yaw(), FerryFlight.coming(now, away ? now + BACK_IN : now));
        away = false;
    }

    /** Whether the ferry stands at the berth. */
    private static boolean there(MinecraftServer server) {
        if (berthed == null) return false;
        long now = ArkDimension.level(server).getGameTime();
        return Ferries.visiting(berthed).filter(f -> f.leaves() == FerryFlight.STAYS && f.down() <= now).isPresent();
    }

    /** Who stands on the berth. */
    private static List<ServerPlayer> onBerth(MinecraftServer server) {
        ArkState.Spot berth = berth(server).orElse(null);
        if (berth == null) return List.of();
        Vec3 middle = Vec3.atBottomCenterOf(berth.pos());
        double reach = RADIUS + 0.5;
        return ArkDimension.level(server).players().stream().filter(p -> p.isAlive() && !p.isSpectator()
                && Math.abs(p.getX() - middle.x) <= reach && Math.abs(p.getZ() - middle.z) <= reach
                && p.getY() >= middle.y - BELOW && p.getY() <= middle.y + ABOVE).toList();
    }

    // ---- Going down.

    /**
     * {@code player} sends the ferry to the camp ({@link PodLaunches#CAMP}), or to the safehouse ({@link #SAFEHOUSE})
     * whose generator stands at {@code target}: it leaves in {@link #COUNTDOWN} ticks. False, with a line on their
     * action bar, if it does not.
     */
    public static boolean depart(ServerPlayer player, ResourceLocation to, BlockPos target) {
        MinecraftServer server = player.server;
        ServerLevel surface = PodLaunches.surface(server);
        LandingArea area = LandingArea.current(server).orElse(null);
        Component name = name(server, to, target);
        Component no = berth(server).isEmpty() ? Component.translatable("apoc_ark.ferry.no_berth")
                : surface == null || area == null ? Component.translatable("apoc_ark.pod.no_surface")
                : name == null ? Component.translatable("apoc_ark.pod.safehouse_down")
                : trip != null ? Component.translatable("apoc_ark.ferry.busy")
                : !there(server) ? Component.translatable("apoc_ark.ferry.away")
                : PodLaunches.refusal(player);
        if (no != null) {
            player.displayClientMessage(no, true);
            return false;
        }
        trip = new Trip(to, to.equals(SAFEHOUSE) ? target : new BlockPos(area.centerX(), 0, area.centerZ()), name, server.getTickCount() + COUNTDOWN);
        hold(surface, trip, trip.target, trip.reach());
        pad(surface, trip).ifPresent(p -> hold(surface, trip, p.beacon(), p.radius()));
        player.displayClientMessage(leavingIn(trip, COUNTDOWN), true);
        return true;
    }

    /** What the place is called; null for a safehouse that is not on, or not under the ark. */
    private static @Nullable Component name(MinecraftServer server, ResourceLocation to, BlockPos target) {
        if (to.equals(PodLaunches.CAMP)) return Component.translatable("apoc_ark.pod_screen.camp_marker");
        int index = to.equals(SAFEHOUSE) ? Safehouses.underTheArk(server).indexOf(target) : -1;
        return index < 0 ? null : Component.translatable("apoc_ark.pod_screen.safehouse", index + 1);
    }

    private static Component leavingIn(Trip trip, long ticks) {
        return Component.translatable("apoc_ark.ferry.leaving_in", (ticks + 19) / 20, trip.name);
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        keepBerthed(server);
        if (trip == null) return;
        long now = server.getTickCount();
        if (trip.leftAt >= 0) {
            int tick = (int) (now - trip.leftAt);
            if (tick >= FerryTakeOff.OVER) setDown(server, trip);
            else Ferries.ferry(berthed).ifPresent(ferry -> FerryTakeOff.tick(ferry, passengers(server, trip, tick), tick));
        } else if (now >= trip.leavesAt) {
            leave(server, trip, now);
        } else if ((trip.leavesAt - now) % 20 == 0) {
            onBerth(server).forEach(p -> p.displayClientMessage(leavingIn(trip, trip.leavesAt - now), true));
        }
    }

    /** The countdown is over: takes everyone on the berth, once the ground there has loaded. */
    private static void leave(MinecraftServer server, Trip trip, long now) {
        ServerLevel surface = PodLaunches.surface(server);
        LandingArea area = LandingArea.current(server).orElse(null);
        if (surface == null || area == null || name(server, trip.to, trip.target) == null) {
            callOff(server, Component.translatable("apoc_ark.pod.safehouse_down"));
            return;
        }
        boolean waits = trip.held.stream().anyMatch(c -> surface.getChunkSource().getChunkNow(c.x, c.z) == null);
        if (waits && now - trip.leavesAt <= MAX_WAIT) return;
        List<ServerPlayer> going = new ArrayList<>();
        for (ServerPlayer player : onBerth(server)) {
            Component refused = PodLaunches.refusal(player);
            if (refused != null) player.displayClientMessage(refused, true);
            else going.add(player);
        }
        if (!going.isEmpty()) trip.facing = going.getFirst().getDirection();
        if (waits || going.isEmpty() || places(surface, area, trip, going.size()).isEmpty()) {
            callOff(server, going.isEmpty() ? null : Component.translatable("apoc_ark.ferry.no_site"));
            return;
        }
        for (ServerPlayer player : going) trip.aboard.add(player.getUUID());
        trip.leftAt = now + 1;
        long time = ArkDimension.level(server).getGameTime() + 1;
        if (berthed != null) Ferries.takeOff(berthed, time, time + FerryTakeOff.LIFTS_OFF);
        away = true;
    }

    /** Those still aboard, {@code tick} ticks after it has left: from when they sit, those in their seats. */
    private static List<ServerPlayer> passengers(MinecraftServer server, Trip trip, int tick) {
        return trip.aboard.stream().map(server.getPlayerList()::getPlayer)
                .filter(p -> p != null && p.isAlive() && (tick > FerryTakeOff.SITS ? p.getVehicle() instanceof FerrySeat : p.level().dimension().equals(ArkDimension.key()))).toList();
    }

    /** The passengers' screens are white: down they go, and a ferry stands on the pad there. */
    private static void setDown(MinecraftServer server, Trip trip) {
        ServerLevel surface = PodLaunches.surface(server);
        LandingArea area = LandingArea.current(server).orElse(null);
        List<ServerPlayer> passengers = passengers(server, trip, FerryTakeOff.OVER);
        // It may look different there by now; and the ark may have set off meanwhile.
        boolean underWay = Voyages.underWay(server);
        List<BlockPos> places = surface == null || area == null || underWay ? List.of() : places(surface, area, trip, passengers.size());
        if (places.isEmpty()) {
            passengers.forEach(ServerPlayer::stopRiding);
            callOff(server, passengers.isEmpty() ? null : Component.translatable(underWay ? "apoc_ark.voyage.no_deploy" : "apoc_ark.ferry.no_site"));
            return;
        }
        // First the ferry, so they have a floor to stand on.
        if (trip.pad != null && trip.brings) Ferries.bring(surface, trip.pad, trip.facing.toYRot(), passengers.stream().map(ServerPlayer::getUUID).toList(), STANDS);
        for (int i = 0; i < passengers.size(); i++) {
            ServerPlayer player = passengers.get(i);
            BlockPos place = places.get(i);
            // To the ramp.
            if (trip.pad != null) player.setYRot(trip.facing.getOpposite().toYRot());
            if (!PodLaunches.bringDown(player, surface, place)) continue;
            if (trip.pad != null && Ferries.stands(GlobalPos.of(surface.dimension(), trip.pad), surface.getGameTime())) FerryArrival.show(player, trip.pad, trip.facing);
            NeoForge.EVENT_BUS.post(new LandingEvent(player, place, trip.to));
            Milestones.grant(player, ArkMilestones.FERRY);
            if (trip.safehouse()) Milestones.grant(player, ArkMilestones.SAFEHOUSE);
        }
        end(server);
    }

    private static void callOff(MinecraftServer server, @Nullable Component why) {
        if (why != null) onBerth(server).forEach(p -> p.displayClientMessage(why, true));
        end(server);
    }

    private static void end(MinecraftServer server) {
        ServerLevel surface = PodLaunches.surface(server);
        if (surface != null) trip.held.forEach(c -> surface.getChunkSource().removeRegionTicket(TICKET, c, 0, c));
        trip = null;
    }

    private static void hold(ServerLevel surface, Trip trip, BlockPos round, int reach) {
        ChunkPos from = new ChunkPos(round.offset(-reach, 0, -reach)), to = new ChunkPos(round.offset(reach, 0, reach));
        ChunkPos.rangeClosed(from, to).filter(trip.held::add).forEach(c -> surface.getChunkSource().addRegionTicket(TICKET, c, 0, c));
    }

    // ---- Where they are set down.

    /** For the GameTests (there is no apoc-raid there): these pads instead of its own; null to take them away. */
    public static void setTestPads(@Nullable PickupQuery pads) {
        testPads = pads;
    }

    /** The pad to land on: the nearest of the camp's, or of the safehouse's. */
    private static Optional<PickupQuery.Pad> pad(ServerLevel surface, Trip trip) {
        return (testPads != null ? testPads : PickupQuery.get()).pads(surface).stream()
                .filter(p -> trip.safehouse() ? Safehouses.query().at(surface, p.beacon()).filter(s -> s.generator().equals(trip.target)).isPresent()
                        : Math.abs(p.beacon().getX() - trip.target.getX()) <= trip.reach() && Math.abs(p.beacon().getZ() - trip.target.getZ()) <= trip.reach())
                .min(Comparator.comparingDouble(p -> p.beacon().atY(0).distSqr(trip.target.atY(0))));
    }

    /**
     * A place each for {@code count} people: on the pad, aboard the ferry and then beside it; with no pad, or no room on
     * it, where a pod would come down. They share only when there are more people than places; empty if there is none.
     * It also settles on which pad that is, and whether a ferry is to be brought there.
     */
    private static List<BlockPos> places(ServerLevel surface, LandingArea area, Trip trip, int count) {
        List<BlockPos> free = new ArrayList<>();
        trip.pad = null;
        pad(surface, trip).filter(p -> surface.hasChunksAt(p.beacon().offset(-p.radius(), 0, -p.radius()), p.beacon().offset(p.radius(), 0, p.radius()))).ifPresent(p -> {
            Optional<Direction> there = Ferries.holding(GlobalPos.of(surface.dimension(), p.beacon()));
            there.ifPresent(facing -> trip.facing = facing);
            FerryHull.seats(p.beacon(), trip.facing).stream()
                    .filter(seat -> surface.noBlockCollision(null, EntityType.PLAYER.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(seat)))).forEach(free::add);
            BlockPos.betweenClosedStream(p.beacon().offset(-p.radius(), 0, -p.radius()), p.beacon().offset(p.radius(), 0, p.radius())).map(BlockPos::immutable)
                    .filter(floor -> FerryHull.beside(floor, p.beacon(), trip.facing) && LandingSites.firm(surface, floor)).sorted(Comparator.comparingDouble(floor -> floor.distSqr(p.beacon())))
                    .map(BlockPos::above).forEach(free::add);
            if (!free.isEmpty()) trip.pad = p.beacon();
            trip.brings = there.isEmpty();
        });
        if (free.isEmpty()) {
            Predicate<BlockPos> landable = PodLaunches.landable(area, surface.getWorldBorder());
            Set<BlockPos> taken = new HashSet<>();
            for (int i = 0; i < count; i++) {
                Predicate<BlockPos> allowed = p -> landable.test(p) && !taken.contains(p.atY(0));
                Optional<BlockPos> site = trip.safehouse() ? LandingSites.inSightOf(surface, trip.target, SAFEHOUSE_NEAR, allowed)
                        : LandingSites.camp(surface, trip.target, PodLaunches.CAMP_NEAR, allowed);
                if (site.isEmpty()) break;
                free.add(site.get());
                taken.add(site.get().atY(0));
            }
        }
        List<BlockPos> places = new ArrayList<>();
        for (int i = 0; i < count && !free.isEmpty(); i++) places.add(free.get(i % free.size()));
        return places;
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        trip = null;
        berthed = null;
        away = false;
    }
}
