package dev.apoc.raid.extraction;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.PickupCraft;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

/**
 * Pickups, the way out of a camp or a safehouse (and wherever else a beacon stands): someone on a sortie uses the
 * beacon ({@link PickupBeaconBlock}), {@code callSeconds} later the pickup is down on the pad it is the middle of, it stays there
 * for {@code staySeconds}, and as it leaves (or once the craft is off: {@link PickupEvent.Leaving}) everyone on a sortie who is in the craft ({@link PickupCraft}) is extracted,
 * strangers and the downed too; with no craft (no apoc-ark), everyone who stands on the pad. The caller may go where they
 * like meanwhile. The pad's edge is lit from the call on.
 *
 * <p>Calling posts the lib's {@link PlayerActionEvent} ({@link Extractions#START_EXTRACTION}); the pickup itself is
 * told of by {@link PickupEvent}. Calls live in memory: a restart drops them.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Pickups {
    public static final ResourceLocation PICKUP = ApocRaid.id("pickup");
    /** Calls are looked at this often (ticks). */
    private static final int TICK_EVERY = 5;
    /** Whether the camp has its beacon is looked at this often (ticks), and a pad's edge is lit again this often. */
    private static final int CAMP_EVERY = 20, LIGHT_EVERY = 10;
    /** Who is within this many blocks of a pad sees its edge lit. */
    private static final double LIT_RANGE = 64;
    private static final DustParticleOptions ON_ITS_WAY = new DustParticleOptions(new Vector3f(1, 0.6f, 0), 2);
    private static final DustParticleOptions BOARDING = new DustParticleOptions(new Vector3f(0.5f, 1, 1), 2);

    /**
     * A pickup called, in game time: down on the pad at {@code arrivesAt}; leaving at {@code leavesAt}; and off with those
     * aboard at {@code departsAt}, {@link #UNKNOWN} until it leaves; {@code taken} are gone already.
     */
    private record Call(long arrivesAt, long leavesAt, long departsAt, List<ServerPlayer> taken) {
        static final long UNKNOWN = Long.MAX_VALUE;

        boolean leaving() {
            return departsAt != UNKNOWN;
        }
    }

    private static final Map<GlobalPos, Call> CALLS = new HashMap<>();
    /** What the GameTests ask instead (there is no apoc-ark there); null for the real one. */
    private static @Nullable PickupCraft testCraft;

    private Pickups() {}

    /** For the GameTests: {@code craft} in place of apoc-ark's; null to take it away. */
    public static void setTestCraft(@Nullable PickupCraft craft) {
        testCraft = craft;
    }

    /** What comes for people; null if nothing does. */
    private static @Nullable PickupCraft craft() {
        return testCraft != null ? testCraft : ApocServices.present(PickupCraft.KEY) ? PickupCraft.get() : null;
    }

    /** The pad whose floor the beacon at {@code beacon} is in the middle of. */
    public static PickupQuery.Pad pad(BlockPos beacon) {
        return new PickupQuery.Pad(beacon, RaidConfig.padRadius());
    }

    /** {@link PickupQuery#pads}. */
    public static List<PickupQuery.Pad> pads(ServerLevel level) {
        PickupBeacons beacons = PickupBeacons.of(level);
        return beacons.all().stream().filter(at -> beacons.works(level, at)).map(Pickups::pad).toList();
    }

    /** The middle of {@code pad}, on its floor. */
    private static Vec3 middle(PickupQuery.Pad pad) {
        return Vec3.atBottomCenterOf(pad.beacon().above());
    }

    /** Whether {@code at} stands on {@code pad}: over its square, on its floor or thereabouts. */
    static boolean onPad(PickupQuery.Pad pad, Vec3 at) {
        Vec3 c = middle(pad);
        double reach = pad.radius() + 0.5;
        return Math.abs(at.x - c.x) <= reach && Math.abs(at.z - c.z) <= reach
                && at.y >= c.y - ExtractionPoint.BELOW && at.y <= c.y + ExtractionPoint.ABOVE;
    }

    /** Whether a pickup is on its way to the beacon at {@code beacon}, or there. */
    public static boolean called(ServerLevel level, BlockPos beacon) {
        return CALLS.containsKey(GlobalPos.of(level.dimension(), beacon));
    }

    /** {@code player} uses the beacon at {@code beacon}, at game time {@code now}. */
    public static void call(ServerPlayer player, BlockPos beacon, long now) {
        ServerLevel level = player.serverLevel();
        GlobalPos key = GlobalPos.of(level.dimension(), beacon.immutable());
        if (!Sorties.current(player).active()) {
            tell(player, "no_sortie");
            return;
        }
        if (CALLS.containsKey(key)) return;
        if (!PickupBeacons.of(level).works(level, beacon)) {
            tell(player, "off");
            return;
        }
        PlayerActionEvent action = PlayerActionEvent.check(player, Extractions.START_EXTRACTION);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return;
        }
        int arrivesIn = RaidConfig.callSeconds() * 20;
        int leavesIn = arrivesIn + RaidConfig.staySeconds() * 20;
        CALLS.put(key, new Call(now + arrivesIn, now + leavesIn, Call.UNKNOWN, List.of()));
        tell(player, "called", RaidConfig.callSeconds());
        play(level, beacon, SoundEvents.BEACON_POWER_SELECT);
        NoiseEvent.post(level, Vec3.atCenterOf(beacon), (float) RaidConfig.callLoudness(), PICKUP, player);
        NeoForge.EVENT_BUS.post(new PickupEvent.Called(level, pad(beacon), player, arrivesIn, leavesIn));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % TICK_EVERY != 0) return;
        if (server.getTickCount() % CAMP_EVERY == 0) Camps.keepABeacon(server);
        for (GlobalPos key : List.copyOf(CALLS.keySet())) {
            ServerLevel level = server.getLevel(key.dimension());
            if (level != null) tick(level, key.pos(), level.getGameTime());
        }
    }

    /** One look at the pickup called to the beacon at {@code beacon}, if one is, at game time {@code now}. */
    public static void tick(ServerLevel level, BlockPos beacon, long now) {
        GlobalPos key = GlobalPos.of(level.dimension(), beacon);
        Call call = CALLS.get(key);
        if (call == null) return;
        PickupQuery.Pad pad = pad(key.pos());
        if (!call.leaving() && !PickupBeacons.of(level).works(level, key.pos())) {
            CALLS.remove(key);
            play(level, beacon, SoundEvents.BEACON_DEACTIVATE);
            NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(level, pad));
            return;
        }
        PickupCraft craft = craft();
        List<ServerPlayer> waiting = new ArrayList<>(), aboard = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || !Sorties.current(p).active()) continue;
            boolean there = onPad(pad, p.position());
            if (craft == null ? there : craft.aboard(pad, p)) aboard.add(p);
            else if (there) waiting.add(p);
        }
        if (now >= call.leavesAt() && !call.leaving()) {
            play(level, beacon, SoundEvents.BEACON_DEACTIVATE);
            int takes = NeoForge.EVENT_BUS.post(new PickupEvent.Leaving(level, pad, aboard)).takes();
            List<ServerPlayer> left = takes == 0 || craft == null ? List.of() : aboard.stream().filter(p -> !craft.aboard(pad, p)).toList();
            for (ServerPlayer p : left) Sorties.extract(p, PICKUP);
            call = new Call(call.arrivesAt(), call.leavesAt(), now + takes, left);
            CALLS.put(key, call);
        }
        if (now >= call.departsAt()) {
            CALLS.remove(key);
            for (ServerPlayer p : aboard) Sorties.extract(p, PICKUP);
            List<ServerPlayer> taken = new ArrayList<>(call.taken());
            taken.addAll(aboard);
            NeoForge.EVENT_BUS.post(new PickupEvent.Departed(level, pad, taken));
            return;
        }
        if (call.leaving()) return;
        boolean down = now >= call.arrivesAt();
        if (down && now - call.arrivesAt() < TICK_EVERY) play(level, beacon, SoundEvents.BEACON_ACTIVATE);
        long seconds = (call.leavesAt() - now + 19) / 20;
        if (down) aboard.forEach(p -> tell(p, "leaving", seconds));
        if (down) waiting.forEach(p -> tell(p, "get_in", seconds));
        if (now % LIGHT_EVERY < TICK_EVERY) light(level, pad, down ? BOARDING : ON_ITS_WAY);
    }

    /** Lights the edge of {@code pad}, for whoever is near. */
    private static void light(ServerLevel level, PickupQuery.Pad pad, DustParticleOptions dust) {
        Vec3 c = middle(pad);
        double side = pad.radius() + 0.5;
        List<ServerPlayer> near = level.players().stream().filter(p -> p.position().closerThan(c, LIT_RANGE)).toList();
        for (ServerPlayer p : near) {
            for (double along = -side; along < side; along += 0.5) {
                dot(level, p, dust, c, along, -side);
                dot(level, p, dust, c, -along, side);
                dot(level, p, dust, c, -side, -along);
                dot(level, p, dust, c, side, along);
            }
        }
    }

    private static void dot(ServerLevel level, ServerPlayer player, DustParticleOptions dust, Vec3 centre, double dx, double dz) {
        level.sendParticles(player, dust, true, centre.x + dx, centre.y + 0.15, centre.z + dz, 1, 0, 0, 0, 0);
    }

    private static void play(ServerLevel level, BlockPos at, SoundEvent sound) {
        level.playSound(null, at, sound, SoundSource.BLOCKS, 2, 1);
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("apoc_raid.extraction.pickup." + key, args), true);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        CALLS.clear();
    }
}
