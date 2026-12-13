package dev.apoc.ark.voyage;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPlaces;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * The ark's voyages (M3a): from the anchor it is moored at to another, as a {@link VoyagePlan}.
 *
 * <ol>
 *   <li><b>Departing</b>: ordered ({@code /apoc_ark voyage to}), everyone is told, and again as it nears; it sets off
 *   {@code [voyage] departSeconds} later. It is still moored meanwhile: pods and the ferry go down as ever, and
 *   {@code /apoc_ark voyage cancel} calls it off.</li>
 *   <li><b>Flying</b>: out to its destination at {@code [voyage] speed}. The destination's landing area is generated in
 *   the background from the moment it is ordered ({@link LandingPregen}, as for any new anchor).</li>
 *   <li><b>Holding</b>: reaching the destination before that is done, it circles it until it is.</li>
 *   <li><b>Arriving</b>: once it is, it spirals in, and moors there: the anchor is the destination from then on
 *   ({@link ArkVoyage}), and so is everything round it (the landing area, the camp, the safehouses the ferry goes to).
 *   A camp comes there by itself the first time ({@code Camps}); the old one stays.</li>
 * </ol>
 *
 * From setting off until it moors, nobody goes down ({@link #underWay}); coming back aboard (extracting, a pickup by
 * the ferry) works all the while. The anchor apoc-ark reports to the other mods ({@code ArkQuery}) is the old one until
 * it moors. Clients get the plan when it changes and draw the rest themselves; aboard, the wind blows with apoc-fx.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Voyages {
    private static final Logger LOG = LogUtils.getLogger();
    /** The atmosphere aboard while it flies: apoc-fx's source and profile. */
    public static final ResourceLocation WIND_SOURCE = ApocArk.id("voyage"), WIND = ApocArk.id("voyage_wind");
    /** How long before setting off everyone is told again, in seconds. */
    private static final int[] COUNTDOWN = {120, 60, 30, 10};
    /** Ticks between looks at the wind aboard, and between telling clients how far the destination has been prepared. */
    private static final int WIND_EVERY = 10, PROGRESS_EVERY = 20;

    /** The last tick looked at: what happened since is announced; null right after the server starts. */
    private static @Nullable Long lastTick;
    /** What clients were last told. */
    private static Optional<VoyagePlan> told = Optional.empty();
    private static int toldPercent = -1;
    /** The wind last put on each player aboard. */
    private static final Map<UUID, Wind> WINDS = new HashMap<>();

    private Voyages() {}

    /** The wind on a player: in which dimension, how strong, blowing which way. */
    private record Wind(ResourceKey<Level> dimension, float strength, float yaw) {}

    // ---- Asking.

    /** The voyage planned or under way, if any. */
    public static Optional<VoyagePlan> plan(MinecraftServer server) {
        return ArkVoyage.get(server).plan(ArkConfig.ship());
    }

    /** The world's game time, which voyages go by. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** Whether the ark is on its way: set off and not moored yet. Nobody goes down meanwhile. */
    public static boolean underWay(MinecraftServer server) {
        return plan(server).filter(p -> now(server) >= p.departs()).isPresent();
    }

    /** The landing area it is bound for, while a voyage is planned or under way. */
    public static Optional<LandingArea> destination(MinecraftServer server) {
        ArkConfig.Ship ship = ArkConfig.ship();
        return ArkVoyage.get(server).plan(ship).map(p -> destinationOf(p, ship));
    }

    /** The landing area {@code plan} is bound for, under {@code ship}'s config. */
    public static LandingArea destinationOf(VoyagePlan plan, ArkConfig.Ship ship) {
        return new LandingArea(plan.surface(), plan.toX(), plan.toZ(), ship.landingRadius());
    }

    /** How far the destination's landing area has been prepared, 0–100. */
    public static int percent(MinecraftServer server, LandingArea area) {
        if (LandingPregen.done(server, area)) return 100;
        return LandingPregen.progress().filter(p -> p.area().equals(area)).map(LandingPregen.Progress::percent).orElse(0);
    }

    // ---- Ordering.

    /** What came of an order: the voyage, or why there is none. */
    public record Order(Optional<VoyagePlan> plan, @Nullable Component refusal) {
        static Order refused(String key) {
            return new Order(Optional.empty(), Component.translatable(key));
        }
    }

    /**
     * How long the ark still stays where it moored before another voyage may be proposed ({@code [voyage]
     * minStayMinutes}), in ticks; 0 once it has stayed long enough, or if it has not moored anywhere yet. An operator's
     * order does not wait.
     */
    public static long stayLeft(MinecraftServer server) {
        if (plan(server).isPresent()) return 0;
        long at = ArkVoyage.get(server).mooredAt(ArkConfig.ship());
        return at < 0 ? 0 : Math.max(0, at + ArkConfig.chart().minStayTicks() - now(server));
    }

    /**
     * Orders a voyage to {@code x, z} on the surface (moved in from the world's edge as an anchor is): the captain's order,
     * an operator's ({@code /apoc_ark voyage to}), with no vote, no wait after mooring, and no fuel burnt.
     */
    public static Order start(MinecraftServer server, int x, int z) {
        return start(server, x, z, 0);
    }

    /** As {@link #start(MinecraftServer, int, int)}, burning {@code fuel} from the tank as it sets off: a voyage voted for. */
    public static Order start(MinecraftServer server, int x, int z, int fuel) {
        ArkConfig.Ship ship = ArkConfig.ship();
        LandingArea here = LandingArea.current(server).orElse(null);
        if (here == null) return Order.refused("apoc_ark.command.landing.none");
        if (ArkVoyage.get(server).plan(ship).isPresent()) return Order.refused("apoc_ark.voyage.already");
        // Not even the captain sails without an engine.
        if (!HullModules.working(server, HullModule.ENGINE)) return Order.refused("apoc_ark.module.engine_down");
        LandingArea there = LandingArea.around(ship.surface(), x, z, ship.landingRadius());
        if (there.centerX() == here.centerX() && there.centerZ() == here.centerZ()) return Order.refused("apoc_ark.voyage.already_there");
        ArkConfig.Voyage config = ArkConfig.voyage();
        VoyagePlan plan = VoyagePlan.of(ship.surface(), here.centerX(), here.centerZ(), there.centerX(), there.centerZ(), now(server),
                config.departTicks(), config.speed(), config.minFlightTicks(), config.holdRadius());
        ArkVoyage.get(server).start(ship, plan, fuel);
        LOG.info("The ark is to sail from {} {} to {} {} on {} ({} blocks), setting off in {} s, burning {} fuel", plan.fromX(), plan.fromZ(), plan.toX(),
                plan.toZ(), plan.surface().location(), Math.round(plan.length()), config.departTicks() / 20, fuel);
        broadcast(server, Component.translatable("apoc_ark.voyage.ordered", duration(config.departTicks()), plan.toX(), plan.toZ(),
                Math.round(plan.length())));
        // Setting off at once, at a tick already looked at: the tick will not tell of it.
        if (lastTick != null && plan.departs() <= lastTick) broadcast(server, Component.translatable("apoc_ark.voyage.set_off", plan.toX(), plan.toZ()));
        if (now(server) >= plan.departs()) burn(server);
        sync(server, Optional.of(plan));
        return new Order(Optional.of(plan), null);
    }

    /** Calls off a voyage that has not set off yet. False if there is none, or it has. */
    public static boolean cancel(MinecraftServer server) {
        VoyagePlan plan = plan(server).orElse(null);
        if (plan == null || now(server) >= plan.departs()) return false;
        ArkVoyage.get(server).cancel();
        LOG.info("The voyage to {} {} is called off", plan.toX(), plan.toZ());
        broadcast(server, Component.translatable("apoc_ark.voyage.cancelled"));
        sync(server, Optional.empty());
        return true;
    }

    // ---- Every tick.

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        ArkConfig.Ship ship = ArkConfig.ship();
        ArkVoyage state = ArkVoyage.get(server);
        if (state.staleFor(ship)) {
            LOG.warn("[ark] surface or anchor changed in the config: the ark is back where the config puts it, and a voyage under way is dropped");
            state.forget();
            // Where it is first, then that there is no voyage: clients never see it back where it was.
            ArkPlaces.sendNow(server);
        }
        long now = now(server);
        long last = lastTick == null ? now : lastTick;
        lastTick = now;
        VoyagePlan plan = state.plan(ship).orElse(null);
        if (plan != null) {
            LandingArea there = destinationOf(plan, ship);
            announce(server, plan, there, last, now);
            if (now >= plan.departs()) burn(server);
            if (plan.spiralStart() < 0 && LandingPregen.done(server, there)) {
                plan = plan.spiralFrom(now);
                state.update(plan);
                LOG.info("The landing area at {} {} is ready: the ark moors there at tick {}", plan.toX(), plan.toZ(), plan.arrives());
                if (plan.spiralStart() == now) broadcast(server, Component.translatable("apoc_ark.voyage.arriving", plan.toX(), plan.toZ()));
            }
            if (plan.arrives() >= 0 && now >= plan.arrives()) {
                state.moor(plan, now);
                LOG.info("The ark has moored at {} {} on {}", plan.toX(), plan.toZ(), plan.surface().location());
                // Where it is now first, then that the voyage is over: clients never see it back where it set off from.
                ArkPlaces.sendNow(server);
                broadcast(server, Component.translatable("apoc_ark.voyage.moored", plan.toX(), plan.toZ()));
                told = Optional.empty();
                toldPercent = -1;
                for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, Optional.empty(), -1, true);
                plan = null;
            }
        }
        Optional<VoyagePlan> current = Optional.ofNullable(plan);
        if (!current.equals(told)) sync(server, current);
        else if (plan != null && server.getTickCount() % PROGRESS_EVERY == 0) {
            if (percent(server, destinationOf(plan, ship)) != toldPercent) sync(server, current);
        }
        if (server.getTickCount() % WIND_EVERY == 0) blow(server, plan, now);
    }

    /** Tells everyone what happened between {@code last} (not included) and {@code now}. */
    private static void announce(MinecraftServer server, VoyagePlan plan, LandingArea there, long last, long now) {
        for (int seconds : COUNTDOWN) {
            long at = plan.departs() - seconds * 20L;
            if (at > plan.ordered() && last < at && at <= now) broadcast(server, Component.translatable("apoc_ark.voyage.departing_in", duration(seconds * 20)));
        }
        if (last < plan.departs() && plan.departs() <= now) {
            LOG.info("The ark sets off for {} {}", plan.toX(), plan.toZ());
            broadcast(server, Component.translatable("apoc_ark.voyage.set_off", plan.toX(), plan.toZ()));
        }
        long holds = (long) Math.ceil(plan.holdFrom());
        if (last < holds && holds <= now && (plan.spiralStart() < 0 || plan.spiralStart() > holds)) {
            int percent = percent(server, there);
            LOG.info("The ark is over {} {} and holds there until the landing area is ready ({}%)", plan.toX(), plan.toZ(), percent);
            tellAboard(server, Component.translatable("apoc_ark.voyage.holding", percent));
        }
        if (plan.spiralStart() >= 0 && last < plan.spiralStart() && plan.spiralStart() <= now) {
            broadcast(server, Component.translatable("apoc_ark.voyage.arriving", plan.toX(), plan.toZ()));
        }
    }

    /** The voyage under way has set off: it burns the fuel it is due, if it has not yet, and everyone is told how much. */
    private static void burn(MinecraftServer server) {
        ArkVoyage state = ArkVoyage.get(server);
        if (state.fuelDue() <= 0) return;
        int paid = state.payFuel();
        LOG.info("The ark burnt {} fuel setting off; {} left in the tank", paid, state.fuel());
        broadcast(server, Component.translatable("apoc_ark.voyage.fuel_burnt", paid, state.fuel()));
    }

    /** A time in ticks, said in minutes and seconds. */
    public static Component duration(long ticks) {
        long seconds = (ticks + 19) / 20;
        if (seconds < 60) return Component.translatable("apoc_ark.voyage.seconds", seconds);
        if (seconds % 60 == 0) return Component.translatable("apoc_ark.voyage.minutes", seconds / 60);
        return Component.translatable("apoc_ark.voyage.minutes_seconds", seconds / 60, seconds % 60);
    }

    private static void broadcast(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    private static void tellAboard(MinecraftServer server, Component message) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level().dimension().equals(ArkDimension.key())) player.sendSystemMessage(message);
        }
    }

    // ---- The wind aboard.

    /**
     * Puts the wind on the players aboard while it flies (apoc-fx's atmosphere {@link #WIND}): as strong as it is fast,
     * blowing from the bow. apoc-fx eases each change, so a look every {@value #WIND_EVERY} ticks is smooth.
     */
    private static void blow(MinecraftServer server, @Nullable VoyagePlan plan, long now) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ResourceKey<Level> dimension = player.level().dimension();
            boolean aboard = dimension.equals(ArkDimension.key());
            float strength = plan == null || !aboard ? 0 : Math.round(plan.throttle(now) * 50) / 50f;
            Wind had = WINDS.get(player.getUUID());
            if (strength <= 0) {
                if (had != null && had.dimension().equals(dimension)) Atmosphere.clear(player, WIND_SOURCE, 40);
                WINDS.remove(player.getUUID());
                continue;
            }
            float yaw = windYaw(plan, now);
            Wind want = new Wind(dimension, strength, yaw);
            AtmosphereOptions options = AtmosphereOptions.NONE.withWindDirection(yaw);
            if (had == null || !had.dimension().equals(dimension)) {
                Atmosphere.set(player, WIND_SOURCE, WIND, strength, 2 * WIND_EVERY, 0, options);
            } else if (Math.abs(had.strength() - strength) >= 0.02f || Math.abs(Mth.wrapDegrees(had.yaw() - yaw)) >= 2) {
                Atmosphere.strength(player, WIND_SOURCE, strength, 2 * WIND_EVERY, options);
            } else {
                continue;
            }
            WINDS.put(player.getUUID(), want);
        }
    }

    /** Which way the wind blows aboard at {@code time}: from the bow, against the way it goes (a vanilla yaw). */
    static float windYaw(VoyagePlan plan, double time) {
        VoyagePlan.Point p = plan.at(time);
        double vx = p.vx(), vz = p.vz();
        if (Math.abs(vx) + Math.abs(vz) < 1e-9) {
            vx = plan.toX() - plan.fromX();
            vz = plan.toZ() - plan.fromZ();
        }
        // Towards (-vx, -vz): a yaw of atan2(-dx, dz).
        return (float) Math.toDegrees(Math.atan2(vx, -vz));
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WINDS.remove(player.getUUID());
        Optional<VoyagePlan> plan = plan(player.server);
        send(player, plan, plan.map(p -> percent(player.server, destinationOf(p, ArkConfig.ship()))).orElse(-1), false);
    }

    /** A client drops its atmospheres on a change of dimension: the wind is put on again if they are aboard. */
    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        WINDS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        WINDS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        lastTick = null;
        told = Optional.empty();
        toldPercent = -1;
        WINDS.clear();
    }

    // ---- Telling clients.

    /**
     * The voyage under way (none: moored), how far its destination has been prepared (0–100; -1 with none), and whether
     * it has just moored at the end of one (not been called off or dropped).
     */
    public record VoyagePayload(Optional<VoyagePlan> plan, int percent, boolean moored) implements CustomPacketPayload {
        public static final Type<VoyagePayload> TYPE = new Type<>(ApocArk.id("voyage"));
        public static final StreamCodec<ByteBuf, VoyagePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(VoyagePlan.STREAM_CODEC), VoyagePayload::plan,
                ByteBufCodecs.VAR_INT, VoyagePayload::percent,
                ByteBufCodecs.BOOL, VoyagePayload::moored,
                VoyagePayload::new);

        @Override
        public Type<VoyagePayload> type() {
            return TYPE;
        }
    }

    @EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        private Registration() {}

        /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(VoyagePayload.TYPE, VoyagePayload.STREAM_CODEC,
                    (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.voyage.VoyageClient.receive(p.plan(), p.percent(), p.moored())));
        }
    }

    private static void sync(MinecraftServer server, Optional<VoyagePlan> plan) {
        int percent = plan.map(p -> percent(server, destinationOf(p, ArkConfig.ship()))).orElse(-1);
        told = plan;
        toldPercent = percent;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, plan, percent, false);
    }

    private static void send(ServerPlayer player, Optional<VoyagePlan> plan, int percent, boolean moored) {
        if (player.connection == null || !player.connection.hasChannel(VoyagePayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, new VoyagePayload(plan, percent, moored));
    }

    /** For the GameTests: what the server last told clients about the voyage. */
    public static Optional<VoyagePlan> told() {
        return told;
    }

    /** For the GameTests: forgets the ticks seen and the winds put on, as a server that has just started. */
    public static void restartedForTests() {
        lastTick = null;
        WINDS.clear();
    }
}
