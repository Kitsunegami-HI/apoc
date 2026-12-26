package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingSites;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.travel.Companions;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.service.FerryDestinations;
import dev.apoc.lib.service.PickupQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The ferry berths aboard ({@link ArkPoint#BERTH}, each a {@value #SIDE} by {@value #SIDE} square, numbered as
 * {@link ArkState#berths} has them), and going down from them (#222). A ferry stands on each. Someone picks where to at a
 * ferry desk, which sends off the berth nearest it ({@link #deskBerth}), or at the panel in the ferry itself ({@link FerryDesks}): the camp under the ark or a safehouse that is
 * on; {@link #COUNTDOWN} ticks later everyone who stands on that berth goes, for free, whoever picked: not in squads,
 * and whoever has stepped off stays. Each is asked for as a pod launch is ({@link PodLaunches#LAUNCH_ACTION}); one
 * refused stays. They watch themselves take off ({@link FerryTakeOff}), and whoever is still in their seat as the
 * screen goes white is set down; one who has logged out, died or been teleported away meanwhile is not.
 *
 * <p>They are set down on the pad there ({@link PickupQuery}), a block each, aboard a ferry that stands there for a moment
 * before it flies off, or beside it once that is full; and watch themselves arrive ({@link FerryArrival}). One that has
 * come there for a pickup, or with people from another berth, does for both. With no pad it is where a pod would come
 * down: at the camp, or by the safehouse's generator. Their companions come with them ({@link Companions}). Nobody is set down where someone stands already while there is
 * room elsewhere. The berth's ferry flies off meanwhile, and comes back; nobody leaves from there while it is away.
 *
 * <p>Each berth goes its own way: one trip at a time from each, whatever the others do.
 *
 * <p>Another mod may have it go somewhere else ({@link FerryDestinations}): the same countdown and take-off, but it
 * waits for the place to be there instead of for the ground, and each is set down where that mod says, with no pad and no
 * ferry there.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class FerryBerth {
    /** Going to a safehouse that is on; to the camp is {@link PodLaunches#CAMP}. */
    public static final ResourceLocation SAFEHOUSE = ApocArk.id("safehouse");
    /** How far from a safehouse's generator it sets people down, when that has no pad. */
    public static final int SAFEHOUSE_NEAR = 4;
    /** Ticks from picking where to until it leaves. */
    public static final int COUNTDOWN = 100;
    /** Ticks from picking where to until they are set down there, if the ground there has loaded by then. */
    public static final int SETS_DOWN = COUNTDOWN + 1 + FerryTakeOff.OVER;
    /** How far a ferry desk may be from the middle of the berth it sends off, in blocks, straight: it sends off the nearest. */
    public static final int DESK_REACH = 24;
    private static final int RADIUS = 3, SIDE = 2 * RADIUS + 1;
    /** How far round where it sets someone down elsewhere it holds the ground loaded. */
    private static final int ELSEWHERE_NEAR = 16;
    /** How much longer it waits for the ground to load there before it gives up. */
    private static final int MAX_WAIT = 600;
    /** Ticks the ferry stands on the pad it has brought people to, once they have their controls back, and takes to come down to its berth again. */
    private static final int STANDS = 120, BACK_IN = 160;
    /** How far below the berth's floor and above it someone still stands on it. */
    private static final double BELOW = 1, ABOVE = 2.5;

    /** Held by each trip as its own, by its number: two of them may want the same ground. */
    private static final TicketType<Long> TICKET = TicketType.create("apoc_ark_ferry", Long::compare, MAX_WAIT + 400);

    /** The berths as the hull has them, berth 1 first. */
    private static final List<Berth> BERTHS = new ArrayList<>();
    /** How many trips there have been. */
    private static long trips;
    private static @Nullable PickupQuery testPads;

    private FerryBerth() {}

    /** A berth: where its ferry stands, whether that has flown off from there since, and the way down from there under way, if any. */
    private static final class Berth {
        final ArkState.Spot spot;
        /** Where its ferry is kept ({@link Ferries}): the block under the middle. */
        final GlobalPos ferry;
        boolean away;
        @Nullable Trip trip;

        Berth(ArkState.Spot spot, ResourceKey<Level> ark) {
            this.spot = spot;
            this.ferry = GlobalPos.of(ark, spot.pos().below());
        }

        boolean is(ArkState.Spot spot, ResourceKey<Level> ark) {
            return this.spot.equals(spot) && ferry.dimension().equals(ark);
        }
    }

    /**
     * Going to the camp ({@link PodLaunches#CAMP}) or to the safehouse ({@link #SAFEHOUSE}) whose generator stands at
     * {@code target}, on {@code surface}: the dimension under the ark when it was called. Or {@code elsewhere}, where
     * another mod has it go: then there is no {@code surface}, and {@code target} says nothing.
     */
    private static final class Trip {
        final long number = ++trips;
        final @Nullable ResourceKey<Level> surface;
        final ResourceLocation to;
        final BlockPos target;
        final @Nullable FerryDestinations.Trip elsewhere;
        final Component name;
        final long leavesAt;
        /** The chunks it holds loaded. */
        final Set<Held> held = new HashSet<>();
        /** Once it has left: who is aboard, and since when. */
        final List<UUID> aboard = new ArrayList<>();
        long leftAt = -1;
        /** The way the first of them faced as it left: the way a ferry it brings faces. */
        Direction facing = Direction.NORTH;
        /**
         * The beacon of the pad they are set down on, if any; the way the ferry there faces, the trip's own unless it
         * sits in one that is there already; and whether it is this one that brings it. Settled again as they are set down.
         */
        @Nullable BlockPos pad;
        Direction padFacing = Direction.NORTH;
        boolean brings;

        Trip(ResourceKey<Level> surface, ResourceLocation to, BlockPos target, Component name, long leavesAt) {
            this.surface = surface;
            this.to = to;
            this.target = target;
            this.elsewhere = null;
            this.name = name;
            this.leavesAt = leavesAt;
        }

        Trip(FerryDestinations.Trip elsewhere, long leavesAt) {
            this.surface = null;
            this.to = elsewhere.id();
            this.target = BlockPos.ZERO;
            this.elsewhere = elsewhere;
            this.name = elsewhere.name();
            this.leavesAt = leavesAt;
        }

        boolean safehouse() {
            return to.equals(SAFEHOUSE);
        }

        int reach() {
            return safehouse() ? SAFEHOUSE_NEAR : PodLaunches.CAMP_NEAR;
        }
    }

    private record Held(ResourceKey<Level> dimension, ChunkPos chunk) {}

    // ---- The berths, and the ferries at them.

    /** The berths' middles, where the ferries stand, with the way each faces, berth 1 first; none with no hull. */
    public static List<ArkState.Spot> berths(MinecraftServer server) {
        ArkState state = ArkState.get(server);
        return ArkDimension.level(server) != null && state.placedIn(ArkDimension.key()) ? state.berths() : List.of();
    }

    /**
     * The berth the ferry desk at {@code desk} sends off, by its index in {@link #berths}: the one whose middle is
     * nearest the desk, and of those as near the lower-numbered, if that is no more than {@link #DESK_REACH} blocks from
     * it. Empty if there is none so near.
     */
    public static OptionalInt deskBerth(MinecraftServer server, BlockPos desk) {
        List<ArkState.Spot> berths = berths(server);
        int found = -1;
        double nearest = DESK_REACH * DESK_REACH;
        for (int i = 0; i < berths.size(); i++) {
            double d = berths.get(i).pos().distSqr(desk);
            // The first of those as near is the lower-numbered.
            if (found < 0 ? d <= nearest : d < nearest) {
                found = i;
                nearest = d;
            }
        }
        return found < 0 ? OptionalInt.empty() : OptionalInt.of(found);
    }

    /** The berth whose ferry is kept over the block at {@code beacon} aboard, by its index in {@link #berths}; empty if that is none. */
    static OptionalInt berthOf(MinecraftServer server, BlockPos beacon) {
        List<ArkState.Spot> berths = berths(server);
        return IntStream.range(0, berths.size()).filter(i -> berths.get(i).pos().below().equals(beacon)).findFirst();
    }

    /** The berths, as the hull has them now: those still where they were stay as they are; a ferry at one gone goes too. */
    private static List<Berth> sync(MinecraftServer server) {
        List<ArkState.Spot> spots = berths(server);
        ResourceKey<Level> ark = ArkDimension.key();
        boolean same = spots.size() == BERTHS.size();
        for (int i = 0; same && i < spots.size(); i++) same = BERTHS.get(i).is(spots.get(i), ark);
        if (same) return BERTHS;
        List<Berth> were = new ArrayList<>(BERTHS);
        BERTHS.clear();
        for (ArkState.Spot spot : spots) {
            Berth kept = were.stream().filter(b -> b.is(spot, ark)).findFirst().orElse(null);
            were.remove(kept);
            BERTHS.add(kept != null ? kept : new Berth(spot, ark));
        }
        for (Berth gone : were) {
            if (gone.trip != null) end(server, gone);
            Ferries.dismiss(gone.ferry);
        }
        return BERTHS;
    }

    /** Sees that a ferry stands at {@code berth}, or is on its way back to it. */
    private static void keepBerthed(ServerLevel ark, Berth berth) {
        if (Ferries.visiting(berth.ferry).isPresent()) return;
        long now = ark.getGameTime();
        Ferries.visit(ark, berth.ferry.pos(), berth.spot.yaw(), Ferries.Kind.BERTH, FerryFlight.coming(now, berth.away ? now + BACK_IN : now));
        berth.away = false;
    }

    /** Whether the ferry stands at {@code berth}. */
    private static boolean there(MinecraftServer server, Berth berth) {
        long now = ArkDimension.level(server).getGameTime();
        return Ferries.visiting(berth.ferry).filter(f -> f.leaves() == FerryFlight.STAYS && f.down() <= now).isPresent();
    }

    /** Who stands on {@code berth}. */
    private static List<ServerPlayer> onBerth(MinecraftServer server, Berth berth) {
        Vec3 middle = Vec3.atBottomCenterOf(berth.spot.pos());
        double reach = RADIUS + 0.5;
        return ArkDimension.level(server).players().stream().filter(p -> p.isAlive() && !p.isSpectator()
                && Math.abs(p.getX() - middle.x) <= reach && Math.abs(p.getZ() - middle.z) <= reach
                && p.getY() >= middle.y - BELOW && p.getY() <= middle.y + ABOVE).toList();
    }

    // ---- Going down.

    /**
     * {@code player} sends the ferry at berth {@code berth} (its index in {@link #berths}, so berth 1 is 0) to the camp
     * ({@link PodLaunches#CAMP}), or to the safehouse ({@link #SAFEHOUSE}) whose generator stands at {@code target}: it
     * leaves in {@link #COUNTDOWN} ticks. False, with a line on their action bar, if it does not.
     */
    public static boolean depart(ServerPlayer player, int berth, ResourceLocation to, BlockPos target) {
        MinecraftServer server = player.server;
        List<Berth> berths = sync(server);
        Berth from = berth >= 0 && berth < berths.size() ? berths.get(berth) : null;
        ServerLevel surface = PodLaunches.surface(server);
        LandingArea area = LandingArea.current(server).orElse(null);
        Component name = name(server, to, target);
        Component no = from == null ? Component.translatable("apoc_ark.ferry.no_berth")
                : surface == null || area == null ? Component.translatable("apoc_ark.pod.no_surface")
                : name == null ? Component.translatable("apoc_ark.pod.safehouse_down")
                : refusal(player, from, to);
        if (no != null) {
            player.displayClientMessage(no, true);
            return false;
        }
        Trip trip = new Trip(surface.dimension(), to, to.equals(SAFEHOUSE) ? target : new BlockPos(area.centerX(), 0, area.centerZ()), name, server.getTickCount() + COUNTDOWN);
        from.trip = trip;
        hold(surface, trip, trip.target, trip.reach());
        pad(surface, trip).ifPresent(p -> hold(surface, trip, p.beacon(), p.radius()));
        player.displayClientMessage(leavingIn(trip, COUNTDOWN), true);
        return true;
    }

    /** The same, to where another mod has it go: it waits there, up to {@link #MAX_WAIT} ticks more, until the place is ready. */
    static boolean depart(ServerPlayer player, int berth, FerryDestinations.Trip to) {
        MinecraftServer server = player.server;
        List<Berth> berths = sync(server);
        Berth from = berth >= 0 && berth < berths.size() ? berths.get(berth) : null;
        Component no = from == null ? Component.translatable("apoc_ark.ferry.no_berth") : refusal(player, from, to.id());
        if (no == null) no = to.refusal(player).orElse(null);
        if (no != null) {
            player.displayClientMessage(no, true);
            return false;
        }
        from.trip = new Trip(to, server.getTickCount() + COUNTDOWN);
        player.displayClientMessage(leavingIn(from.trip, COUNTDOWN), true);
        return true;
    }

    /** Why {@code player} may not send the ferry at {@code from} to {@code to} now, wherever that is; null if they may. */
    private static @Nullable Component refusal(ServerPlayer player, Berth from, ResourceLocation to) {
        return podBayDown(player.server, to) ? Component.translatable("apoc_ark.module.pod_bay_down_ferry")
                : from.trip != null ? Component.translatable("apoc_ark.ferry.busy")
                : !there(player.server, from) ? Component.translatable("apoc_ark.ferry.away")
                : PodLaunches.refusal(player);
    }

    /** Whether going to {@code to} is refused because the pod bay is out of action: with it down, the ferry goes only to the camp. */
    private static boolean podBayDown(MinecraftServer server, ResourceLocation to) {
        return !to.equals(PodLaunches.CAMP) && !HullModules.working(server, HullModule.POD_BAY);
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
        List<Berth> berths = sync(server);
        if (berths.isEmpty()) return;
        ServerLevel ark = ArkDimension.level(server);
        long now = server.getTickCount();
        for (Berth berth : List.copyOf(berths)) {
            keepBerthed(ark, berth);
            Trip trip = berth.trip;
            if (trip == null) continue;
            if (trip.leftAt >= 0) {
                int tick = (int) (now - trip.leftAt);
                if (tick >= FerryTakeOff.OVER) setDown(server, berth, trip);
                else Ferries.ferry(berth.ferry).ifPresent(ferry -> FerryTakeOff.tick(ferry, passengers(server, berth, trip, tick), tick));
            } else if (now >= trip.leavesAt) {
                leave(server, berth, trip, now);
            } else if ((trip.leavesAt - now) % 20 == 0) {
                onBerth(server, berth).forEach(p -> p.displayClientMessage(leavingIn(trip, trip.leavesAt - now), true));
            }
        }
    }

    /** The countdown is over: takes everyone on the berth, once the ground there has loaded, or the place is ready. */
    private static void leave(MinecraftServer server, Berth berth, Trip trip, long now) {
        FerryDestinations.Trip elsewhere = trip.elsewhere;
        ServerLevel surface = surface(server, trip);
        LandingArea area = LandingArea.current(server).orElse(null);
        if (elsewhere == null && (surface == null || area == null || name(server, trip.to, trip.target) == null)) {
            callOff(server, berth, Component.translatable("apoc_ark.pod.safehouse_down"));
            return;
        }
        if (podBayDown(server, trip.to)) {
            callOff(server, berth, Component.translatable("apoc_ark.module.pod_bay_down_ferry"));
            return;
        }
        boolean waits = elsewhere != null ? !elsewhere.ready()
                : trip.held.stream().anyMatch(h -> surface.getChunkSource().getChunkNow(h.chunk.x, h.chunk.z) == null);
        if (waits && now - trip.leavesAt <= MAX_WAIT) return;
        List<ServerPlayer> going = new ArrayList<>();
        for (ServerPlayer player : onBerth(server, berth)) {
            // On two berths at once, and still aboard the other's ferry.
            if (BERTHS.stream().anyMatch(b -> b != berth && b.trip != null && b.trip.leftAt >= 0 && b.trip.aboard.contains(player.getUUID())
                    && aboard(b, player, (int) (now - b.trip.leftAt)))) continue;
            Component refused = PodLaunches.refusal(player);
            if (refused == null && elsewhere != null) refused = elsewhere.refusal(player).orElse(null);
            if (refused != null) player.displayClientMessage(refused, true);
            // One after the other: whoever has been given a place there counts as the next is asked about.
            else if (elsewhere == null || waits || awaited(server, trip, player)) going.add(player);
        }
        if (!going.isEmpty()) trip.facing = going.getFirst().getDirection();
        if (waits || going.isEmpty() || elsewhere == null && places(surface, area, trip, going.size()).isEmpty()) {
            callOff(server, berth, going.isEmpty() ? null : Component.translatable("apoc_ark.ferry.no_site"));
            return;
        }
        for (ServerPlayer player : going) trip.aboard.add(player.getUUID());
        trip.leftAt = now + 1;
        long time = ArkDimension.level(server).getGameTime() + 1;
        // Those who sit there already stay where they sit; whoever else does gets out as it shuts its doors.
        Ferries.ferry(berth.ferry).ifPresent(ferry -> FerrySeat.bind(ferry, Companions.withThem(going)));
        Ferries.takeOff(berth.ferry, time, time + FerryTakeOff.LIFTS_OFF);
        berth.away = true;
    }

    /** Holds the ground loaded where {@code trip} sets {@code player} down elsewhere. False, and they are told, if that is nowhere. */
    private static boolean awaited(MinecraftServer server, Trip trip, ServerPlayer player) {
        FerryDestinations.Spot spot = trip.elsewhere.spot(player).orElse(null);
        ServerLevel there = spot == null ? null : server.getLevel(spot.pos().dimension());
        if (there == null) {
            player.displayClientMessage(Component.translatable("apoc_ark.ferry.no_site"), true);
            return false;
        }
        hold(there, trip, spot.pos().pos(), ELSEWHERE_NEAR);
        return true;
    }

    /** Those of its trip still aboard the ferry from {@code berth}, {@code tick} ticks after it has left. */
    private static List<ServerPlayer> passengers(MinecraftServer server, Berth berth, Trip trip, int tick) {
        return trip.aboard.stream().map(server.getPlayerList()::getPlayer).filter(p -> p != null && aboard(berth, p, tick)).toList();
    }

    /**
     * Whether {@code player}, one of those who went, is still aboard the ferry from {@code berth}, {@code tick} ticks
     * after it has left: alive, and until they sit aboard the ark; from then on in their seat in that ferry.
     */
    private static boolean aboard(Berth berth, ServerPlayer player, int tick) {
        if (!player.isAlive()) return false;
        if (tick <= FerryTakeOff.SITS) return player.level().dimension().equals(ArkDimension.key());
        Ferry ferry = Ferries.ferry(berth.ferry).orElse(null);
        return ferry != null && player.getVehicle() instanceof FerrySeat seat && seat.in(ferry);
    }

    /** The passengers' screens are white: down they go, and a ferry stands on the pad there. */
    private static void setDown(MinecraftServer server, Berth berth, Trip trip) {
        if (trip.elsewhere != null) {
            setDownElsewhere(server, berth, trip);
            return;
        }
        ServerLevel surface = surface(server, trip);
        LandingArea area = LandingArea.current(server).orElse(null);
        List<ServerPlayer> passengers = passengers(server, berth, trip, FerryTakeOff.OVER);
        // It may look different there by now; and the ark may have set off meanwhile.
        boolean underWay = Voyages.underWay(server);
        List<BlockPos> places = surface == null || area == null || underWay ? List.of() : places(surface, area, trip, passengers.size());
        if (places.isEmpty()) {
            Ferries.ferry(berth.ferry).ifPresent(FerrySeat::clear);
            callOff(server, berth, passengers.isEmpty() ? null : Component.translatable(underWay ? "apoc_ark.voyage.no_deploy" : "apoc_ark.ferry.no_site"));
            return;
        }
        // First the ferry, so they have a floor to stand on; or, if one has brought others there, it waits for these too.
        if (trip.pad != null) {
            List<UUID> ids = passengers.stream().map(ServerPlayer::getUUID).toList();
            if (trip.brings) Ferries.bring(surface, trip.pad, trip.padFacing.toYRot(), ids, STANDS);
            else Ferries.joined(surface, trip.pad, ids);
        }
        for (int i = 0; i < passengers.size(); i++) {
            ServerPlayer player = passengers.get(i);
            BlockPos place = places.get(i);
            // To the ramp.
            if (trip.pad != null) player.setYRot(trip.padFacing.getOpposite().toYRot());
            if (!PodLaunches.bringDown(player, surface, place)) continue;
            if (trip.pad != null && Ferries.stands(GlobalPos.of(surface.dimension(), trip.pad), surface.getGameTime())) FerryArrival.show(player, trip.pad, trip.padFacing);
            NeoForge.EVENT_BUS.post(new LandingEvent(player, place, trip.to));
            Milestones.grant(player, ArkMilestones.FERRY);
            if (trip.safehouse()) Milestones.grant(player, ArkMilestones.SAFEHOUSE);
        }
        // Their companions went with them; those of someone who did not get this far stay on the ark.
        Ferries.ferry(berth.ferry).ifPresent(FerrySeat::clear);
        end(server, berth);
    }

    /** The same, elsewhere: each where that mod says. One it has nowhere for any more stays, and is told; so do all if the ark has set off. */
    private static void setDownElsewhere(MinecraftServer server, Berth berth, Trip trip) {
        boolean underWay = Voyages.underWay(server);
        for (ServerPlayer player : passengers(server, berth, trip, FerryTakeOff.OVER)) {
            FerryDestinations.Spot spot = underWay ? null : trip.elsewhere.spot(player).orElse(null);
            ServerLevel there = spot == null ? null : server.getLevel(spot.pos().dimension());
            if (there == null) {
                player.displayClientMessage(Component.translatable(underWay ? "apoc_ark.voyage.no_deploy" : "apoc_ark.ferry.no_site"), true);
                continue;
            }
            player.setYRot(spot.yaw());
            if (PodLaunches.bringDown(player, there, spot.pos().pos())) NeoForge.EVENT_BUS.post(new LandingEvent(player, spot.pos().pos(), trip.to));
        }
        Ferries.ferry(berth.ferry).ifPresent(FerrySeat::clear);
        end(server, berth);
    }

    private static void callOff(MinecraftServer server, Berth berth, @Nullable Component why) {
        if (why != null) onBerth(server, berth).forEach(p -> p.displayClientMessage(why, true));
        end(server, berth);
    }

    /** Lets go of the chunks {@code berth}'s trip holds, where it holds them, and forgets it. */
    private static void end(MinecraftServer server, Berth berth) {
        Trip trip = berth.trip;
        if (trip != null) for (Held held : trip.held) {
            ServerLevel in = server.getLevel(held.dimension);
            if (in != null) in.getChunkSource().removeRegionTicket(TICKET, held.chunk, 0, trip.number);
        }
        berth.trip = null;
    }

    /** The dimension under the ark, if it is still the one {@code trip} was called to; null if not, and it goes nowhere. */
    private static @Nullable ServerLevel surface(MinecraftServer server, Trip trip) {
        ServerLevel surface = PodLaunches.surface(server);
        return surface != null && surface.dimension().equals(trip.surface) ? surface : null;
    }

    /** Holds the chunks round {@code round} loaded in {@code in}, where {@code trip} goes. */
    private static void hold(ServerLevel in, Trip trip, BlockPos round, int reach) {
        ChunkPos from = new ChunkPos(round.offset(-reach, 0, -reach)), to = new ChunkPos(round.offset(reach, 0, reach));
        ChunkPos.rangeClosed(from, to).filter(c -> trip.held.add(new Held(in.dimension(), c))).forEach(c -> in.getChunkSource().addRegionTicket(TICKET, c, 0, trip.number));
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
     * it, where a pod would come down. Where someone stands already, such as one another trip has just set down, comes
     * after all the others: on the pad, their block; elsewhere, its column. They share only when there are more people
     * than places; empty if there is none. It also settles on which pad that is, and whether a ferry is to be brought there.
     */
    private static List<BlockPos> places(ServerLevel surface, LandingArea area, Trip trip, int count) {
        Set<BlockPos> stood = surface.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).map(Entity::blockPosition).collect(Collectors.toSet());
        Set<BlockPos> stoodColumns = stood.stream().map(p -> p.atY(0)).collect(Collectors.toSet());
        List<BlockPos> places = new ArrayList<>();
        trip.pad = null;
        pad(surface, trip).filter(p -> surface.hasChunksAt(p.beacon().offset(-p.radius(), 0, -p.radius()), p.beacon().offset(p.radius(), 0, p.radius()))).ifPresent(p -> {
            Optional<Direction> there = Ferries.holding(surface, p.beacon());
            Direction facing = there.orElse(trip.facing);
            trip.padFacing = facing;
            FerryHull.seats(p.beacon(), facing).stream()
                    .filter(seat -> surface.noBlockCollision(null, EntityType.PLAYER.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(seat)))).forEach(places::add);
            BlockPos.betweenClosedStream(p.beacon().offset(-p.radius(), 0, -p.radius()), p.beacon().offset(p.radius(), 0, p.radius())).map(BlockPos::immutable)
                    .filter(floor -> FerryHull.beside(floor, p.beacon(), facing) && LandingSites.firm(surface, floor)).sorted(Comparator.comparingDouble(floor -> floor.distSqr(p.beacon())))
                    .map(BlockPos::above).forEach(places::add);
            if (!places.isEmpty()) trip.pad = p.beacon();
            trip.brings = there.isEmpty();
        });
        // The free ones first, each in its order.
        places.sort(Comparator.comparing(stood::contains));
        if (places.isEmpty()) {
            Predicate<BlockPos> landable = PodLaunches.landable(area, surface.getWorldBorder());
            Set<BlockPos> taken = new HashSet<>();
            // First where nobody stands, then anywhere.
            for (Predicate<BlockPos> also : List.<Predicate<BlockPos>>of(p -> !stoodColumns.contains(p.atY(0)), p -> true)) {
                while (places.size() < count) {
                    Predicate<BlockPos> allowed = p -> landable.test(p) && !taken.contains(p.atY(0)) && also.test(p);
                    Optional<BlockPos> site = trip.safehouse() ? LandingSites.inSightOf(surface, trip.target, SAFEHOUSE_NEAR, allowed)
                            : LandingSites.camp(surface, trip.target, PodLaunches.CAMP_NEAR, allowed);
                    if (site.isEmpty()) break;
                    places.add(site.get());
                    taken.add(site.get().atY(0));
                }
            }
        }
        List<BlockPos> each = new ArrayList<>();
        for (int i = 0; i < count && !places.isEmpty(); i++) each.add(places.get(i % places.size()));
        return each;
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        BERTHS.clear();
    }
}
