package dev.apoc.instance.story;

import dev.apoc.fx.Atmosphere;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What a {@link Story} puts on the screen. At the bottom of it: the hint of the step that is on, for as long as it is and they
 * are inside, and the lines said ({@link Acts.Say}). No window, and nothing stops for it. And its air ({@link Story#atmosphere}),
 * for as long as they are inside.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Shown {
    /** How often it is looked at whose hint has changed, in ticks. */
    private static final int LOOK_EVERY = 5;
    /** The hint each player has on their screen; whoever has none is not in it. */
    private static final Map<UUID, Component> HINTS = new HashMap<>();

    /** Whose air it is, to apoc-fx. */
    static final ResourceLocation AIR = ApocInstance.id("story");
    /** How many ticks it takes to come: as they arrive, from one instance to another beside it, and as a step has another. */
    private static final int AT_ONCE = 6, EASE = 40, TURNS = 200;

    /** The air a player was last given, and where, in which instance (0 for none): their client forgets it as they go to another dimension. */
    private record Given(ResourceKey<Level> dimension, int instance, Optional<ResourceLocation> air) {}

    private static final Map<UUID, Given> AIRS = new HashMap<>();

    private Shown() {}

    /** The hint {@code player} is to have on their screen now. */
    public static Optional<Component> hint(ServerPlayer player) {
        return !player.isAlive() ? Optional.empty() : Instances.around(player).flatMap(instance -> Telling.step(player.serverLevel(), instance)).flatMap(Story.Step::hint);
    }

    /** The air {@code player} is to have now. Unlike the hint the dead keep it: they see the place still, and may come back in it. */
    public static Optional<ResourceLocation> air(ServerPlayer player) {
        return Instances.around(player).flatMap(instance -> instance.story().flatMap(story -> story.air(Telling.at(player.serverLevel(), instance))));
    }

    private static void look(ServerPlayer player) {
        Given now = new Given(player.level().dimension(), Instances.around(player).map(Instance::id).orElse(0), air(player)), had = AIRS.put(player.getUUID(), now);
        boolean stayed = had != null && had.dimension == now.dimension;
        if (now.air.equals(stayed ? had.air : Optional.empty())) return;
        if (now.air.isPresent()) Atmosphere.set(player, AIR, now.air.get(), 1, !stayed ? AT_ONCE : now.instance == had.instance ? TURNS : EASE);
        else Atmosphere.clear(player, AIR, EASE);
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % LOOK_EVERY != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Component hint = hint(player).orElse(null);
            Component had = hint == null ? HINTS.remove(player.getUUID()) : HINTS.put(player.getUUID(), hint);
            if (hint == null ? had != null : !hint.equals(had)) send(player, new Hint(Optional.ofNullable(hint)));
            look(player);
        }
    }

    /** What they have on their screen goes with their game. */
    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HINTS.remove(event.getEntity().getUUID());
        AIRS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        HINTS.clear();
        AIRS.clear();
    }

    // ---- On the wire.

    static void send(ServerPlayer player, CustomPacketPayload what) {
        if (player.connection != null && player.connection.hasChannel(what)) PacketDistributor.sendToPlayer(player, what);
    }

    /** The hint to have on the screen from now on; empty for none. */
    public record Hint(Optional<Component> text) implements CustomPacketPayload {
        public static final Type<Hint> TYPE = new Type<>(ApocInstance.id("hint"));
        static final StreamCodec<RegistryFriendlyByteBuf, Hint> CODEC = ComponentSerialization.OPTIONAL_STREAM_CODEC.map(Hint::new, Hint::text);

        @Override
        public Type<Hint> type() {
            return TYPE;
        }
    }

    /** A line said by {@code who}, on the screen for {@code ticks}. */
    public record Line(Component who, Component line, int ticks) implements CustomPacketPayload {
        public static final Type<Line> TYPE = new Type<>(ApocInstance.id("line"));
        static final StreamCodec<RegistryFriendlyByteBuf, Line> CODEC = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, Line::who,
                ComponentSerialization.STREAM_CODEC, Line::line,
                ByteBufCodecs.VAR_INT, Line::ticks,
                Line::new);

        @Override
        public Type<Line> type() {
            return TYPE;
        }
    }

    /** The client handlers reach the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(Hint.TYPE, Hint.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.instance.client.StoryHud.hint(p)));
        r.playToClient(Line.TYPE, Line.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.instance.client.StoryHud.line(p)));
    }
}
