package dev.apoc.fx.net;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.ScreenStun;
import dev.apoc.fx.client.FxClient;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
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

    public record Flash(ScreenFlash flash) implements CustomPacketPayload {
        public static final Type<Flash> TYPE = new Type<>(ApocFx.id("flash"));
        public static final StreamCodec<ByteBuf, Flash> STREAM_CODEC = ScreenFlash.STREAM_CODEC.map(Flash::new, Flash::flash);

        @Override
        public Type<Flash> type() {
            return TYPE;
        }
    }

    public record Stun(ScreenStun stun) implements CustomPacketPayload {
        public static final Type<Stun> TYPE = new Type<>(ApocFx.id("stun"));
        public static final StreamCodec<ByteBuf, Stun> STREAM_CODEC = ScreenStun.STREAM_CODEC.map(Stun::new, Stun::stun);

        @Override
        public Type<Stun> type() {
            return TYPE;
        }
    }

    /** A title card, by its id ({@link dev.apoc.fx.ScreenFx#title}). */
    public record Title(ResourceLocation id) implements CustomPacketPayload {
        public static final Type<Title> TYPE = new Type<>(ApocFx.id("title"));
        public static final StreamCodec<ByteBuf, Title> STREAM_CODEC = ResourceLocation.STREAM_CODEC.map(Title::new, Title::id);

        @Override
        public Type<Title> type() {
            return TYPE;
        }
    }

    /** Transient world-space whitish flash illumination burst ({@link dev.apoc.fx.FlashBursts}). */
    public record FlashBurst(double x, double y, double z, float radius, float intensity, int durationTicks)
            implements CustomPacketPayload {
        public static final Type<FlashBurst> TYPE = new Type<>(ApocFx.id("flash_burst"));
        public static final StreamCodec<ByteBuf, FlashBurst> STREAM_CODEC = StreamCodec.of(FlashBurst::write, FlashBurst::read);

        private static void write(ByteBuf buf, FlashBurst p) {
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
            buf.writeFloat(p.radius);
            buf.writeFloat(p.intensity);
            VarInt.write(buf, p.durationTicks);
        }

        private static FlashBurst read(ByteBuf buf) {
            return new FlashBurst(
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), VarInt.read(buf));
        }

        @Override
        public Type<FlashBurst> type() {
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
            if (n < 0 || n > Dissolving.MAX_BLOCKS) throw new DecoderException("too many blocks: " + n);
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

    /** A source puts an atmosphere profile on the player, or changes it ({@link dev.apoc.fx.Atmosphere#set}). */
    public record SetAtmosphere(ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority,
                                AtmosphereOptions options) implements CustomPacketPayload {
        public static final Type<SetAtmosphere> TYPE = new Type<>(ApocFx.id("set_atmosphere"));
        public static final StreamCodec<ByteBuf, SetAtmosphere> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, SetAtmosphere::source,
                ResourceLocation.STREAM_CODEC, SetAtmosphere::profile,
                ByteBufCodecs.FLOAT, SetAtmosphere::strength,
                ByteBufCodecs.VAR_INT, SetAtmosphere::ticks,
                ByteBufCodecs.VAR_INT, SetAtmosphere::priority,
                AtmosphereOptions.STREAM_CODEC, SetAtmosphere::options,
                SetAtmosphere::new);

        @Override
        public Type<SetAtmosphere> type() {
            return TYPE;
        }
    }

    /** A source's atmosphere moves to a new strength, perhaps with new options ({@link dev.apoc.fx.Atmosphere#strength}). */
    public record AtmosphereStrength(ResourceLocation source, float strength, int ticks, Optional<AtmosphereOptions> options)
            implements CustomPacketPayload {
        public static final Type<AtmosphereStrength> TYPE = new Type<>(ApocFx.id("atmosphere_strength"));
        public static final StreamCodec<ByteBuf, AtmosphereStrength> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, AtmosphereStrength::source,
                ByteBufCodecs.FLOAT, AtmosphereStrength::strength,
                ByteBufCodecs.VAR_INT, AtmosphereStrength::ticks,
                ByteBufCodecs.optional(AtmosphereOptions.STREAM_CODEC), AtmosphereStrength::options,
                AtmosphereStrength::new);

        @Override
        public Type<AtmosphereStrength> type() {
            return TYPE;
        }
    }

    /** One source's atmosphere fades out, or every source's (empty). */
    public record ClearAtmosphere(Optional<ResourceLocation> source, int ticks) implements CustomPacketPayload {
        public static final Type<ClearAtmosphere> TYPE = new Type<>(ApocFx.id("clear_atmosphere"));
        public static final StreamCodec<ByteBuf, ClearAtmosphere> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), ClearAtmosphere::source,
                ByteBufCodecs.VAR_INT, ClearAtmosphere::ticks,
                ClearAtmosphere::new);

        @Override
        public Type<ClearAtmosphere> type() {
            return TYPE;
        }
    }

    /** A world-space volumetric smoke or chemical cloud synced from {@link dev.apoc.fx.Smokes}. */
    public record AddSmoke(
            int id, double x, double y, double z, float radius, float height, int color,
            float density, float seed, long startGameTime, int durationTicks) implements CustomPacketPayload {
        public static final Type<AddSmoke> TYPE = new Type<>(ApocFx.id("add_smoke"));
        public static final StreamCodec<ByteBuf, AddSmoke> STREAM_CODEC = StreamCodec.of(AddSmoke::write, AddSmoke::read);

        private static void write(ByteBuf buf, AddSmoke p) {
            VarInt.write(buf, p.id);
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
            buf.writeFloat(p.radius);
            buf.writeFloat(p.height);
            buf.writeInt(p.color);
            buf.writeFloat(p.density);
            buf.writeFloat(p.seed);
            buf.writeLong(p.startGameTime);
            VarInt.write(buf, p.durationTicks);
        }

        private static AddSmoke read(ByteBuf buf) {
            return new AddSmoke(
                    VarInt.read(buf), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readInt(),
                    buf.readFloat(), buf.readFloat(), buf.readLong(), VarInt.read(buf));
        }

        @Override
        public Type<AddSmoke> type() {
            return TYPE;
        }
    }

    /** Removes a synced smoke cloud early by server id. */
    public record RemoveSmoke(int id) implements CustomPacketPayload {
        public static final Type<RemoveSmoke> TYPE = new Type<>(ApocFx.id("remove_smoke"));
        public static final StreamCodec<ByteBuf, RemoveSmoke> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(RemoveSmoke::new, RemoveSmoke::id);

        @Override
        public Type<RemoveSmoke> type() {
            return TYPE;
        }
    }

    /** A tall column of smoke is lit, or was a while ago ({@link dev.apoc.fx.SmokeColumns}). */
    public record AddColumn(int id, double x, double y, double z, float height, float radius, int color, float seed, long since, long until)
            implements CustomPacketPayload {
        public static final Type<AddColumn> TYPE = new Type<>(ApocFx.id("add_column"));
        public static final StreamCodec<ByteBuf, AddColumn> STREAM_CODEC = StreamCodec.of(AddColumn::write, AddColumn::read);

        private static void write(ByteBuf buf, AddColumn p) {
            VarInt.write(buf, p.id);
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
            buf.writeFloat(p.height);
            buf.writeFloat(p.radius);
            buf.writeInt(p.color);
            buf.writeFloat(p.seed);
            buf.writeLong(p.since);
            buf.writeLong(p.until);
        }

        private static AddColumn read(ByteBuf buf) {
            return new AddColumn(VarInt.read(buf), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                    buf.readInt(), buf.readFloat(), buf.readLong(), buf.readLong());
        }

        @Override
        public Type<AddColumn> type() {
            return TYPE;
        }
    }

    /** A column of smoke is put out at the game time {@code until}. */
    public record EndColumn(int id, long until) implements CustomPacketPayload {
        public static final Type<EndColumn> TYPE = new Type<>(ApocFx.id("end_column"));
        public static final StreamCodec<ByteBuf, EndColumn> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, EndColumn::id,
                ByteBufCodecs.VAR_LONG, EndColumn::until,
                EndColumn::new);

        @Override
        public Type<EndColumn> type() {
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
        // "5" since 0.23.0: adds title cards.
        PayloadRegistrar r = event.registrar("5");
        r.playToClient(PlayShot.TYPE, PlayShot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.play(p.shot())));
        r.playToClient(StopShot.TYPE, StopShot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(FxClient::stopShot));
        r.playToClient(Cover.TYPE, Cover.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.cover(p.cover())));
        r.playToClient(Blur.TYPE, Blur.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.blur(p.blur())));
        r.playToClient(Focus.TYPE, Focus.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.focus(p.focus())));
        r.playToClient(Flash.TYPE, Flash.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.flash(p.flash())));
        r.playToClient(Stun.TYPE, Stun.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.stun(p.stun())));
        r.playToClient(Title.TYPE, Title.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.title(p.id())));
        r.playToClient(FlashBurst.TYPE, FlashBurst.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> FxClient.flashBurst(p.x(), p.y(), p.z(), p.radius(), p.intensity(), p.durationTicks())));
        r.playToClient(ClearScreen.TYPE, ClearScreen.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(FxClient::clearScreen));
        r.playToClient(DissolveEntity.TYPE, DissolveEntity.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> FxClient.dissolveEntity(p.entity(), p.shape(), p.ticks(), p.color(), p.elapsed(), p.takenAway())));
        r.playToClient(DissolveBlocks.TYPE, DissolveBlocks.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(
                () -> FxClient.dissolveBlocks(p.min(), p.max(), p.positions(), p.states(), p.shape(), p.ticks(), p.color(), p.covering())));
        r.playToClient(SetAtmosphere.TYPE, SetAtmosphere.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(
                () -> FxClient.atmosphere(p.source(), p.profile(), p.strength(), p.ticks(), p.priority(), p.options())));
        r.playToClient(AtmosphereStrength.TYPE, AtmosphereStrength.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(
                () -> FxClient.atmosphereStrength(p.source(), p.strength(), p.ticks(), p.options().orElse(null))));
        r.playToClient(ClearAtmosphere.TYPE, ClearAtmosphere.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(
                () -> FxClient.clearAtmosphere(p.source().orElse(null), p.ticks())));
        r.playToClient(AddSmoke.TYPE, AddSmoke.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.addSmoke(
                p.id(), p.x(), p.y(), p.z(), p.radius(), p.height(), p.color(),
                p.density(), p.seed(), p.startGameTime(), p.durationTicks())));
        r.playToClient(RemoveSmoke.TYPE, RemoveSmoke.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.removeSmoke(p.id())));
        r.playToClient(AddColumn.TYPE, AddColumn.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.addColumn(
                p.id(), p.x(), p.y(), p.z(), p.height(), p.radius(), p.color(), p.seed(), p.since(), p.until())));
        r.playToClient(EndColumn.TYPE, EndColumn.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> FxClient.endColumn(p.id(), p.until())));
    }
}
