package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * What the integrated screen shows of the squad and the companions, built on the server for one player
 * ({@link HubViews}) and sent as the screen opens and each second while it is open: nothing he could not know. His squad:
 * its players, online or not, and their companions on duty, his own off duty too (he switches them); where each is (his
 * squad mates' places are his to know); the invitation he holds; whom he may ask in (online players in no squad, by name
 * alone). His companions, wherever they are. Nobody else's place, and no companion that is not his or on duty with his
 * squad.
 *
 * @param squads     whether there are squads to change (apoc-raid's); without, his scoreboard team is shown, and nothing
 *                   can be done about it
 * @param room       places left in his squad; -1 for no cap
 * @param leads      whether he leads his squad
 * @param squad      his squad: each player (the leader first), then that player's companions on duty (his own, all of them)
 * @param invitation the invitation he holds, if any
 * @param candidates whom he may ask into his squad
 * @param engagement his companions' rule of engagement
 * @param mates      his companions
 */
public record HubView(boolean squads, int room, boolean leads, List<Member> squad, Optional<Invite> invitation, List<Candidate> candidates,
                      Engagement engagement, List<Mate> mates) implements CustomPacketPayload {
    public static final Type<HubView> TYPE = new Type<>(ApocCompanion.id("hub_view"));
    /** At most this many of each list is read: more than any squad, or server, has. */
    static final int MOST = 512;

    /** How someone is. */
    public enum State {
        /** Up and about. */
        FINE,
        /** Down, waiting to be helped up. */
        DOWNED,
        /** Out cold: a dying coma, or blacked out. */
        OUT,
        /** Dead (a player on the death screen). */
        DEAD,
        /** Not to be seen: a player offline, a companion not loaded anywhere. */
        AWAY,
        /** A companion waiting to be rescued where she fell (待救), until the map's refresh. */
        AWAITING,
        /** A companion who counted as dead, in the ark's infirmary until her revival fee is paid. */
        INFIRMARY,
        /** A companion resting in the infirmary, revived or her rescue given up, until she may go out again. */
        RESTING,
        STORED,
        RETURNING,
        DISTANT;

        public boolean inRoster() {
            return this == STORED || this == RETURNING;
        }
    }

    /**
     * Where someone is: a block in a dimension; {@code live}, now (else where she was last seen).
     */
    public record Spot(ResourceLocation dimension, BlockPos pos, boolean live) {
        static final StreamCodec<FriendlyByteBuf, Spot> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Spot::dimension, BlockPos.STREAM_CODEC, Spot::pos,
                net.minecraft.network.codec.ByteBufCodecs.BOOL, Spot::live, Spot::new);
    }

    /**
     * One row of his squad.
     *
     * @param player     a player (else a companion)
     * @param owner      a companion's owner's name
     * @param leader     the squad's leader
     * @param mine       one of his own companions (he switches her duty)
     * @param onDuty     a companion on duty (a player always is)
     * @param health     0–1; below 0 for not known
     * @param order      a companion's order, and {@code engagement} her owner's rule of engagement
     */
    public record Member(UUID id, boolean player, Component name, Optional<Component> owner, boolean leader, boolean mine, boolean onDuty,
                         State state, float health, Optional<Spot> spot, Optional<OrderKind> order, Optional<Engagement> engagement) {
        static final StreamCodec<RegistryFriendlyByteBuf, Member> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, m.id);
            buf.writeBoolean(m.player);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.name);
            buf.writeOptional(m.owner, (b, c) -> ComponentSerialization.TRUSTED_STREAM_CODEC.encode((RegistryFriendlyByteBuf) b, c));
            buf.writeBoolean(m.leader);
            buf.writeBoolean(m.mine);
            buf.writeBoolean(m.onDuty);
            buf.writeEnum(m.state);
            buf.writeFloat(m.health);
            buf.writeOptional(m.spot, (b, s) -> Spot.STREAM_CODEC.encode(b, s));
            buf.writeOptional(m.order, FriendlyByteBuf::writeEnum);
            buf.writeOptional(m.engagement, FriendlyByteBuf::writeEnum);
        }, buf -> new Member(UUIDUtil.STREAM_CODEC.decode(buf), buf.readBoolean(), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf),
                buf.readOptional(b -> ComponentSerialization.TRUSTED_STREAM_CODEC.decode((RegistryFriendlyByteBuf) b)), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean(), buf.readEnum(State.class), buf.readFloat(), buf.readOptional(Spot.STREAM_CODEC::decode),
                buf.readOptional(b -> b.readEnum(OrderKind.class)), buf.readOptional(b -> b.readEnum(Engagement.class))));
    }

    /**
     * One of his companions.
     *
     * @param who       who she is (as the hires say: {@code senryou})
     * @param specialty what she is good at, from her character's data ({@code medic}, ...); "" for none known
     * @param health    0–1; below 0 for not known (she is not loaded)
     * @param entity    her network id, where the client can find her: in his dimension; -1 otherwise
     * @param held      what she holds in her main hand, and {@code gunClass} the kind of gun it is ("" for none)
     * @param loaded    rounds in her gun; below 0 for no gun, or not known
     * @param carried   rounds for it among what she carries (rig and backpack); below 0 likewise
     * @param medicine  medical supplies among what she carries; below 0 for not known
     * @param canAct    alive, up and not out cold, as far as is known (not loaded: no)
     * @param inReach   near enough for her equipment screen
     * @param order     her order where she stands
     * @param fee       in the infirmary, her revival fee for him now (0 for none); otherwise -1
     * @param canPay    whether his account covers the fee
     * @param restLeft  resting, the seconds left; otherwise 0
     * @param abandon   recalled now she would leave her things behind (the danger zone): the minutes she would rest for it;
     *                  otherwise -1
     */
    public record Mate(UUID id, Component name, String who, String specialty, boolean onDuty, State state, float health, int entity, ItemStack held, String gunClass,
                       int loaded, int carried, int medicine, Optional<Spot> spot, Outfit outfit, boolean canAct, boolean inReach, OrderKind order,
                       long fee, boolean canPay, int restLeft, int abandon, Visit visit) {
        static final StreamCodec<RegistryFriendlyByteBuf, Mate> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, m.id);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, m.name);
            buf.writeUtf(m.who, 64);
            buf.writeUtf(m.specialty, 32);
            buf.writeBoolean(m.onDuty);
            buf.writeEnum(m.state);
            buf.writeFloat(m.health);
            buf.writeVarInt(m.entity);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, m.held);
            buf.writeUtf(m.gunClass, 32);
            buf.writeVarInt(m.loaded);
            buf.writeVarInt(m.carried);
            buf.writeVarInt(m.medicine);
            buf.writeOptional(m.spot, (b, s) -> Spot.STREAM_CODEC.encode(b, s));
            buf.writeEnum(m.outfit);
            buf.writeBoolean(m.canAct);
            buf.writeBoolean(m.inReach);
            buf.writeEnum(m.order);
            buf.writeVarLong(m.fee + 1);
            buf.writeBoolean(m.canPay);
            buf.writeVarInt(m.restLeft);
            buf.writeVarInt(m.abandon + 1);
            m.visit.write(buf);
        }, buf -> new Mate(UUIDUtil.STREAM_CODEC.decode(buf), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readUtf(64), buf.readUtf(32), buf.readBoolean(),
                buf.readEnum(State.class), buf.readFloat(), buf.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readUtf(32), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readOptional(Spot.STREAM_CODEC::decode), buf.readEnum(Outfit.class), buf.readBoolean(),
                buf.readBoolean(), buf.readEnum(OrderKind.class), buf.readVarLong() - 1, buf.readBoolean(), buf.readVarInt(), buf.readVarInt() - 1, Visit.read(buf)));
    }

    /** A player he may ask into his squad: online and in none. Only the name. */
    public record Visit(long episode, int stage, int seconds, boolean present, boolean attending, boolean near, boolean unstable) {
        public static final Visit NONE = new Visit(0, -1, 0, false, false, false, false);
        public boolean available() { return stage >= 0; }

        private void write(FriendlyByteBuf buf) {
            buf.writeBoolean(available());
            if (!available()) return;
            buf.writeLong(episode);
            buf.writeByte(stage);
            buf.writeVarInt(seconds);
            buf.writeBoolean(present);
            buf.writeBoolean(attending);
            buf.writeBoolean(near);
            buf.writeBoolean(unstable);
        }

        private static Visit read(FriendlyByteBuf buf) {
            return buf.readBoolean() ? new Visit(buf.readLong(), buf.readUnsignedByte(), buf.readVarInt(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()) : NONE;
        }
    }

    public record Candidate(UUID id, String name) {
        static final StreamCodec<FriendlyByteBuf, Candidate> STREAM_CODEC = StreamCodec.of((buf, c) -> {
            UUIDUtil.STREAM_CODEC.encode(buf, c.id);
            buf.writeUtf(c.name, 64);
        }, buf -> new Candidate(UUIDUtil.STREAM_CODEC.decode(buf), buf.readUtf(64)));
    }

    /** The invitation he holds: who asked, and how many seconds it stays open. */
    public record Invite(Component from, int seconds) {
        static final StreamCodec<RegistryFriendlyByteBuf, Invite> STREAM_CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Invite::from, net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Invite::seconds, Invite::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, HubView> STREAM_CODEC = StreamCodec.of((buf, v) -> {
        buf.writeBoolean(v.squads);
        buf.writeVarInt(v.room);
        buf.writeBoolean(v.leads);
        list(buf, v.squad, Member.STREAM_CODEC::encode);
        buf.writeOptional(v.invitation, (b, i) -> Invite.STREAM_CODEC.encode((RegistryFriendlyByteBuf) b, i));
        list(buf, v.candidates, Candidate.STREAM_CODEC::encode);
        buf.writeEnum(v.engagement);
        list(buf, v.mates, Mate.STREAM_CODEC::encode);
    }, buf -> new HubView(buf.readBoolean(), buf.readVarInt(), buf.readBoolean(), list(buf, Member.STREAM_CODEC::decode),
            buf.readOptional(b -> Invite.STREAM_CODEC.decode((RegistryFriendlyByteBuf) b)), list(buf, Candidate.STREAM_CODEC::decode),
            buf.readEnum(Engagement.class), list(buf, Mate.STREAM_CODEC::decode)));

    private static <T> void list(RegistryFriendlyByteBuf buf, List<T> list, BiConsumer<RegistryFriendlyByteBuf, T> write) {
        buf.writeVarInt(list.size());
        for (T t : list) write.accept(buf, t);
    }

    private static <T> List<T> list(RegistryFriendlyByteBuf buf, Function<RegistryFriendlyByteBuf, T> read) {
        int n = buf.readVarInt();
        if (n < 0 || n > MOST) throw new IllegalArgumentException("a list of " + n);
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(read.apply(buf));
        return out;
    }

    @Override
    public Type<HubView> type() {
        return TYPE;
    }

    /** One of his companions by UUID; empty if she is not. */
    public Optional<Mate> mate(UUID id) {
        return mates.stream().filter(m -> m.id().equals(id)).findFirst();
    }
}
