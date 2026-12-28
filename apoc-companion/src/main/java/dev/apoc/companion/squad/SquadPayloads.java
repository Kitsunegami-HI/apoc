package dev.apoc.companion.squad;

import dev.apoc.companion.ApocCompanion;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The squad command key on the wire: the client's taps and wheel orders, and what squad mates are shown; and companions' subtitles. */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class SquadPayloads {
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> NAME = ByteBufCodecs.optional(ComponentSerialization.TRUSTED_STREAM_CODEC);
    private static final StreamCodec<FriendlyByteBuf, Optional<OrderKind>> ORDER = ByteBufCodecs.optional(NeoForgeStreamCodecs.enumCodec(OrderKind.class));
    private static final StreamCodec<FriendlyByteBuf, Optional<Engagement>> ENGAGEMENT = ByteBufCodecs.optional(NeoForgeStreamCodecs.enumCodec(Engagement.class));

    private SquadPayloads() {}

    /** The player tapped the key, aiming at {@code aim}: a ping. */
    public record PingPayload(Aim aim) implements CustomPacketPayload {
        public static final Type<PingPayload> TYPE = new Type<>(ApocCompanion.id("ping"));
        public static final StreamCodec<FriendlyByteBuf, PingPayload> STREAM_CODEC = Aim.STREAM_CODEC.map(PingPayload::new, PingPayload::aim);

        @Override
        public Type<PingPayload> type() {
            return TYPE;
        }
    }

    /** The player gave {@code entry} from the wheel, which opened on {@code aim}. */
    public record WheelPayload(Aim aim, WheelEntry entry) implements CustomPacketPayload {
        public static final Type<WheelPayload> TYPE = new Type<>(ApocCompanion.id("wheel"));
        public static final StreamCodec<FriendlyByteBuf, WheelPayload> STREAM_CODEC = StreamCodec.composite(
                Aim.STREAM_CODEC, WheelPayload::aim, NeoForgeStreamCodecs.enumCodec(WheelEntry.class), WheelPayload::entry, WheelPayload::new);

        @Override
        public Type<WheelPayload> type() {
            return TYPE;
        }
    }

    /**
     * The player turned the mouse wheel {@code step} notches holding the key (down the list: more than 0): whom his orders
     * are for steps on ({@link Squads#step}).
     */
    public record RecipientPayload(int step) implements CustomPacketPayload {
        public static final Type<RecipientPayload> TYPE = new Type<>(ApocCompanion.id("recipient"));
        public static final StreamCodec<FriendlyByteBuf, RecipientPayload> STREAM_CODEC = ByteBufCodecs.VAR_INT.<FriendlyByteBuf>cast()
                .map(RecipientPayload::new, RecipientPayload::step);

        @Override
        public Type<RecipientPayload> type() {
            return TYPE;
        }
    }

    /**
     * A squad mate's ping, to show: it takes the place of the one before from the same player.
     *
     * @param author who pinged, and {@code name} his name
     * @param pos    where; an entity's feet for one on an entity, which the mark follows while the client has it
     * @param entity the entity's network id, or -1
     * @param order  the order it carries, if any
     * @param to     the companion the order is for; empty for the whole squad
     * @param ticks  how long it shows
     */
    public record MarkPayload(UUID author, String name, PingKind kind, Vec3 pos, int entity, Optional<OrderKind> order, Optional<Component> to, int ticks)
            implements CustomPacketPayload {
        public static final Type<MarkPayload> TYPE = new Type<>(ApocCompanion.id("mark"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarkPayload> STREAM_CODEC = StreamCodec.of((buf, p) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, p.author());
            buf.writeUtf(p.name());
            buf.writeEnum(p.kind());
            buf.writeVec3(p.pos());
            buf.writeVarInt(p.entity());
            ORDER.encode(buf, p.order());
            NAME.encode(buf, p.to());
            buf.writeVarInt(p.ticks());
        }, buf -> new MarkPayload(UUIDUtil.STREAM_CODEC.decode(buf), buf.readUtf(), buf.readEnum(PingKind.class), buf.readVec3(), buf.readVarInt(),
                ORDER.decode(buf), NAME.decode(buf), buf.readVarInt()));

        @Override
        public Type<MarkPayload> type() {
            return TYPE;
        }
    }

    /**
     * A squad mate gave an order that is about no spot (follow, regroup, hold where they stand), or changed his rule of
     * engagement: a line on the screen.
     */
    public record NotePayload(UUID author, String name, Optional<OrderKind> order, Optional<Component> to, Optional<Engagement> engagement)
            implements CustomPacketPayload {
        public static final Type<NotePayload> TYPE = new Type<>(ApocCompanion.id("note"));
        public static final StreamCodec<RegistryFriendlyByteBuf, NotePayload> STREAM_CODEC = StreamCodec.of((buf, p) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, p.author());
            buf.writeUtf(p.name());
            ORDER.encode(buf, p.order());
            NAME.encode(buf, p.to());
            ENGAGEMENT.encode(buf, p.engagement());
        }, buf -> new NotePayload(UUIDUtil.STREAM_CODEC.decode(buf), buf.readUtf(), ORDER.decode(buf), NAME.decode(buf), ENGAGEMENT.decode(buf)));

        @Override
        public Type<NotePayload> type() {
            return TYPE;
        }
    }

    /**
     * The player's own command state, for his screen: the rule of engagement, and the companion he has selected (her
     * network id and name; -1 and empty for none).
     */
    public record StatePayload(Engagement engagement, int selected, Optional<Component> selectedName, boolean downtime, int searching, int valueMode) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(ApocCompanion.id("squad_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(Engagement.class), StatePayload::engagement, ByteBufCodecs.VAR_INT, StatePayload::selected,
                NAME, StatePayload::selectedName, ByteBufCodecs.BOOL, StatePayload::downtime,
                ByteBufCodecs.VAR_INT, StatePayload::searching, ByteBufCodecs.VAR_INT, StatePayload::valueMode, StatePayload::new);

        @Override
        public Type<StatePayload> type() {
            return TYPE;
        }
    }

    /** The client handlers reach the client classes inside lambdas, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        // 2: subtitles carry her recording (speech.VoiceTable).
        // 3: supply pods (PingKind.SUPPLY, OrderKind.RESUPPLY, WheelEntry.RESUPPLY).
        // 4: downtime flag and meal commands.
        // 6: downtime interactions and shared carry poses.
        PayloadRegistrar r = event.registrar("11");
        r.playToServer(PingPayload.TYPE, PingPayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) Squads.ping(player, p.aim());
        }));
        r.playToServer(WheelPayload.TYPE, WheelPayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) Squads.wheel(player, p.aim(), p.entry());
        }));
        r.playToServer(RecipientPayload.TYPE, RecipientPayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) Squads.step(player, Integer.signum(p.step()));
        }));
        r.playToClient(MarkPayload.TYPE, MarkPayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.squad.SquadClient.mark(p)));
        r.playToClient(NotePayload.TYPE, NotePayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.squad.SquadClient.note(p)));
        r.playToClient(StatePayload.TYPE, StatePayload.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.squad.SquadClient.state(p)));
        // What companions say, as subtitles and in their voices (speech.Speech), and the sounds they make (speech.Reactions).
        r.playToClient(dev.apoc.companion.speech.SubtitlePayload.TYPE, dev.apoc.companion.speech.SubtitlePayload.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    dev.apoc.companion.client.speech.Subtitles.show(p);
                    dev.apoc.companion.client.speech.Voices.line(p);
                }));
        r.playToClient(dev.apoc.companion.speech.ReactionPayload.TYPE, dev.apoc.companion.speech.ReactionPayload.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.companion.client.speech.Voices.reaction(p)));
    }
}
