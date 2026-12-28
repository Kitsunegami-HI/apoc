package dev.apoc.ark.battery;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Voyages;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One snapshot for every watch station aboard. Only a seated gunner receives surface contacts. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ShipFeed {
    private ShipFeed() {}

    public record Readings(float speed, int fuel, int engine, int bay, int infirmary, boolean flying) implements CustomPacketPayload {
        public static final Type<Readings> TYPE = new Type<>(ApocArk.id("ship_readings"));
        static final StreamCodec<ByteBuf, Readings> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Readings::speed, ByteBufCodecs.VAR_INT, Readings::fuel,
                ByteBufCodecs.VAR_INT, Readings::engine, ByteBufCodecs.VAR_INT, Readings::bay,
                ByteBufCodecs.VAR_INT, Readings::infirmary, ByteBufCodecs.BOOL, Readings::flying, Readings::new);
        @Override public Type<Readings> type() { return TYPE; }
    }

    public record Fire(BlockPos mount, LandingArea area, int x, int z) implements CustomPacketPayload {
        public static final Type<Fire> TYPE = new Type<>(ApocArk.id("main_gun_fire"));
        static final StreamCodec<ByteBuf, Fire> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Fire::mount, LandingArea.STREAM_CODEC, Fire::area,
                ByteBufCodecs.VAR_INT, Fire::x, ByteBufCodecs.VAR_INT, Fire::z, Fire::new);
        @Override public Type<Fire> type() { return TYPE; }
    }

    public record Contact(BlockPos pos, boolean friendly) {
        static final StreamCodec<ByteBuf, Contact> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Contact::pos, ByteBufCodecs.BOOL, Contact::friendly, Contact::new);
    }

    public record Returns(LandingArea area, List<Contact> contacts) implements CustomPacketPayload {
        public static final Type<Returns> TYPE = new Type<>(ApocArk.id("main_gun_contacts"));
        static final StreamCodec<ByteBuf, Returns> CODEC = StreamCodec.composite(
                LandingArea.STREAM_CODEC, Returns::area, Contact.CODEC.apply(ByteBufCodecs.list(96)), Returns::contacts, Returns::new);
        @Override public Type<Returns> type() { return TYPE; }
    }

    public record Round(int id, ResourceKey<Level> surface, BlockPos mount, BlockPos pos, long time,
                        boolean impact, boolean water) implements CustomPacketPayload {
        public static final Type<Round> TYPE = new Type<>(ApocArk.id("main_gun_flight"));
        public static final StreamCodec<FriendlyByteBuf, Round> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeResourceLocation(p.surface.location());
            b.writeBlockPos(p.mount);
            b.writeBlockPos(p.pos);
            b.writeVarLong(p.time);
            b.writeBoolean(p.impact);
            b.writeBoolean(p.water);
        }, b -> new Round(b.readVarInt(), ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, b.readResourceLocation()),
                b.readBlockPos(), b.readBlockPos(), b.readVarLong(), b.readBoolean(), b.readBoolean()));
        @Override public Type<Round> type() { return TYPE; }
    }

    @SubscribeEvent
    static void packets(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1");
        SurfaceCamera.register(r);
        r.playToClient(Readings.TYPE, Readings.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.WatchInstruments.receive(p)));
        r.playToClient(Returns.TYPE, Returns.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.GunSight.receive(p)));
        r.playToClient(Round.TYPE, Round.CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.GunSight.round(p)));
        r.playToServer(Fire.TYPE, Fire.CODEC, (p, ctx) -> ctx.enqueueWork(() -> MainBattery.fire((ServerPlayer) ctx.player(), p)));
    }

    public static Readings read(MinecraftServer server) {
        HullModules hull = HullModules.get(server);
        double speed = Voyages.plan(server).map(p -> p.at(Voyages.now(server)).speed() * 20).orElse(0.0);
        return new Readings((float) speed, ArkVoyage.get(server).fuel(), hull.condition(HullModule.ENGINE),
                hull.condition(HullModule.POD_BAY), hull.condition(HullModule.INFIRMARY), Voyages.underWay(server));
    }

    /** Consoles already present in a saved bridge predate their display entity.
     * Only inspect this loaded chunk, using the section palette to skip ordinary sections. */
    @SubscribeEvent
    static void load(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(ArkDimension.key())
                || !(event.getChunk() instanceof LevelChunk chunk)) return;
        Runnable restore = () -> chunk.findBlocks(state -> state.is(ArkBlocks.BRIDGE_CONSOLE.get()), (pos, state) -> {
            if (chunk.getBlockEntity(pos) == null) {
                chunk.getBlockEntity(pos.immutable(), LevelChunk.EntityCreationType.IMMEDIATE);
                chunk.setUnsaved(true);
            }
        });
        if (level.getServer().isSameThread()) restore.run();
        else level.getServer().execute(restore);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        MainBattery.tick(server);
        SurfaceCamera.tick(server);
        if (server.getTickCount() % 5 != 0) return;
        var ark = ArkDimension.level(server);
        if (ark == null || ark.players().isEmpty()) return;
        Readings state = read(server);
        Returns contacts = null;
        for (ServerPlayer player : ark.players()) {
            if (player.connection == null || !player.connection.hasChannel(Readings.TYPE)) continue;
            PacketDistributor.sendToPlayer(player, state);
            if (!state.flying() && player.getVehicle() instanceof WatchSeat seat && seat.gun() && seat.valid()) {
                if (contacts == null) contacts = MainBattery.contacts(server);
                if (contacts != null) PacketDistributor.sendToPlayer(player, contacts);
            }
        }
    }
}
