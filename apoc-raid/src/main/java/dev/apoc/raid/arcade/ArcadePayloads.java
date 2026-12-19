package dev.apoc.raid.arcade;

import dev.apoc.lib.service.Wallet;
import dev.apoc.raid.ApocRaid;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Network payloads connecting the client mini-game UIs (The World PSP & Pachinko Parlor) to the server. */
public final class ArcadePayloads {
    public static volatile Consumer<OpenConsole> openConsoleClient = p -> {};
    public static volatile Consumer<OpenPachinko> openPachinkoClient = p -> {};
    public static volatile Consumer<PachinkoBallsResult> pachinkoResultClient = p -> {};

    private ArcadePayloads() {}

    public record OpenConsole(Optional<BlockPos> pos, byte[] world) implements CustomPacketPayload {
        public static final Type<OpenConsole> TYPE = new Type<>(ApocRaid.id("open_console"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenConsole> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), OpenConsole::pos,
                ByteBufCodecs.byteArray(PocketMcGame.PACKED_BYTES), OpenConsole::world,
                OpenConsole::new);

        @Override
        public Type<OpenConsole> type() {
            return TYPE;
        }
    }

    public record SaveConsoleWorld(Optional<BlockPos> pos, byte[] world) implements CustomPacketPayload {
        public static final Type<SaveConsoleWorld> TYPE = new Type<>(ApocRaid.id("save_console_world"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveConsoleWorld> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), SaveConsoleWorld::pos,
                ByteBufCodecs.byteArray(PocketMcGame.PACKED_BYTES), SaveConsoleWorld::world,
                SaveConsoleWorld::new);

        @Override
        public Type<SaveConsoleWorld> type() {
            return TYPE;
        }
    }

