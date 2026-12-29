package dev.apoc.raid.arcade;

import dev.apoc.lib.service.Wallet;
import dev.apoc.raid.ApocRaid;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Network payloads connecting the client mini-game UIs (The World PSP & Pachinko Parlor) to the server. */
public final class ArcadePayloads {
    public static volatile Consumer<OpenConsole> openConsoleClient = p -> {};
    public static volatile Consumer<OpenPachinko> openPachinkoClient = p -> {};
    public static volatile Consumer<PachinkoBallsResult> pachinkoResultClient = p -> {};

    private ArcadePayloads() {}

    public record OpenConsole(long session, byte[] world) implements CustomPacketPayload {
        public static final Type<OpenConsole> TYPE = new Type<>(ApocRaid.id("open_console"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenConsole> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, OpenConsole::session,
                ByteBufCodecs.byteArray(PocketMcGame.PACKED_BYTES), OpenConsole::world,
                OpenConsole::new);

        @Override
        public Type<OpenConsole> type() {
            return TYPE;
        }
    }

    public record SaveConsoleWorld(long session, byte[] world) implements CustomPacketPayload {
        public static final Type<SaveConsoleWorld> TYPE = new Type<>(ApocRaid.id("save_console_world"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveConsoleWorld> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, SaveConsoleWorld::session,
                ByteBufCodecs.byteArray(PocketMcGame.PACKED_BYTES), SaveConsoleWorld::world,
                SaveConsoleWorld::new);

        @Override
        public Type<SaveConsoleWorld> type() {
            return TYPE;
        }
    }

    public record OpenPachinko(
            long session,
            String ownerName,
            boolean isOwner,
            long cost,
            int ballsPerBuy,
            int highScore,
            String highScorer,
            long balance,
            boolean walletPresent) implements CustomPacketPayload {
        public static final Type<OpenPachinko> TYPE = new Type<>(ApocRaid.id("open_pachinko"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPachinko> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    ByteBufCodecs.VAR_LONG.encode(buf, p.session);
                    ByteBufCodecs.STRING_UTF8.encode(buf, p.ownerName);
                    ByteBufCodecs.BOOL.encode(buf, p.isOwner);
                    ByteBufCodecs.VAR_LONG.encode(buf, p.cost);
                    ByteBufCodecs.VAR_INT.encode(buf, p.ballsPerBuy);
                    ByteBufCodecs.VAR_INT.encode(buf, p.highScore);
                    ByteBufCodecs.STRING_UTF8.encode(buf, p.highScorer);
                    ByteBufCodecs.VAR_LONG.encode(buf, p.balance);
                    ByteBufCodecs.BOOL.encode(buf, p.walletPresent);
                },
                buf -> new OpenPachinko(
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.BOOL.decode(buf),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.BOOL.decode(buf)));

        @Override
        public Type<OpenPachinko> type() {
            return TYPE;
        }
    }

    public record PachinkoBuyBalls(long session) implements CustomPacketPayload {
        public static final Type<PachinkoBuyBalls> TYPE = new Type<>(ApocRaid.id("pachinko_buy_balls"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoBuyBalls> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PachinkoBuyBalls::session,
                PachinkoBuyBalls::new);

        @Override
        public Type<PachinkoBuyBalls> type() {
            return TYPE;
        }
    }

    public record PachinkoBallsResult(long session, int ballsGranted, long newBalance, String messageKey) implements CustomPacketPayload {
        public static final Type<PachinkoBallsResult> TYPE = new Type<>(ApocRaid.id("pachinko_balls_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoBallsResult> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PachinkoBallsResult::session,
                ByteBufCodecs.VAR_INT, PachinkoBallsResult::ballsGranted,
                ByteBufCodecs.VAR_LONG, PachinkoBallsResult::newBalance,
                ByteBufCodecs.STRING_UTF8, PachinkoBallsResult::messageKey,
                PachinkoBallsResult::new);

        @Override
        public Type<PachinkoBallsResult> type() {
            return TYPE;
        }
    }

    public record PachinkoInput(long session, int frame, float power, boolean finish) implements CustomPacketPayload {
        public static final Type<PachinkoInput> TYPE = new Type<>(ApocRaid.id("pachinko_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoInput> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, PachinkoInput::session,
                ByteBufCodecs.VAR_INT, PachinkoInput::frame,
                ByteBufCodecs.FLOAT, PachinkoInput::power,
                ByteBufCodecs.BOOL, PachinkoInput::finish,
                PachinkoInput::new);

        @Override
        public Type<PachinkoInput> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("2").optional();
        r.playToClient(OpenConsole.TYPE, OpenConsole.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> openConsoleClient.accept(p)));
        r.playToServer(SaveConsoleWorld.TYPE, SaveConsoleWorld.STREAM_CODEC, ArcadePayloads::handleSaveConsole);
        r.playToClient(OpenPachinko.TYPE, OpenPachinko.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> openPachinkoClient.accept(p)));
        r.playToServer(PachinkoBuyBalls.TYPE, PachinkoBuyBalls.STREAM_CODEC, ArcadePayloads::handleBuyBalls);
        r.playToClient(PachinkoBallsResult.TYPE, PachinkoBallsResult.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> pachinkoResultClient.accept(p)));
        r.playToServer(PachinkoInput.TYPE, PachinkoInput.STREAM_CODEC, ArcadePayloads::handleInput);
    }

    static void openConsole(ServerPlayer player, Object device, byte[] world) {
        if (player.connection.hasChannel(OpenConsole.TYPE)) {
            PacketDistributor.sendToPlayer(player, new OpenConsole(ArcadeSession.open(player, device), world));
        }
    }

    static void openPachinko(ServerPlayer player, PachinkoBlockEntity be) {
        if (player.connection.hasChannel(OpenPachinko.TYPE)) {
            long bal = Wallet.get().balance(player.getUUID());
            PacketDistributor.sendToPlayer(player, new OpenPachinko(
                    ArcadeSession.open(player, be), be.ownerName(), be.isOwner(player), PachinkoBlockEntity.PLAY_COST,
                    PachinkoBlockEntity.BALLS_PER_BUY, be.highScore(), be.highScorer(), bal, Wallet.present()));
        }
    }

    static void openPachinkoPractice(ServerPlayer player) {
        ArcadeSession.close(player);
        if (player.connection.hasChannel(OpenPachinko.TYPE)) {
            long bal = Wallet.get().balance(player.getUUID());
            PacketDistributor.sendToPlayer(player, new OpenPachinko(
                    0, player.getScoreboardName(), true, 0,
                    PachinkoBlockEntity.BALLS_PER_BUY, 0, "", bal, Wallet.present()));
        }
    }

    private static void handleSaveConsole(SaveConsoleWorld payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) ArcadeSession.save(player, payload.session(), payload.world());
    }

    private static void handleBuyBalls(PachinkoBuyBalls payload, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || !player.connection.hasChannel(PachinkoBallsResult.TYPE)) return;
        var out = ArcadeSession.buy(player, payload.session());
        if (out != null) PacketDistributor.sendToPlayer(player,
                new PachinkoBallsResult(payload.session(), out.balls(), out.newBalance(), out.messageKey()));
    }

    private static void handleInput(PachinkoInput payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) {
            ArcadeSession.play(player, payload.session(), payload.frame(), payload.power(), payload.finish());
        }
    }
}
