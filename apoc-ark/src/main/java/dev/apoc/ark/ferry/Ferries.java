package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupCraft;
import dev.apoc.lib.service.PickupQuery;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The ark's ferry (#222; decided item 53): it fetches people from the pads of camps and safehouses, and brings them
 * there from its berths ({@link FerryBerth}). The calling and the extracting are apoc-raid's; the ferry only does as
 * {@link PickupEvent} tells, and says who is in it ({@link PickupCraft}). It comes down when it is called, stands on the pad in time, and leaves when the pickup
 * does; called off, it turns round.
 *
 * <p>What is on its way lives in memory, as the pickups do: a restart forgets it. The entity ({@link Ferry}) is there
 * only while the pad's chunk is: it goes with the chunk, and comes back with it if it is still due there.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Ferries {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocArk.MODID);
    public static final Supplier<SoundEvent> ENGINE = sound("ferry.engine");
    public static final Supplier<SoundEvent> EXHAUST = sound("ferry.exhaust");
    static final Supplier<SoundEvent> TOUCHDOWN = sound("ferry.touchdown");
    static final Supplier<SoundEvent> LIFTOFF = sound("ferry.liftoff");

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocArk.id(name)));
    }

    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocArk.MODID);
    public static final Supplier<EntityType<Ferry>> FERRY = TYPES.register("ferry", () -> EntityType.Builder.<Ferry>of(Ferry::new, MobCategory.MISC)
            .sized(9, 3.5f).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(20).setShouldReceiveVelocityUpdates(false)
            .build("ferry"));
    public static final Supplier<EntityType<FerryHull>> HULL = TYPES.register("ferry_hull", () -> EntityType.Builder.<FerryHull>of(FerryHull::new, MobCategory.MISC)
            .sized(1, 1).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false)
            .build("ferry_hull"));
    public static final Supplier<EntityType<FerrySeat>> SEAT = TYPES.register("ferry_seat", () -> EntityType.Builder.<FerrySeat>of(FerrySeat::new, MobCategory.MISC)
            .sized(0.5f, 0.5f).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false)
            .build("ferry_seat"));

    /** How long a ferry waits at most for those it has brought to see themselves arrive. */
    private static final int MAX_ARRIVING = 400;

    private static final List<Visit> VISITS = new ArrayList<>();

    private Ferries() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        SOUNDS.register(modBus);
    }

    /**
     * What a ferry is there for: to stand at its berth aboard ({@link FerryBerth}), having brought people down from
     * one, or called for a pickup. Only a pickup's ferry does as {@link PickupEvent} tells.
     */
    enum Kind {
        BERTH, BROUGHT, PICKUP
    }

    /** A ferry bound for the pad over the block at {@code beacon}, or there, or leaving it. */
    private static final class Visit {
        final GlobalPos beacon;
        final float facing;
        final Kind kind;
        FerryFlight flight;
        @Nullable Ferry ferry;
        /**
         * Who of those it has brought ({@link Kind#BROUGHT}) has yet to see themselves arrive in it. After the last of
         * them has, or at {@code until} anyway, it opens its doors, and leaves {@code stays} ticks later.
         */
        final Set<UUID> arriving = new HashSet<>();
        int stays;
        long until;
        /** Whom it flies off from a pickup, and when their screens go white. */
        final List<ServerPlayer> passengers = new ArrayList<>();
        long whiteAt = -1;

        Visit(GlobalPos beacon, float facing, Kind kind, FerryFlight flight) {
            this.beacon = beacon;
            this.facing = facing;
            this.kind = kind;
            this.flight = flight;
        }

        void fly(FerryFlight flight) {
            this.flight = flight;
            if (ferry != null) ferry.fly(flight);
        }

        /** Whether {@code who}, in its dimension, is in it: in its cabin, or once it leaves, in their seat. */
        boolean aboard(Entity who, long now) {
            if (now < flight.leaves()) return flight.stands(now) && FerryHull.inside(who.position(), beacon.pos(), Direction.fromYRot(facing));
            return ferry != null && who.getVehicle() instanceof FerrySeat seat && seat.in(ferry);
        }
    }

    /** The ferry visiting the pad over the block at {@code beacon}: the newest, if one is still flying off. */
    public static Optional<FerryFlight> visiting(GlobalPos beacon) {
        return VISITS.reversed().stream().filter(v -> v.beacon.equals(beacon)).findFirst().map(v -> v.flight);
    }

    /** The ferry over the block at {@code beacon}, if it is loaded: the newest, if one is still flying off. */
    static Optional<Ferry> ferry(GlobalPos beacon) {
        return VISITS.reversed().stream().filter(v -> v.beacon.equals(beacon)).findFirst().map(v -> v.ferry).filter(f -> !f.isRemoved());
    }

    /** The ferry at the berth over the block at {@code beacon}, which stands, shuts its doors {@code now} and lifts off at {@code liftsOff}. */
    static void takeOff(GlobalPos beacon, long now, long liftsOff) {
        for (Visit visit : VISITS) {
            if (visit.beacon.equals(beacon) && visit.kind == Kind.BERTH && visit.flight.leaves() == FerryFlight.STAYS) visit.fly(visit.flight.leaving(now, liftsOff));
        }
    }

    /** A ferry visits the pad over the block at {@code beacon}, there for {@code kind}, coming down facing {@code facing} (a yaw). */
    static void visit(ServerLevel level, BlockPos beacon, float facing, Kind kind, FerryFlight flight) {
        Visit visit = new Visit(GlobalPos.of(level.dimension(), beacon), facing, kind, flight);
        visit.ferry = appear(level, visit);
        VISITS.add(visit);
    }

    /**
     * A ferry stands on the pad over the block at {@code beacon}, having brought {@code passengers}: it opens its doors
     * once they all have seen themselves arrive ({@link FerryArrival}), and leaves {@code stays} ticks later.
     */
    static void bring(ServerLevel level, BlockPos beacon, float facing, Collection<UUID> passengers, int stays) {
        long now = level.getGameTime();
        visit(level, beacon, facing, Kind.BROUGHT, FerryFlight.shut(now));
        Visit visit = VISITS.getLast();
        visit.arriving.addAll(passengers);
        visit.stays = stays;
        visit.until = now + MAX_ARRIVING;
    }

    /**
     * {@code passengers} have been set down in the ferry that stands on the pad over the block at {@code beacon},
     * having brought others there and not yet shutting its doors: it waits for them to see themselves arrive too, as
     * long again at most as for the first, and stays its while from then; open already, it stays open.
     */
    static void joined(ServerLevel level, BlockPos beacon, Collection<UUID> passengers) {
        GlobalPos at = GlobalPos.of(level.dimension(), beacon);
        long now = level.getGameTime();
        for (Visit visit : VISITS) {
            if (!visit.beacon.equals(at) || !joinable(visit, now)) continue;
            visit.arriving.addAll(passengers);
            visit.until = now + MAX_ARRIVING;
            if (visit.flight.leaves() != FerryFlight.STAYS) visit.fly(visit.flight.staying());
        }
    }

    /** Whether others can be set down in {@code visit}'s ferry and have it wait for them: it brought people, and stands with its doors not shutting yet. */
    private static boolean joinable(Visit visit, long now) {
        return visit.kind == Kind.BROUGHT && visit.flight.stands(now) && now < visit.flight.leaves();
    }

    /**
     * The way a ferry faces that has the pad over the block at {@code beacon} to itself: it stands there, or is on its
     * way; or it has brought people there and its doors are not shutting yet.
     */
    static Optional<Direction> holding(ServerLevel level, BlockPos beacon) {
        GlobalPos at = GlobalPos.of(level.dimension(), beacon);
        long now = level.getGameTime();
        return VISITS.stream().filter(v -> v.beacon.equals(at) && (v.flight.leaves() == FerryFlight.STAYS || joinable(v, now))).findFirst()
                .map(v -> Direction.fromYRot(v.facing));
    }

    /** Whether a ferry stands on the pad over the block at {@code beacon}. */
    static boolean stands(GlobalPos beacon, long now) {
        return VISITS.stream().anyMatch(v -> v.beacon.equals(beacon) && v.flight.stands(now));
    }

    /** {@code player} has seen themselves arrive. */
    public static void arrived(ServerPlayer player) {
        VISITS.forEach(v -> v.arriving.remove(player.getUUID()));
    }

    /** Whether {@code player} is in a pickup's ferry that stands on {@code pad}, or that is flying off from there with them. */
    public static boolean aboard(PickupQuery.Pad pad, ServerPlayer player) {
        GlobalPos beacon = key(player.serverLevel(), pad);
        return VISITS.stream().anyMatch(v -> v.beacon.equals(beacon) && v.kind == Kind.PICKUP && v.aboard(player, player.level().getGameTime()));
    }

    /** The ferry {@code who} is in ({@link Visit#aboard}), if it is loaded. On the server. */
    static Optional<Ferry> with(Entity who) {
        long now = who.level().getGameTime();
        return VISITS.stream().filter(v -> v.beacon.dimension().equals(who.level().dimension()) && v.aboard(who, now)).map(v -> v.ferry)
                .filter(f -> f != null && !f.isRemoved()).findFirst();
    }

    /** The ferries that stand on pads in {@code level}, as mobs find their way about them; none on a client. */
    static List<FerryWays> ways(Level level) {
        if (VISITS.isEmpty() || !(level instanceof ServerLevel there) || !there.getServer().isSameThread()) return List.of();
        long now = level.getGameTime();
        List<FerryWays> ways = List.of();
        for (Visit visit : VISITS) {
            if (visit.beacon.dimension().equals(level.dimension()) && visit.flight.stands(now)) {
                if (ways.isEmpty()) ways = new ArrayList<>();
                ways.add(new FerryWays(visit.beacon.pos().above(), Direction.fromYRot(visit.facing), visit.flight.doorsShut(now)));
            }
        }
        return ways;
    }

    /** Takes away any ferry there at once. */
    static void dismiss(GlobalPos beacon) {
        VISITS.removeIf(visit -> {
            if (!visit.beacon.equals(beacon)) return false;
            if (visit.ferry != null) visit.ferry.discard();
            return true;
        });
    }

    @SubscribeEvent
    static void onCalled(PickupEvent.Called event) {
        long now = event.level().getGameTime();
        // It comes the way its caller faces, so its ramp comes down before them.
        visit(event.level(), event.pad().beacon(), event.by().getDirection().toYRot(), Kind.PICKUP, FerryFlight.coming(now, now + event.arrivesIn()));
    }

    /** With people aboard it is off in its own time, so that they see it. */
    @SubscribeEvent
    static void onLeaving(PickupEvent.Leaving event) {
        GlobalPos beacon = key(event.level(), event.pad());
        Visit visit = VISITS.stream().filter(v -> v.beacon.equals(beacon) && v.kind == Kind.PICKUP && v.flight.leaves() == FerryFlight.STAYS
                && v.ferry != null && !v.ferry.isRemoved()).findFirst().orElse(null);
        if (visit == null || event.aboard().isEmpty()) return;
        long now = event.level().getGameTime();
        visit.fly(visit.flight.leaving(now, false));
        visit.passengers.addAll(event.aboard());
        visit.whiteAt = now + FerryAscent.WHITE;
        FerryAscent.start(visit.ferry, visit.passengers);
        event.take(FerryAscent.OVER);
    }

    @SubscribeEvent
    static void onDeparted(PickupEvent.Departed event) {
        leave(key(event.level(), event.pad()), event.level().getGameTime(), false);
    }

    @SubscribeEvent
    static void onCancelled(PickupEvent.Cancelled event) {
        leave(key(event.level(), event.pad()), event.level().getGameTime(), true);
    }

    /** The pickup's ferry there, if it has not been told to yet, leaves {@code now}; or turns back, if it is on its way. */
    private static void leave(GlobalPos beacon, long now, boolean turns) {
        for (Visit visit : VISITS) {
            if (visit.beacon.equals(beacon) && visit.kind == Kind.PICKUP && visit.flight.leaves() == FerryFlight.STAYS) visit.fly(visit.flight.leaving(now, turns));
        }
    }

    private static GlobalPos key(ServerLevel level, PickupQuery.Pad pad) {
        return GlobalPos.of(level.dimension(), pad.beacon());
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        VISITS.removeIf(visit -> {
            ServerLevel level = event.getServer().getLevel(visit.beacon.dimension());
            if (level != null && !visit.flight.gone(level.getGameTime())) {
                if (visit.ferry == null || visit.ferry.isRemoved()) visit.ferry = appear(level, visit);
                if (visit.kind == Kind.BROUGHT && visit.flight.leaves() == FerryFlight.STAYS) await(level, visit);
                if (level.getGameTime() == visit.whiteAt) FerryAscent.white(visit.passengers.stream().filter(p -> visit.aboard(p, visit.whiteAt)).toList());
                return false;
            }
            if (visit.ferry != null) visit.ferry.discard();
            return true;
        });
    }

    private static void await(ServerLevel level, Visit visit) {
        long now = level.getGameTime();
        visit.arriving.removeIf(id -> level.getPlayerByUUID(id) == null);
        if (!visit.arriving.isEmpty() && now < visit.until) return;
        // Done waiting for them, whether they have arrived or not: those who come in it later are waited for afresh.
        visit.arriving.clear();
        // Open already, if others came in it before.
        FerryFlight open = visit.flight.opens() == FerryFlight.STAYS ? visit.flight.opening(now) : visit.flight;
        visit.fly(open.leaving(now + visit.stays, false));
    }

    /**
     * A client that gets the ground a ferry stands on gets the ferry with it. Vanilla would next look what a player sees
     * as they move: too late, for one standing in it.
     */
    @SubscribeEvent
    static void onChunkSent(ChunkWatchEvent.Sent event) {
        boolean ferryThere = VISITS.stream().anyMatch(v -> v.beacon.dimension() == event.getLevel().dimension()
                && event.getPos().getChessboardDistance(new ChunkPos(v.beacon.pos())) <= 1);
        if (ferryThere) event.getLevel().getChunkSource().move(event.getPlayer());
    }

    /** Puts {@code visit}'s ferry at its pad, if the pad is loaded. */
    private static @Nullable Ferry appear(ServerLevel level, Visit visit) {
        BlockPos pad = visit.beacon.pos().above();
        if (!level.isLoaded(pad)) return null;
        Ferry ferry = new Ferry(FERRY.get(), level);
        Vec3 at = Vec3.atBottomCenterOf(pad);
        ferry.moveTo(at.x, at.y, at.z, visit.facing, 0);
        ferry.fly(visit.flight);
        if (!level.addFreshEntity(ferry)) return null;
        ferry.keepHull();
        return ferry;
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        VISITS.clear();
    }
}