    public record OpenPachinko(
            Optional<BlockPos> pos,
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
                    ByteBufCodecs.optional(BlockPos.STREAM_CODEC).encode(buf, p.pos);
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
                        ByteBufCodecs.optional(BlockPos.STREAM_CODEC).decode(buf),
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

    public record PachinkoBuyBalls(Optional<BlockPos> pos) implements CustomPacketPayload {
        public static final Type<PachinkoBuyBalls> TYPE = new Type<>(ApocRaid.id("pachinko_buy_balls"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoBuyBalls> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), PachinkoBuyBalls::pos,
                PachinkoBuyBalls::new);

        @Override
        public Type<PachinkoBuyBalls> type() {
            return TYPE;
        }
    }

    public record PachinkoBallsResult(int ballsGranted, long newBalance, String messageKey) implements CustomPacketPayload {
        public static final Type<PachinkoBallsResult> TYPE = new Type<>(ApocRaid.id("pachinko_balls_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoBallsResult> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PachinkoBallsResult::ballsGranted,
                ByteBufCodecs.VAR_LONG, PachinkoBallsResult::newBalance,
                ByteBufCodecs.STRING_UTF8, PachinkoBallsResult::messageKey,
                PachinkoBallsResult::new);

        @Override
        public Type<PachinkoBallsResult> type() {
            return TYPE;
        }
    }

    public record PachinkoReport(Optional<BlockPos> pos, int score, boolean jackpot) implements CustomPacketPayload {
        public static final Type<PachinkoReport> TYPE = new Type<>(ApocRaid.id("pachinko_report"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PachinkoReport> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), PachinkoReport::pos,
                ByteBufCodecs.VAR_INT, PachinkoReport::score,
                ByteBufCodecs.BOOL, PachinkoReport::jackpot,
                PachinkoReport::new);

        @Override
        public Type<PachinkoReport> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1").optional();
        r.playToClient(OpenConsole.TYPE, OpenConsole.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> openConsoleClient.accept(p)));
        r.playToServer(SaveConsoleWorld.TYPE, SaveConsoleWorld.STREAM_CODEC, ArcadePayloads::handleSaveConsole);
        r.playToClient(OpenPachinko.TYPE, OpenPachinko.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> openPachinkoClient.accept(p)));
        r.playToServer(PachinkoBuyBalls.TYPE, PachinkoBuyBalls.STREAM_CODEC, ArcadePayloads::handleBuyBalls);
        r.playToClient(PachinkoBallsResult.TYPE, PachinkoBallsResult.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> pachinkoResultClient.accept(p)));
        r.playToServer(PachinkoReport.TYPE, PachinkoReport.STREAM_CODEC, ArcadePayloads::handleReport);
    }

    public static void openConsole(ServerPlayer player, Optional<BlockPos> pos, byte[] world) {
        if (player.connection.hasChannel(OpenConsole.TYPE)) {
            PacketDistributor.sendToPlayer(player, new OpenConsole(pos, world));
        }
    }

    public static void openPachinko(ServerPlayer player, Optional<BlockPos> pos, PachinkoBlockEntity be) {
        if (player.connection.hasChannel(OpenPachinko.TYPE)) {
            long bal = Wallet.get().balance(player.getUUID());
            PacketDistributor.sendToPlayer(player, new OpenPachinko(
                    pos, be.ownerName(), be.isOwner(player), PachinkoBlockEntity.PLAY_COST,
                    PachinkoBlockEntity.BALLS_PER_BUY, be.highScore(), be.highScorer(), bal, Wallet.present()));
        }
    }

    public static void openPachinkoPractice(ServerPlayer player) {
        if (player.connection.hasChannel(OpenPachinko.TYPE)) {
            long bal = Wallet.get().balance(player.getUUID());
            PacketDistributor.sendToPlayer(player, new OpenPachinko(
                    Optional.empty(), player.getScoreboardName(), true, 0,
                    PachinkoBlockEntity.BALLS_PER_BUY, 0, "", bal, Wallet.present()));
        }
    }

    private static void handleSaveConsole(SaveConsoleWorld payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (payload.world().length != PocketMcGame.PACKED_BYTES) return;
            PocketWorldData data = new PocketWorldData(payload.world());
            if (payload.pos().isPresent()) {
                BlockPos pos = payload.pos().get();
                if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                        && player.serverLevel().getBlockEntity(pos) instanceof TheWorldConsoleBlockEntity be) {
                    be.setWorld(data);
                }
            } else {
                for (InteractionHand hand : InteractionHand.values()) {
                    ItemStack stack = player.getItemInHand(hand);
                    if (stack.is(ArcadeLoot.CONSOLE_ITEM.get())) {
                        stack.set(ArcadeLoot.POCKET_WORLD.get(), data);
                        break;
                    }
                }
            }
        });
    }

    private static void handleBuyBalls(PachinkoBuyBalls payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PachinkoBlockEntity.BuyOutcome out;
            if (payload.pos().isPresent()) {
                BlockPos pos = payload.pos().get();
                if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                        || !(player.serverLevel().getBlockEntity(pos) instanceof PachinkoBlockEntity be)) {
                    return;
                }
                out = be.buyBalls(player);
            } else {
                // Practice mode in hand: free balls
                out = new PachinkoBlockEntity.BuyOutcome(PachinkoBlockEntity.BALLS_PER_BUY,
                        Wallet.get().balance(player.getUUID()), "apoc_raid.arcade.pachinko.owner_free");
            }
            if (player.connection.hasChannel(PachinkoBallsResult.TYPE)) {
                PacketDistributor.sendToPlayer(player, new PachinkoBallsResult(out.balls(), out.newBalance(), out.messageKey()));
            }
        });
    }

    private static void handleReport(PachinkoReport payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player) || payload.pos().isEmpty()) return;
            BlockPos pos = payload.pos().get();
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) return;
            if (player.serverLevel().getBlockEntity(pos) instanceof PachinkoBlockEntity be) {
                be.reportResult(player, Math.max(0, Math.min(999_999, payload.score())), payload.jackpot());
            }
        });
    }
}
