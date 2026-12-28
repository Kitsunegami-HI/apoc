package dev.apoc.instance;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The screen at every way into an instance ({@link Entrance}): what it is, who is in it, where to come in (the gate, or a
 * deploy point that is on), and closing it. The squad's is opened as the screen is, if there is none yet, so that it is being
 * put up while they choose. What takes them there is the way in's ({@link Go}). The server checks again whatever is chosen.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Doors {
    /** What takes whoever stands at a way in to the marker {@code at} of {@code instance}. */
    interface Go {
        void to(Instance instance, String at);
    }

    /** At which instance's way in someone has the screen open, and what takes them in there. */
    private record Before(int instance, Go go) {}

    private static final Map<UUID, Before> BEFORE = new HashMap<>();

    private Doors() {}

    /** Opens the screen for {@code player} at a way into {@code kind}: their squad's, opened now if there is none. */
    static void open(ServerPlayer player, ResourceLocation kind, Go go) {
        Instances instances = Instances.of(player.server);
        Instance instance = instances.of(player, kind).orElse(null);
        if (instance == null) {
            Instances.Opened opened = instances.open(kind, player);
            instance = opened.instance();
            if (instance == null) {
                player.displayClientMessage(opened.why(), true);
                return;
            }
        }
        if (player.connection == null || !player.connection.hasChannel(Screen.TYPE)) return;
        BEFORE.put(player.getUUID(), new Before(instance.id(), go));
        PacketDistributor.sendToPlayer(player, screen(instances, instance));
    }

    private static Screen screen(Instances instances, Instance instance) {
        InstanceKind kind = instance.kind().orElseThrow();
        List<Way> ways = new ArrayList<>();
        ways.add(new Way(kind.gate(), Component.translatable("apoc_instance.door.gate"), Component.empty(), true));
        for (InstanceKind.DeployPoint point : kind.deployPoints()) {
            boolean on = instance.active().contains(point.at());
            ways.add(new Way(point.at(), point.name(), Component.translatable(on ? "apoc_instance.door.on" : "apoc_instance.door.off"), on));
        }
        int left = Math.max(0, kind.emptyMinutes() - instance.emptyTicks() / 1200);
        return new Screen(instance.id(), kind.name(), ways, instances.inside(instance).stream().map(ServerPlayer::getDisplayName).toList(), kind.mostPlayers(), left);
    }

    /**
     * Why {@code player} may not go into {@code instance} now; empty if they may.
     *
     * @param coming who is on the way there already
     */
    static Optional<Component> refusal(ServerPlayer player, Instance instance, Collection<UUID> coming) {
        if (instance.over()) return Optional.of(Component.translatable("apoc_instance.over"));
        if (!instance.admits(player)) return Optional.of(Component.translatable("apoc_instance.door.not_yours"));
        int most = instance.kind().map(InstanceKind::mostPlayers).orElse(0);
        List<UUID> inside = new ArrayList<>(Instances.of(player.server).inside(instance).stream().map(ServerPlayer::getUUID).toList());
        coming.stream().filter(id -> !inside.contains(id)).forEach(inside::add);
        inside.remove(player.getUUID());
        return inside.size() >= most ? Optional.of(Component.translatable("apoc_instance.door.full", most)) : Optional.empty();
    }

    /** What {@code player} chose on the screen they were last sent. */
    public static void choose(ServerPlayer player, Choice choice) {
        Before before = BEFORE.remove(player.getUUID());
        if (before == null || before.instance != choice.instance) return;
        Instances instances = Instances.of(player.server);
        Instance instance = instances.get(choice.instance).orElse(null);
        if (instance != null && !instance.over() && instance.admits(player) && choice.at.isEmpty()) {
            instances.tell(instance, Component.translatable("apoc_instance.over.closed", player.getDisplayName(), instance.name()));
            instances.close(instance);
            return;
        }
        String at = choice.at.orElse("");
        Component no = instance == null ? Component.translatable("apoc_instance.over") : refusal(player, instance, List.of()).orElse(null);
        if (no == null && !instance.active().contains(at) && instance.kind().filter(kind -> kind.gate().equals(at)).isEmpty()) no = Component.translatable("apoc_instance.door.off");
        if (no != null) player.displayClientMessage(no, true);
        else before.go.to(instance, at);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BEFORE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        BEFORE.clear();
    }

    // ---- On the wire.

    /** Somewhere to come in. {@code open}: whether one can. */
    public record Way(String at, Component name, Component state, boolean open) {
        static final StreamCodec<RegistryFriendlyByteBuf, Way> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Way::at,
                ComponentSerialization.STREAM_CODEC, Way::name,
                ComponentSerialization.STREAM_CODEC, Way::state,
                ByteBufCodecs.BOOL, Way::open,
                Way::new);
    }

    /**
     * Opens the screen.
     *
     * @param instance its number, sent back with the choice
     * @param inside   who is in it
     * @param most     how many may be
     * @param left     with nobody in it: in how many minutes it closes
     */
    public record Screen(int instance, Component name, List<Way> ways, List<Component> inside, int most, int left) implements CustomPacketPayload {
        public static final Type<Screen> TYPE = new Type<>(ApocInstance.id("door"));
        static final StreamCodec<RegistryFriendlyByteBuf, Screen> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Screen::instance,
                ComponentSerialization.STREAM_CODEC, Screen::name,
                Way.CODEC.apply(ByteBufCodecs.list()), Screen::ways,
                ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), Screen::inside,
                ByteBufCodecs.VAR_INT, Screen::most,
                ByteBufCodecs.VAR_INT, Screen::left,
                Screen::new);

        @Override
        public Type<Screen> type() {
            return TYPE;
        }
    }

    /** What the player chose: the marker to come in at; none, to close the instance. */
    public record Choice(int instance, Optional<String> at) implements CustomPacketPayload {
        public static final Type<Choice> TYPE = new Type<>(ApocInstance.id("door_choice"));
        static final StreamCodec<RegistryFriendlyByteBuf, Choice> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Choice::instance,
                ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Choice::at,
                Choice::new);

        @Override
        public Type<Choice> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(Screen.TYPE, Screen.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.instance.client.DoorScreen.open(p)));
        r.playToServer(Choice.TYPE, Choice.CODEC, (p, ctx) -> ctx.enqueueWork(() -> choose((ServerPlayer) ctx.player(), p)));
    }
}
