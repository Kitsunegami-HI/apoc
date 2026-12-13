package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The repair station's screen on the wire: the server sends how the modules stand ({@link RepairView}), the client which to repair ({@link RepairAction}). */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class HullPayloads {
    private HullPayloads() {}

    /**
     * A module on the screen.
     *
     * @param module    its name ({@link HullModule#serializedName})
     * @param condition 0 to 100
     * @param step      what one repair gives back now; 0 if it cannot be repaired (whole, or no repair in the data)
     * @param cost      what one repair costs, as the player reads it
     * @param canPay    whether the player can pay it
     */
    public record Row(String module, int condition, int step, Component cost, boolean canPay) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), Row::module,
                ByteBufCodecs.VAR_INT, Row::condition,
                ByteBufCodecs.VAR_INT, Row::step,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Row::cost,
                ByteBufCodecs.BOOL, Row::canPay,
                Row::new);
    }

    /** Someone on the board: their name and the points of condition they have repaired. */
    public record Contributor(String name, int points) {
        public static final StreamCodec<ByteBuf, Contributor> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), Contributor::name,
                ByteBufCodecs.VAR_INT, Contributor::points,
                Contributor::new);
    }

    /**
     * Opens the station's screen, or brings it up to date.
     *
     * @param station       the station used, sent back with each repair
     * @param rows          the modules
     * @param damagedBelow  below this a module shows as damaged
     * @param disabledBelow below this it is out of action
     * @param board         who has repaired most, most first
     * @param mine          what the player has repaired
     * @param reply         in answer to the screen: a client whose screen has been closed meanwhile opens none
     */
    public record RepairView(BlockPos station, List<Row> rows, int damagedBelow, int disabledBelow, List<Contributor> board, int mine, boolean reply)
            implements CustomPacketPayload {
        public static final Type<RepairView> TYPE = new Type<>(ApocArk.id("repair_view"));
        /** The most names the board shows. */
        public static final int BOARD = 10;
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Row>> ROWS = Row.STREAM_CODEC.apply(ByteBufCodecs.list(16));
        private static final StreamCodec<ByteBuf, List<Contributor>> PEOPLE = Contributor.STREAM_CODEC.apply(ByteBufCodecs.list(BOARD));
        public static final StreamCodec<RegistryFriendlyByteBuf, RepairView> STREAM_CODEC = StreamCodec.of((buf, v) -> {
            BlockPos.STREAM_CODEC.encode(buf, v.station);
            ROWS.encode(buf, v.rows);
            ByteBufCodecs.VAR_INT.encode(buf, v.damagedBelow);
            ByteBufCodecs.VAR_INT.encode(buf, v.disabledBelow);
            PEOPLE.encode(buf, v.board);
            ByteBufCodecs.VAR_INT.encode(buf, v.mine);
            buf.writeBoolean(v.reply);
        }, buf -> new RepairView(BlockPos.STREAM_CODEC.decode(buf), ROWS.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                PEOPLE.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readBoolean()));

        @Override
        public Type<RepairView> type() {
            return TYPE;
        }
    }

    /** Repair {@code module} once at the station {@code station}. */
    public record RepairAction(BlockPos station, String module) implements CustomPacketPayload {
        public static final Type<RepairAction> TYPE = new Type<>(ApocArk.id("repair_action"));
        public static final StreamCodec<ByteBuf, RepairAction> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, RepairAction::station,
                ByteBufCodecs.stringUtf8(64), RepairAction::module,
                RepairAction::new);

        @Override
        public Type<RepairAction> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(RepairView.TYPE, RepairView.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.RepairScreen.open(p)));
        r.playToServer(RepairAction.TYPE, RepairAction.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> HullRepairs.act((ServerPlayer) ctx.player(), p.station(), p.module())));
    }
}
