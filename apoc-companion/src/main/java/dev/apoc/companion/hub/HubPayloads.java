package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Skills;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The integrated screen on the wire. The client asks for its view as the screen opens and about once a second while it
 * is open ({@link Ask}; answered at most twice a second); the server builds it for that player alone ({@link HubViews})
 * and sends it. A button is an {@link Act} (one a tick at most): the server does it ({@link HubActions}), and answers with
 * how it went ({@link Notice}) and a fresh view.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class HubPayloads {
    /** The fewest ticks between two views sent for asking. */
    static final int ANSWER_TICKS = 10;
    private static final Map<ServerPlayer, Integer> ANSWERED = new WeakHashMap<>(), ACTED = new WeakHashMap<>();

    private static final Map<ServerPlayer, BondReport> LAST_BOOK = new WeakHashMap<>();
    private static final Map<ServerPlayer, SkillReport> LAST_SKILLS = new WeakHashMap<>();

    private HubPayloads() {}

    /** The client asks for its view. */
    public record Ask() implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ApocCompanion.id("hub_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.unit(new Ask());

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** A button: what, the player or companion it is about, if any, and the outfit picked for her, if it is that. */
    public record Act(HubActions.Kind kind, Optional<UUID> target, Optional<Outfit> outfit, long episode, long value) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ApocCompanion.id("hub_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(HubActions.Kind.class), Act::kind, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Act::target,
                ByteBufCodecs.optional(NeoForgeStreamCodecs.enumCodec(Outfit.class)), Act::outfit,
                ByteBufCodecs.VAR_LONG, Act::episode, ByteBufCodecs.VAR_LONG, Act::value, Act::new);

        public Act(HubActions.Kind kind, Optional<UUID> target, Optional<Outfit> outfit) {
            this(kind, target, outfit, 0, -1);
        }

        public Act(HubActions.Kind kind, Optional<UUID> target) {
            this(kind, target, Optional.empty());
        }

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    /** How a button went: done or not, and what to say. */
    public record Notice(boolean done, Component message) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = new Type<>(ApocCompanion.id("hub_notice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Notice> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Notice::done, ComponentSerialization.TRUSTED_STREAM_CODEC, Notice::message, Notice::new);

        @Override
        public Type<Notice> type() {
            return TYPE;
        }
    }

    /** {@code player} asked for his view: he gets it, unless he got one within {@link #ANSWER_TICKS}. */
    static void asked(ServerPlayer player) {
        int now = player.server.getTickCount();
        Integer last = ANSWERED.get(player);
        if (last != null && now - last < ANSWER_TICKS && now >= last) return;
        send(player);
    }

    /** {@code player} pressed a button: one a tick at most, the rest dropped. */
    static void acted(ServerPlayer player, Act act) {
        int now = player.server.getTickCount();
        Integer last = ACTED.put(player, now);
        if (last != null && last == now) return;
        var outcome = HubActions.act(player, act.kind(), act.target(), act.outfit(), act.episode(), act.value());
        if (player.connection != null && player.connection.hasChannel(Notice.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Notice(outcome.done(), outcome.message()));
        }
        send(player);
    }

    /** Builds {@code player}'s view and sends it, if his client takes it. */
    static void send(ServerPlayer player) {
        ANSWERED.put(player, player.server.getTickCount());
        if (player.connection == null || !player.connection.hasChannel(HubView.TYPE)) return;
        if (player.connection.hasChannel(BondReport.TYPE)) {
            BondReport book = BondReport.of(player);
            if (!book.equals(LAST_BOOK.put(player, book))) PacketDistributor.sendToPlayer(player, book);
        }
        // Not without apoc-skills: then his client says nothing of them.
        if (ApocServices.present(Skills.KEY) && player.connection.hasChannel(SkillReport.TYPE)) {
            SkillReport skills = SkillReport.of(player);
            if (!skills.equals(LAST_SKILLS.put(player, skills))) PacketDistributor.sendToPlayer(player, skills);
        }
        PacketDistributor.sendToPlayer(player, HubViews.build(player));
    }

    /** The client handlers reach the client classes inside lambdas, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(BondReport.TYPE, BondReport.CODEC,
                (p, ctx) -> dev.apoc.companion.client.hub.HubClient.book(p))
                .playToClient(SkillReport.TYPE, SkillReport.STREAM_CODEC, (p, ctx) -> dev.apoc.companion.client.hub.HubClient.skills(p));
        PayloadRegistrar r = event.registrar("4");
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) asked(player);
        }));
        r.playToServer(Act.TYPE, Act.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) acted(player, p);
        }));
        r.playToClient(HubView.TYPE, HubView.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.hub.HubClient.view(p)));
        r.playToClient(Notice.TYPE, Notice.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.hub.HubClient.notice(p)));
    }
}
