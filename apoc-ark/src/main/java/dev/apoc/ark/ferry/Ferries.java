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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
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
 * there from its berth ({@link FerryBerth}). The calling and the extracting are apoc-raid's; the ferry only does as
 * {@link PickupEvent} tells, and says who is in it ({@link PickupCraft}). It comes down when it is called, stands on the pad in time, and leaves when the pickup
 * does; called off, it turns round.
 *
 * <p>What is on its way lives in memory, as the pickups do: a restart forgets it. The entity ({@link Ferry}) is there
 * only while the pad's chunk is: it goes with the chunk, and comes back with it if it is still due there.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Ferries {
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

    /** How long a ferry waits at most for those it has brought to see it. */
    private static final int MAX_UNSEEN = 400;

    private static final List<Visit> VISITS = new ArrayList<>();

    private Ferries() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** A ferry bound for the pad over the block at {@code beacon}, or there, or leaving it. */
    private static final class Visit {
        final GlobalPos beacon;
        final float facing;
        FerryFlight flight;
        @Nullable Ferry ferry;
        /** Who has yet to see it: it leaves {@code stays} ticks after the last of them does, or at {@code until} anyway. */
        final Set<UUID> unseen = new HashSet<>();
        int stays;
        long until;

        Visit(GlobalPos beacon, float facing, FerryFlight flight) {
            this.beacon = beacon;
            this.facing = facing;
            this.flight = flight;
        }

        void fly(FerryFlight flight) {
            this.flight = flight;
            if (ferry != null) ferry.fly(flight);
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

    /** The ferry there, which stands, shuts its doors {@code now} and lifts off at {@code liftsOff}. */
    static void takeOff(GlobalPos beacon, long now, long liftsOff) {
        for (Visit visit : VISITS) {
            if (visit.beacon.equals(beacon) && visit.flight.leaves() == FerryFlight.STAYS) visit.fly(visit.flight.leaving(now, liftsOff));
        }
    }

    /** A ferry visits the pad over the block at {@code beacon}, coming down facing {@code facing} (a yaw). */
    static void visit(ServerLevel level, BlockPos beacon, float facing, FerryFlight flight) {
        Visit visit = new Visit(GlobalPos.of(level.dimension(), beacon), facing, flight);
        visit.ferry = appear(level, visit);
        VISITS.add(visit);
    }

    /**
     * A ferry stands on the pad over the block at {@code beacon}, having brought {@code passengers}: it leaves
     * {@code stays} ticks after they all have it in sight.
     */
    static void bring(ServerLevel level, BlockPos beacon, float facing, Collection<UUID> passengers, int stays) {
        long now = level.getGameTime();
        visit(level, beacon, facing, FerryFlight.coming(now, now));
        Visit visit = VISITS.getLast();
        visit.unseen.addAll(passengers);
        visit.stays = stays;
        visit.until = now + MAX_UNSEEN;
    }

    /** The way a ferry faces that has the pad over the block at {@code beacon} to itself: it stands there, or is on its way. */
    static Optional<Direction> holding(GlobalPos beacon) {
        return VISITS.stream().filter(v -> v.beacon.equals(beacon) && v.flight.leaves() == FerryFlight.STAYS).findFirst().map(v -> Direction.fromYRot(v.facing));
    }

    /** Whether {@code player} is in the cabin of a ferry that stands on {@code pad}. */
    public static boolean aboard(PickupQuery.Pad pad, ServerPlayer player) {
        long now = player.level().getGameTime();
        GlobalPos beacon = key(player.serverLevel(), pad);
        return VISITS.stream().anyMatch(v -> v.beacon.equals(beacon) && v.flight.stands(now) && FerryHull.inside(player.position(), pad.beacon(), Direction.fromYRot(v.facing)));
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
        visit(event.level(), event.pad().beacon(), event.by().getDirection().toYRot(), FerryFlight.coming(now, now + event.arrivesIn()));
    }

    @SubscribeEvent
    static void onDeparted(PickupEvent.Departed event) {
        leave(key(event.level(), event.pad()), event.level().getGameTime(), false);
    }

    @SubscribeEvent
    static void onCancelled(PickupEvent.Cancelled event) {
        leave(key(event.level(), event.pad()), event.level().getGameTime(), true);
    }

    /** The ferry there, if it has not been told to yet, leaves {@code now}; or turns back, if it is on its way. */
    static void leave(GlobalPos beacon, long now, boolean turns) {
        for (Visit visit : VISITS) {
            if (visit.beacon.equals(beacon) && visit.flight.leaves() == FerryFlight.STAYS) visit.fly(visit.flight.leaving(now, turns));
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
                if (!visit.unseen.isEmpty()) await(level, visit);
                return false;
            }
            if (visit.ferry != null) visit.ferry.discard();
            return true;
        });
    }

    private static void await(ServerLevel level, Visit visit) {
        long now = level.getGameTime();
        List<ServerPlayer> seeing = visit.ferry == null ? List.of() : level.getChunkSource().chunkMap.getPlayersWatching(visit.ferry);
        visit.unseen.removeIf(id -> !(level.getPlayerByUUID(id) instanceof ServerPlayer player) || seeing.contains(player));
        if (now >= visit.until) visit.unseen.clear();
        if (visit.unseen.isEmpty() && visit.flight.leaves() == FerryFlight.STAYS) visit.fly(visit.flight.leaving(now + visit.stays, false));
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
