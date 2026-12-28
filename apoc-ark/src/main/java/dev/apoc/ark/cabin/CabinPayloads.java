package dev.apoc.ark.cabin;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The cabin lift's screen on the wire: the server sends how things stand ({@link CabinView}), the client what was pressed ({@link CabinAction}). */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class CabinPayloads {
    private CabinPayloads() {}

    /** A player in a list on the lift's screen: a cabin's owner and its tier, a guest, a visitor (tier 0). */
    public record Person(UUID id, String name, int tier) {
        public static final StreamCodec<ByteBuf, Person> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Person::id,
                ByteBufCodecs.STRING_UTF8, Person::name,
                ByteBufCodecs.VAR_INT, Person::tier,
                Person::new);
    }

    /**
     * Opens the lift's screen, or brings it up to date.
     *
     * @param lift     the lift used, sent back with each action
     * @param inCabin  the lift is in a cabin: it goes back down
     * @param atHome   the player stands in their own cabin
     * @param tier     their cabin's tier; 0 before they have one
     * @param entities how many entities count against their cabin's cap now; -1 when its room is not loaded
     * @param price    what growing it a tier costs; -1 at the top
     * @param wallet   whether there is money at all (apoc-trade)
     * @param balance  what the player has
     * @param cabins   the cabins they may go into besides their own
     * @param guests   their guest list
     * @param visitors who is in their cabin now besides them
     * @param reply    in answer to the screen: a client whose screen has been closed meanwhile opens none
     */
    public record CabinView(BlockPos lift, boolean inCabin, boolean atHome, int tier, int entities, long price, boolean wallet, long balance, List<Integer> materials,
                            int chosen, int unlocked, int carried, List<CabinLayout.Quote> layouts,
                            List<Person> cabins, List<Person> guests, List<Person> visitors, boolean reply) implements CustomPacketPayload {
        public static final Type<CabinView> TYPE = new Type<>(ApocArk.id("cabin_view"));
        /** The most names a list on the screen carries: more than a guest list holds ({@link CabinState#MAX_GUESTS}). */
        public static final int MOST = 256;
        private static final StreamCodec<ByteBuf, CabinLayout.Quote> QUOTE = StreamCodec.of((buf, q) -> {
            buf.writeInt(q.total());
            buf.writeInt(q.available());
            buf.writeInt(q.price());
            buf.writeInt(q.stamp());
            buf.writeBoolean(q.known());
            buf.writeBoolean(q.blueprint());
            buf.writeBoolean(q.permit());
        }, b -> new CabinLayout.Quote(b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readBoolean(), b.readBoolean(), b.readBoolean()));
        private static final StreamCodec<ByteBuf, List<CabinLayout.Quote>> LAYOUTS = QUOTE.apply(ByteBufCodecs.list(CabinLayout.values().length));
        private static final StreamCodec<ByteBuf, List<Integer>> MATERIALS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(4));
        private static final StreamCodec<ByteBuf, List<Person>> PEOPLE = Person.STREAM_CODEC.apply(ByteBufCodecs.list(MOST));
        public static final StreamCodec<ByteBuf, CabinView> STREAM_CODEC = StreamCodec.of((buf, v) -> {
            BlockPos.STREAM_CODEC.encode(buf, v.lift);
            buf.writeBoolean(v.inCabin);
            buf.writeBoolean(v.atHome);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier);
            ByteBufCodecs.VAR_INT.encode(buf, v.entities);
            buf.writeLong(v.price);
            buf.writeBoolean(v.wallet);
            buf.writeLong(v.balance);
            MATERIALS.encode(buf, v.materials);
            buf.writeInt(v.chosen);
            buf.writeInt(v.unlocked);
            buf.writeInt(v.carried);
            LAYOUTS.encode(buf, v.layouts);
            PEOPLE.encode(buf, v.cabins);
            PEOPLE.encode(buf, v.guests);
            PEOPLE.encode(buf, v.visitors);
            buf.writeBoolean(v.reply);
        }, buf -> new CabinView(BlockPos.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean(), ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), buf.readLong(), buf.readBoolean(), buf.readLong(), MATERIALS.decode(buf),
                buf.readInt(), buf.readInt(), buf.readInt(), LAYOUTS.decode(buf), PEOPLE.decode(buf), PEOPLE.decode(buf),
                PEOPLE.decode(buf), buf.readBoolean()));

        @Override
        public Type<CabinView> type() {
            return TYPE;
        }
    }

    /** What the lift's screen asks for. */
    public enum Act {
        /** Up to one's own cabin. */
        HOME,
        /** Up to {@code who}'s cabin. */
        VISIT,
        /** Back down from a cabin. */
        BACK,
        /** Grow one's cabin a tier. */
        UPGRADE,
        /** Put the player called {@code name} on the guest list. */
        ADD_GUEST,
        /** Take {@code who} off it. */
        REMOVE_GUEST,
        /** Send {@code who} out of one's cabin. */
        KICK,
        /** Just how things stand. */
        REFRESH, DECORATE, PREVIEW, FURNISH, LEARN, PERMIT, BATH
    }

    /**
     * A button on the lift's screen at {@code lift}; {@code who}, {@code name} and {@code tier} as the act needs:
     * {@code tier} is the one the grow button showed (a second press, arriving after the first was done, buys nothing).
     */
    public record CabinAction(BlockPos lift, Act act, UUID who, String name, int tier) implements CustomPacketPayload {
        public static final Type<CabinAction> TYPE = new Type<>(ApocArk.id("cabin_action"));
        public static final StreamCodec<ByteBuf, CabinAction> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, CabinAction::lift,
                ByteBufCodecs.idMapper(i -> Act.values()[Math.floorMod(i, Act.values().length)], Act::ordinal), CabinAction::act,
                UUIDUtil.STREAM_CODEC, CabinAction::who,
                ByteBufCodecs.stringUtf8(64), CabinAction::name,
                ByteBufCodecs.VAR_INT, CabinAction::tier,
                CabinAction::new);

        private static final UUID NOBODY = new UUID(0, 0);

        public static CabinAction of(BlockPos lift, Act act) {
            return new CabinAction(lift, act, NOBODY, "", 0);
        }

        /** Grow one's cabin to {@code tier}. */
        public static CabinAction upgrade(BlockPos lift, int tier) {
            return new CabinAction(lift, Act.UPGRADE, NOBODY, "", tier);
        }

        public static CabinAction order(BlockPos lift, Act action, CabinLayout layout, CabinLayout.Quote quote) {
            return new CabinAction(lift, action, NOBODY, layout.id(), quote.stamp());
        }

        @Override
        public Type<CabinAction> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2");
        r.playToClient(CabinView.TYPE, CabinView.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.CabinScreen.open(p)));
        r.playToServer(CabinAction.TYPE, CabinAction.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> CabinLifts.act((ServerPlayer) ctx.player(), p)));
    }
}
