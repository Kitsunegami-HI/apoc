package dev.apoc.trade.wallet;

import dev.apoc.trade.ApocTrade;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * A player's account as his status panel shows it (the integrated screen; {@code client.BalancePanel}): the client asks
 * ({@link Ask}) about once a second while the panel is up, and is told his whole account, the mailbox counted, and
 * whether he can spend from it where he stands ({@code [account] usableIn}). Not the balance other mods read, which is 0
 * where he cannot spend: the panel shows the money as there, and not to be spent here. His own account only.
 *
 * @param balance    what is in his account
 * @param usableHere whether he can spend from it where he stands
 * @param debt       what he owes
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public record BalanceShown(long balance, boolean usableHere, long debt) implements CustomPacketPayload {
    public static final Type<BalanceShown> TYPE = new Type<>(ApocTrade.id("balance"));
    public static final StreamCodec<ByteBuf, BalanceShown> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, BalanceShown::balance, ByteBufCodecs.BOOL, BalanceShown::usableHere,
            ByteBufCodecs.VAR_LONG, BalanceShown::debt, BalanceShown::new);
    /** The fewest ticks between two answers to one player: a client asking more often is answered no more often. */
    static final int ANSWER_TICKS = 10;
    private static final Map<ServerPlayer, Integer> ANSWERED = new WeakHashMap<>();

    /** The client asks for {@code BalanceShown}. */
    public record Ask() implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ApocTrade.id("balance_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.unit(new Ask());

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    @Override
    public Type<BalanceShown> type() {
        return TYPE;
    }

    /** What {@code player}'s panel is told now. */
    public static BalanceShown of(ServerPlayer player) {
        Accounts accounts = Accounts.get(player.server);
        return new BalanceShown(accounts.total(player.getUUID()), TradeWallet.canSpendHere(player), accounts.debt(player.getUUID()));
    }

    /** {@code player} asked: he is told, unless he was within {@link #ANSWER_TICKS}. */
    static void asked(ServerPlayer player) {
        int now = player.server.getTickCount();
        Integer last = ANSWERED.get(player);
        if (last != null && now - last < ANSWER_TICKS && now >= last) return;
        ANSWERED.put(player, now);
        if (player.connection != null && player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, of(player));
    }

    /** The client handler reaches the client class inside a lambda, so a dedicated server never loads it. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) asked(player);
        }));
        r.playToClient(TYPE, STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.BalancePanel.shown(p)));
    }
}
