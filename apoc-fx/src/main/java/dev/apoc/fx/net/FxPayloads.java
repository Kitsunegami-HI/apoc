package dev.apoc.fx.net;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.client.FxClient;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What the server sends: who sees what, with the start of its timeline. Each client works out every frame of it on its
 * own (pictures, camera, timing), so nothing is sent per frame.
 */
public final class FxPayloads {
    private FxPayloads() {}

    public record PlayShot(CameraShot shot) implements CustomPacketPayload {
        public static final Type<PlayShot> TYPE = new Type<>(ApocFx.id("play_shot"));
        public static final StreamCodec<ByteBuf, PlayShot> STREAM_CODEC = CameraShot.STREAM_CODEC.map(PlayShot::new, PlayShot::shot);

        @Override
        public Type<PlayShot> type() {
            return TYPE;
        }
    }

    /** Ends the current shot early: the camera heads back to the player. */
    public record StopShot() implements CustomPacketPayload {
        public static final Type<StopShot> TYPE = new Type<>(ApocFx.id("stop_shot"));
        public static final StreamCodec<ByteBuf, StopShot> STREAM_CODEC = StreamCodec.unit(new StopShot());

        @Override
        public Type<StopShot> type() {
            return TYPE;
        }
    }

    public record Cover(ScreenCover cover) implements CustomPacketPayload {
        public static final Type<Cover> TYPE = new Type<>(ApocFx.id("cover"));
        public static final StreamCodec<ByteBuf, Cover> STREAM_CODEC = ScreenCover.STREAM_CODEC.map(Cover::new, Cover::cover);

        @Override
        public Type<Cover> type() {
            return TYPE;
        }
    }

    public record Blur(ScreenBlur blur) implements CustomPacketPayload {
        public static final Type<Blur> TYPE = new Type<>(ApocFx.id("blur"));
        public static final StreamCodec<ByteBuf, Blur> STREAM_CODEC = ScreenBlur.STREAM_CODEC.map(Blur::new, Blur::blur);

        @Override
        public Type<Blur> type() {
            return TYPE;
        }
    }

    public record Focus(ScreenFocus focus) implements CustomPacketPayload {
        public static final Type<Focus> TYPE = new Type<>(ApocFx.id("focus"));
        public static final StreamCodec<ByteBuf, Focus> STREAM_CODEC = ScreenFocus.STREAM_CODEC.map(Focus::new, Focus::focus);

        @Override
        public Type<Focus> type() {
            return TYPE;
        }
    }

    /** Ends every screen effect at once (cover, blur, focus); a shot is left to {@link StopShot}. */
    public record ClearScreen() implements CustomPacketPayload {
        public static final Type<ClearScreen> TYPE = new Type<>(ApocFx.id("clear_screen"));
        public static final StreamCodec<ByteBuf, ClearScreen> STREAM_CODEC = StreamCodec.unit(new ClearScreen());

        @Override
        public Type<ClearScreen> type() {
            return TYPE;
        }
    }

    /**
     * An entity is dissolving, {@code elapsed} ticks in already (0 when it starts; more for a player who comes into
     * range later). {@code takenAway}: the server takes it away at the end, so the client keeps it hidden until then.
     */
    public record DissolveEntity(int entity, DissolveShape shape, int ticks, int color, int elapsed, boolean takenAway)
            implements CustomPacketPayload {
        public static final Type<DissolveEntity> TYPE = new Type<>(ApocFx.id("dissolve_entity"));
        public static final StreamCodec<ByteBuf, DissolveEntity> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, DissolveEntity::entity,
                DissolveShape.STREAM_CODEC, DissolveEntity::shape,
                ByteBufCodecs.VAR_INT, DissolveEntity::ticks,
                ByteBufCodecs.INT, DissolveEntity::color,
                ByteBufCodecs.VAR_INT, DissolveEntity::elapsed,
                ByteBufCodecs.BOOL, DissolveEntity::takenAway,
                DissolveEntity::new);

