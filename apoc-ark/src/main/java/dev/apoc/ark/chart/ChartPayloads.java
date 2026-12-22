package dev.apoc.ark.chart;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The chart table on the wire. Using it, the server sends the chart ({@link OpenChart}: the regions round the ark, what
 * changes slowly) and how things stand ({@link ChartStatus}: the tank, the vote, who is down on the surface); the client
 * asks again for the second every second while the screen is open ({@link Ask}), proposes a region ({@link Propose})
 * and votes ({@link Ballot}). The server checks everything again.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ChartPayloads {
    private ChartPayloads() {}

    /**
     * A region on the chart.
     *
     * @param surveyed   how much of it has been surveyed (generated and mapped), 0–100
     * @param biome      the biome at its middle
     * @param tier       its tier with apoc-raid (1–5); 0 without
     * @param miasma     its miasma with apoc-raid (0–100)
     * @param structures what stands there, where it has been surveyed
     * @param towns      the towns with their middle there, once any of them has been surveyed
     */
    public record Region(int x, int z, ResourceLocation biome, int surveyed, int tier, float miasma, List<ChartStructures.Mark> structures, List<Town> towns) {
        static final StreamCodec<ByteBuf, ChartStructures.Mark> MARK = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, ChartStructures.Mark::structure,
                ByteBufCodecs.VAR_INT, ChartStructures.Mark::x,
                ByteBufCodecs.VAR_INT, ChartStructures.Mark::z,
                ChartStructures.Mark::new);
        public static final StreamCodec<ByteBuf, Region> STREAM_CODEC = StreamCodec.of((buf, r) -> {
            FriendlyByteBuf out = new FriendlyByteBuf(buf);
            out.writeVarInt(r.x);
            out.writeVarInt(r.z);
            out.writeResourceLocation(r.biome);
            out.writeVarInt(r.surveyed);
            out.writeVarInt(r.tier);
            out.writeFloat(r.miasma);
            MARK.apply(ByteBufCodecs.list()).encode(buf, r.structures);
            Town.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, r.towns);
        }, buf -> {
            FriendlyByteBuf in = new FriendlyByteBuf(buf);
            return new Region(in.readVarInt(), in.readVarInt(), in.readResourceLocation(), in.readVarInt(), in.readVarInt(), in.readFloat(),
                    MARK.apply(ByteBufCodecs.list()).decode(buf), Town.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf));
        });
    }

    /** A town, and where its middle is. */
    public record Town(Component name, int x, int z) {
        static final StreamCodec<ByteBuf, Town> STREAM_CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, Town::name,
                ByteBufCodecs.VAR_INT, Town::x,
                ByteBufCodecs.VAR_INT, Town::z,
                Town::new);
    }

    /**
     * Opens the chart screen.
     *
     * @param table        the table used, sent back with what the player does there
     * @param surface      the dimension the ark flies over
     * @param anchorX      where the ark is anchored
     * @param anchorZ      where the ark is anchored
     * @param regionBlocks the side of a region in blocks, as the server has it
     * @param radius       how many regions out from the ark's the chart shows
     * @param raid         whether apoc-raid is there to say each region's tier and miasma
     * @param redraw       sent in answer to an open screen asking for the chart again: dropped if it is closed by then
     * @param regions      the regions shown, row by row
     */
    public record OpenChart(BlockPos table, ResourceKey<Level> surface, int anchorX, int anchorZ, int regionBlocks, int radius, boolean raid,
                            boolean redraw, List<Region> regions) implements CustomPacketPayload {
        public static final Type<OpenChart> TYPE = new Type<>(ApocArk.id("chart"));
        public static final StreamCodec<ByteBuf, OpenChart> STREAM_CODEC = StreamCodec.of((buf, o) -> {
            FriendlyByteBuf out = new FriendlyByteBuf(buf);
            out.writeBlockPos(o.table);
            out.writeResourceKey(o.surface);
            out.writeVarInt(o.anchorX);
            out.writeVarInt(o.anchorZ);
            out.writeVarInt(o.regionBlocks);
            out.writeVarInt(o.radius);
            out.writeBoolean(o.raid);
            out.writeBoolean(o.redraw);
            Region.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, o.regions);
        }, buf -> {
            FriendlyByteBuf in = new FriendlyByteBuf(buf);
            return new OpenChart(in.readBlockPos(), in.readResourceKey(Registries.DIMENSION), in.readVarInt(), in.readVarInt(), in.readVarInt(),
                    in.readVarInt(), in.readBoolean(), in.readBoolean(), Region.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf));
        });

        @Override
        public Type<OpenChart> type() {
            return TYPE;
        }
    }

    /** Someone, and where they are (or lie). */
    public record Person(String name, int x, int z) {
        static final StreamCodec<ByteBuf, Person> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Person::name,
                ByteBufCodecs.VAR_INT, Person::x,
                ByteBufCodecs.VAR_INT, Person::z,
                Person::new);
    }

    /**
     * The vote running, as the player at the table sees it.
     *
     * @param number    which vote it is: a ballot names it
     * @param ticksLeft until it is counted
     * @param mine      the player's own ballot: 1 for, -1 against, 0 none yet
     * @param yes       the names of those online who are for it
     * @param no        the names of those online who are against it
     * @param online    how many are online: everyone counts
     */
    public record VoteView(int number, String proposer, int regionX, int regionZ, int toX, int toZ, int fuel, int ticksLeft, int mine, List<String> yes,
                           List<String> no, int online) {
        static final StreamCodec<ByteBuf, VoteView> STREAM_CODEC = StreamCodec.of((buf, v) -> {
            FriendlyByteBuf out = new FriendlyByteBuf(buf);
            out.writeVarInt(v.number);
            out.writeUtf(v.proposer);
            out.writeVarInt(v.regionX);
            out.writeVarInt(v.regionZ);
            out.writeVarInt(v.toX);
            out.writeVarInt(v.toZ);
            out.writeVarInt(v.fuel);
            out.writeVarInt(v.ticksLeft);
            out.writeVarInt(v.mine);
            out.writeCollection(v.yes, FriendlyByteBuf::writeUtf);
            out.writeCollection(v.no, FriendlyByteBuf::writeUtf);
            out.writeVarInt(v.online);
        }, buf -> {
            FriendlyByteBuf in = new FriendlyByteBuf(buf);
            return new VoteView(in.readVarInt(), in.readUtf(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(),
                    in.readVarInt(), in.readList(FriendlyByteBuf::readUtf), in.readList(FriendlyByteBuf::readUtf), in.readVarInt());
        });
    }

    /**
     * How things stand, for the chart screen.
     *
     * @param dimension      the dimension the ark flies over now
     * @param anchorX        where the ark is anchored now: the chart is redrawn round it if it was drawn elsewhere
     * @param anchorZ        where the ark is anchored now
     * @param fuel           what the tank holds
     * @param fuelPerRegion  what a voyage burns for each region it crosses
     * @param stayLeft       ticks before another voyage may be proposed (the stay after mooring); 0 for none
     * @param vote           the vote running
     * @param underWay       whether a voyage is planned or under way
     * @param surface        who is down on the surface, and where
     * @param corpses        whose corpses lie on the surface, and where (apoc-raid's; none without it)
     * @param departTicks    the countdown before a voyage sets off
     * @param speed          how fast the ark sails, in blocks a second
     * @param minFlightTicks the shortest a voyage takes
     * @param holdRadius     the circle it sails round a destination not ready yet
     */
    public record ChartStatus(BlockPos table, ResourceKey<Level> dimension, int anchorX, int anchorZ, int fuel, int fuelPerRegion, int stayLeft, Optional<VoteView> vote, boolean underWay,
                              List<Person> surface, List<Person> corpses, int departTicks, double speed, int minFlightTicks, int holdRadius)
            implements CustomPacketPayload {
        public static final Type<ChartStatus> TYPE = new Type<>(ApocArk.id("chart_status"));
        public static final StreamCodec<ByteBuf, ChartStatus> STREAM_CODEC = StreamCodec.of((buf, s) -> {
            FriendlyByteBuf out = new FriendlyByteBuf(buf);
            out.writeBlockPos(s.table);
            out.writeResourceKey(s.dimension);
            out.writeVarInt(s.anchorX);
            out.writeVarInt(s.anchorZ);
            out.writeVarInt(s.fuel);
            out.writeVarInt(s.fuelPerRegion);
            out.writeVarInt(s.stayLeft);
            ByteBufCodecs.optional(VoteView.STREAM_CODEC).encode(buf, s.vote);
            out.writeBoolean(s.underWay);
            Person.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, s.surface);
            Person.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, s.corpses);
            out.writeVarInt(s.departTicks);
            out.writeDouble(s.speed);
            out.writeVarInt(s.minFlightTicks);
            out.writeVarInt(s.holdRadius);
        }, buf -> {
            FriendlyByteBuf in = new FriendlyByteBuf(buf);
            return new ChartStatus(in.readBlockPos(), in.readResourceKey(Registries.DIMENSION), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), ByteBufCodecs.optional(VoteView.STREAM_CODEC).decode(buf),
                    in.readBoolean(), Person.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf), Person.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf),
                    in.readVarInt(), in.readDouble(), in.readVarInt(), in.readVarInt());
        });

        @Override
        public Type<ChartStatus> type() {
            return TYPE;
        }
    }

    /**
     * The screen at {@code table} asks how things stand; {@code whole}: the chart as well, as on opening it (the ark has
     * moored somewhere else since it was drawn).
     */
    public record Ask(BlockPos table, boolean whole) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ApocArk.id("chart_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Ask::table,
                ByteBufCodecs.BOOL, Ask::whole,
                Ask::new);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** The player at {@code table} proposes a voyage to the region {@code x, z}. */
    public record Propose(BlockPos table, int x, int z) implements CustomPacketPayload {
        public static final Type<Propose> TYPE = new Type<>(ApocArk.id("chart_propose"));
        public static final StreamCodec<ByteBuf, Propose> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Propose::table,
                ByteBufCodecs.VAR_INT, Propose::x,
                ByteBufCodecs.VAR_INT, Propose::z,
                Propose::new);

        @Override
        public Type<Propose> type() {
            return TYPE;
        }
    }

    /** The player at {@code table} votes for the voyage proposed in vote {@code number}, or against. */
    public record Ballot(BlockPos table, int number, boolean yes) implements CustomPacketPayload {
        public static final Type<Ballot> TYPE = new Type<>(ApocArk.id("chart_ballot"));
        public static final StreamCodec<ByteBuf, Ballot> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Ballot::table,
                ByteBufCodecs.VAR_INT, Ballot::number,
                ByteBufCodecs.BOOL, Ballot::yes,
                Ballot::new);

        @Override
        public Type<Ballot> type() {
            return TYPE;
        }
    }

    /** The client handlers reach the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        // 4: the towns.
        PayloadRegistrar r = event.registrar("4");
        r.playToClient(OpenChart.TYPE, OpenChart.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ChartScreen.open(p)));
        r.playToClient(ChartStatus.TYPE, ChartStatus.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ChartScreen.receive(p)));
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> ChartTables.ask((ServerPlayer) ctx.player(), p.table(), p.whole())));
        r.playToServer(Propose.TYPE, Propose.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ChartTables.propose((ServerPlayer) ctx.player(), p.table(), p.x(), p.z())));
        r.playToServer(Ballot.TYPE, Ballot.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ChartTables.ballot((ServerPlayer) ctx.player(), p.number(), p.yes())));
    }
}
