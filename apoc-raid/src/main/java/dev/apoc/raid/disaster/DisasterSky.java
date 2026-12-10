package dev.apoc.raid.disaster;

import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.DisasterWindSound;
import dev.apoc.raid.region.Regions;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * What players see and hear of a disaster (M2). Every {@link #EVERY} ticks each player's place in it is worked out: the
 * disaster's own atmosphere as strong as it is there, its warning one as strongly as its signs show ({@link Storm#signs}),
 * the wind, and where the eye lies. apoc-fx ({@link Atmosphere}) keeps no state and eases every change by itself, so this
 * remembers what each player was last told and sends only what changed; it starts over after a login or in another
 * dimension, when the client has dropped it all. A respawn in the same dimension drops nothing there, so nothing is
 * forgotten here. The wind's sound goes the same way ({@link DisasterWind}).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class DisasterSky {
    /** Who asks apoc-fx for a disaster's own atmosphere, and for its warning one; together they blend. */
    public static final ResourceLocation DISASTER = ApocRaid.id("disaster"), WARNING = ApocRaid.id("disaster_warning");
    /** Ticks between two looks at the players. */
    static final int EVERY = 10;
    /** Ticks a change takes on the client: longer than the looks are apart, so one runs into the next. */
    static final int EASE = 20;
    /** Ticks it takes to go altogether (a stop, the edge of it all). */
    static final int CLEAR = 60;
    /** Smaller changes of strength, and of the wind in degrees, wait. */
    private static final float STEP = 0.02f, TURN = 2;
    /** The wind is heard at this much of the disaster's own while there are only signs of it. */
    private static final float SIGNS_VOLUME = 0.35f;

    /** Where it goes: apoc-fx and the network, or a GameTest listening in. */
    public interface Screen {
        void set(ServerPlayer player, ResourceLocation source, ResourceLocation profile, float strength, int ticks, AtmosphereOptions options);

        void strength(ServerPlayer player, ResourceLocation source, float strength, int ticks, AtmosphereOptions options);

        void clear(ServerPlayer player, ResourceLocation source, int ticks);

        void wind(ServerPlayer player, DisasterWind wind);
    }

    private static final Screen FX = new Screen() {
        @Override
        public void set(ServerPlayer player, ResourceLocation source, ResourceLocation profile, float strength, int ticks, AtmosphereOptions options) {
            Atmosphere.set(player, source, profile, strength, ticks, 0, options);
        }

        @Override
        public void strength(ServerPlayer player, ResourceLocation source, float strength, int ticks, AtmosphereOptions options) {
            Atmosphere.strength(player, source, strength, ticks, options);
        }

        @Override
        public void clear(ServerPlayer player, ResourceLocation source, int ticks) {
            Atmosphere.clear(player, source, ticks);
        }

        @Override
        public void wind(ServerPlayer player, DisasterWind wind) {
            if (player.connection != null && player.connection.hasChannel(DisasterWind.TYPE)) PacketDistributor.sendToPlayer(player, wind);
        }
    };

    /** An atmosphere a player was last told of. */
    private record Shown(ResourceLocation profile, float strength, float wind, boolean towards) {}

    /** What one player was last told, in one dimension: by source, and the wind's sound. */
    private static final class Told {
        final ResourceKey<Level> dimension;
        final Map<ResourceLocation, Shown> shown = new HashMap<>();
        DisasterWind wind = DisasterWind.STILL;

        Told(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }
    }

    private static final Map<UUID, Told> TOLD = new HashMap<>();
    private static Screen screen = FX;

    private DisasterSky() {}

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(DisasterWind.TYPE, DisasterWind.STREAM_CODEC, (payload, context) ->
                        context.enqueueWork(() -> DisasterWindSound.receive(payload))));
    }

    /** For the GameTests: everything goes to {@code listener} instead; null to go back. */
    public static void setTestScreen(@Nullable Screen listener) {
        screen = listener == null ? FX : listener;
        TOLD.clear();
    }

    /** Looks at every player, and tells those for whom something changed. */
    public static void look(MinecraftServer server) {
        Storm s = RaidConfig.disasters().enabled() ? Disasters.current(server) : null;
        Optional<DisasterKind> kind = s == null ? Optional.empty() : Disasters.kind(s.kind());
        long now = Regions.now(server);
        int size = RegionPos.sizeBlocks();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            float strength = 0, signs = 0, yaw = 0;
            AtmosphereOptions options = AtmosphereOptions.NONE;
            boolean towards = false;
            if (s != null && kind.isPresent() && player.serverLevel().dimension() == s.dimension()) {
                strength = s.intensity(player.getX(), player.getZ(), now, size);
                signs = s.signs(player.getX(), player.getZ(), now, size);
                yaw = s.wind(now);
                options = options.withWindDirection(yaw);
                // Over the eye itself it is all round, and the way to its middle would swing about underfoot.
                towards = !RegionPos.of(player.blockPosition()).equals(s.eye());
                if (towards) {
                    BlockPos eye = s.eye().center(0);
                    options = options.withHazeToward(eye.getX() + 0.5, eye.getZ() + 0.5);
                }
            }
            ResourceKey<Level> dimension = player.serverLevel().dimension();
            Told told = TOLD.get(player.getUUID());
            if (told == null || told.dimension != dimension) {
                TOLD.remove(player.getUUID());
                if (strength <= 0 && signs <= 0) continue;
                TOLD.put(player.getUUID(), told = new Told(dimension));
            }
            show(player, told, DISASTER, kind.flatMap(DisasterKind::atmosphere), strength, options, yaw, towards);
            show(player, told, WARNING, kind.flatMap(DisasterKind::warningAtmosphere), signs, options, yaw, towards);
            blow(player, told, kind.flatMap(k -> k.sounds().loop()), Math.max(strength, signs * SIGNS_VOLUME));
            if (told.shown.isEmpty() && told.wind.sound().isEmpty()) TOLD.remove(player.getUUID());
        }
    }

    private static void show(ServerPlayer player, Told told, ResourceLocation source, Optional<ResourceLocation> profile, float strength,
                             AtmosphereOptions options, float wind, boolean towards) {
        Shown was = told.shown.get(source);
        if (profile.isEmpty() || strength <= 0) {
            if (was == null) return;
            told.shown.remove(source);
            screen.clear(player, source, CLEAR);
            return;
        }
        Shown is = new Shown(profile.get(), strength, wind, towards);
        if (was == null || !was.profile().equals(is.profile())) {
            screen.set(player, source, is.profile(), strength, EASE, options);
        } else if (changed(was.strength(), strength) || Math.abs(was.wind() - wind) >= TURN || was.towards() != towards) {
            screen.strength(player, source, strength, EASE, options);
        } else {
            return;
        }
        told.shown.put(source, is);
    }

    private static void blow(ServerPlayer player, Told told, Optional<ResourceLocation> sound, float volume) {
        DisasterWind is = sound.isEmpty() || volume <= 0 ? DisasterWind.STILL : new DisasterWind(sound, volume);
        if (is.sound().equals(told.wind.sound()) && !changed(told.wind.volume(), is.volume())) return;
        told.wind = is;
        screen.wind(player, is);
    }

    /** Enough to be worth sending; all the way up always is. */
    private static boolean changed(float was, float is) {
        return Math.abs(was - is) >= STEP || is >= 1 && was < 1;
    }

    /** The client has dropped what it was shown, or is gone: the next look tells it afresh. */
    private static void forget(ServerPlayer player) {
        TOLD.remove(player.getUUID());
    }

    @SubscribeEvent
    static void onLogIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forget(player);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        TOLD.clear();
    }
}