        @Override
        public Type<DissolveEntity> type() {
            return TYPE;
        }
    }

    /**
     * Blocks start dissolving now, on this client's clock: one group (or part of one) with the extent of the whole
     * group, their states before they went, and whether new blocks stand in their place ({@code covering}).
     */
    public record DissolveBlocks(BlockPos min, BlockPos max, List<BlockPos> positions, List<Integer> states, DissolveShape shape, int ticks,
                                 int color, boolean covering) implements CustomPacketPayload {
        public static final Type<DissolveBlocks> TYPE = new Type<>(ApocFx.id("dissolve_blocks"));
        public static final StreamCodec<ByteBuf, DissolveBlocks> STREAM_CODEC = StreamCodec.of(DissolveBlocks::write, DissolveBlocks::read);

        public DissolveBlocks {
            if (positions.size() != states.size()) throw new IllegalArgumentException("one state per position");
        }

        private static void write(ByteBuf buf, DissolveBlocks p) {
            BlockPos.STREAM_CODEC.encode(buf, p.min);
            BlockPos.STREAM_CODEC.encode(buf, p.max);
            VarInt.write(buf, p.positions.size());
            for (int i = 0; i < p.positions.size(); i++) {
                buf.writeLong(p.positions.get(i).asLong());
                VarInt.write(buf, p.states.get(i));
            }
            DissolveShape.STREAM_CODEC.encode(buf, p.shape);
            VarInt.write(buf, p.ticks);
            buf.writeInt(p.color);
            buf.writeBoolean(p.covering);
        }

        private static DissolveBlocks read(ByteBuf buf) {
            BlockPos min = BlockPos.STREAM_CODEC.decode(buf), max = BlockPos.STREAM_CODEC.decode(buf);
            int n = VarInt.read(buf);
            if (n < 0 || n > Dissolving.BLOCKS_PER_PAYLOAD) throw new DecoderException("too many blocks: " + n);
            List<BlockPos> positions = new ArrayList<>(n);
            List<Integer> states = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                positions.add(BlockPos.of(buf.readLong()));
                states.add(VarInt.read(buf));
            }
            return new DissolveBlocks(min, max, positions, states, DissolveShape.STREAM_CODEC.decode(buf), VarInt.read(buf), buf.readInt(), buf.readBoolean());
        }

        @Override
        public Type<DissolveBlocks> type() {
            return TYPE;
        }
    }

    /**
     * Sends {@code payload} to those of {@code players} whose client has the channel; returns how many. A connection
     * without it (a vanilla client, a test's mock player) must not be sent the payload at all: that throws.
     */
    public static int sendTo(Iterable<ServerPlayer> players, CustomPacketPayload payload) {
        int sent = 0;
        for (ServerPlayer player : players) {
            if (player.connection == null || !player.connection.hasChannel(payload)) continue;
            PacketDistributor.sendToPlayer(player, payload);
            sent++;
        }
        return sent;
    }

    /**
     * Registers the payloads. The handlers run only on a client; they reach the client classes inside lambdas, so a
     * dedicated server never loads them.
     */
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(PlayShot.TYPE, PlayShot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.play(p.shot())));
        r.playToClient(StopShot.TYPE, StopShot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(FxClient::stopShot));
        r.playToClient(Cover.TYPE, Cover.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.cover(p.cover())));
        r.playToClient(Blur.TYPE, Blur.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.blur(p.blur())));
        r.playToClient(Focus.TYPE, Focus.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.focus(p.focus())));
        r.playToClient(ClearScreen.TYPE, ClearScreen.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(FxClient::clearScreen));
        r.playToClient(DissolveEntity.TYPE, DissolveEntity.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> FxClient.dissolveEntity(p.entity(), p.shape(), p.ticks(), p.color(), p.elapsed(), p.takenAway())));
        r.playToClient(DissolveBlocks.TYPE, DissolveBlocks.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(
                () -> FxClient.dissolveBlocks(p.min(), p.max(), p.positions(), p.states(), p.shape(), p.ticks(), p.color(), p.covering())));
    }
}
