package dev.apoc.raid.sortie;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A sortie that ended, as the summary screen shows it ({@code apoc_raid:sortie_summary}). It goes to the player as the
 * sortie ends: at once for an extraction or a sortie given up, after the respawn for a death ({@link Debriefs}). What the
 * lists hold follows the outcome:
 * <ul>
 * <li>{@link Outcome#EXTRACTED}: {@code carried} is what they carried home, {@code intel} the intel settled;
 * <li>{@link Outcome#DIED}: {@code carried} is what was left on their corpse, {@code intel} this sortie's intel among it
 *     (it stays there, and the next extraction settles it once it is taken back); {@code corpse} says where the corpse
 *     lies, if they left one;
 * <li>{@link Outcome#ABANDONED}: {@code carried} is empty, {@code intel} the intel voided.
 * </ul>
 * A sortie that failed grants nothing.
 *
 * @param method        how they got out, such as {@code apoc_raid:fixed_point}; for a sortie that failed, the outcome's id
 * @param durationTicks game ticks from the start to the end
 */
public record SortieSummary(Outcome outcome, ResourceLocation method, long durationTicks, int kills, List<ItemStack> carried,
                            List<ItemStack> intel, Optional<CorpseReport> corpse) implements CustomPacketPayload {
    public static final Type<SortieSummary> TYPE = new Type<>(ApocRaid.id("sortie_summary"));

    /** How the sortie ended. */
    public enum Outcome {
        EXTRACTED, DIED, ABANDONED;

        public static final StreamCodec<ByteBuf, Outcome> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
                i -> values()[Mth.clamp(i, 0, values().length - 1)], Outcome::ordinal);

        /** {@code apoc_raid:died} and the like: a failed sortie's {@link SortieSummary#method}. */
        public ResourceLocation id() {
            return ApocRaid.id(name().toLowerCase(java.util.Locale.ROOT));
        }

        public boolean failed() {
            return this != EXTRACTED;
        }
    }

    /**
     * Where a corpse lies and how long it has, as its owner is told.
     *
     * @param pos          where it lies
     * @param region       the region it lies in, if its dimension is cut into regions
     * @param regionType   that region's type, if it has one
     * @param bearing      how to get there from the ark's anchorage (without the ark, the world spawn), if that is in the
     *                     same dimension
     * @param privateTicks active ticks left in which only the owner and their squad may open it; 0 once anyone may
     * @param lifeTicks    active ticks left before it is gone
     */
    public record CorpseReport(GlobalPos pos, Optional<RegionPos> region, Optional<ResourceLocation> regionType,
                               Optional<Bearing> bearing, long privateTicks, long lifeTicks) {
        public static final StreamCodec<ByteBuf, CorpseReport> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, CorpseReport::pos,
                ByteBufCodecs.optional(RegionPos.STREAM_CODEC), CorpseReport::region,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), CorpseReport::regionType,
                ByteBufCodecs.optional(Bearing.STREAM_CODEC), CorpseReport::bearing,
                ByteBufCodecs.VAR_LONG, CorpseReport::privateTicks,
                ByteBufCodecs.VAR_LONG, CorpseReport::lifeTicks,
                CorpseReport::new);
    }

    /**
     * The way from a known point to a corpse.
     *
     * @param fromArk whether the point is the ark's anchorage (else the world spawn)
     * @param dx      blocks east of it (west if negative)
     * @param dz      blocks south of it (north if negative)
     */
    public record Bearing(boolean fromArk, int dx, int dz) {
        public static final StreamCodec<ByteBuf, Bearing> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Bearing::fromArk,
                ByteBufCodecs.VAR_INT, Bearing::dx,
                ByteBufCodecs.VAR_INT, Bearing::dz,
                Bearing::new);

        /** Blocks across the ground, rounded. */
        public int distance() {
            return (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
        }

        /** Which of the eight compass points it lies towards: 0 north, 1 north-east, and so on clockwise. */
        public int compass() {
            double degrees = Math.toDegrees(Math.atan2(dx, -dz));
            return Math.floorMod((int) Math.round(degrees / 45), 8);
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, SortieSummary> STREAM_CODEC = StreamCodec.of(
            (buf, s) -> {
                Outcome.STREAM_CODEC.encode(buf, s.outcome);
                ResourceLocation.STREAM_CODEC.encode(buf, s.method);
                ByteBufCodecs.VAR_LONG.encode(buf, s.durationTicks);
                ByteBufCodecs.VAR_INT.encode(buf, s.kills);
                ItemStack.LIST_STREAM_CODEC.encode(buf, s.carried);
                ItemStack.LIST_STREAM_CODEC.encode(buf, s.intel);
                ByteBufCodecs.optional(CorpseReport.STREAM_CODEC).encode(buf, s.corpse);
            },
            buf -> new SortieSummary(Outcome.STREAM_CODEC.decode(buf), ResourceLocation.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ItemStack.LIST_STREAM_CODEC.decode(buf),
                    ItemStack.LIST_STREAM_CODEC.decode(buf), ByteBufCodecs.optional(CorpseReport.STREAM_CODEC).decode(buf)));

    /** Where the client opens the screen; set by apoc-raid's client side, absent on a dedicated server. */
    public static volatile java.util.function.Consumer<SortieSummary> clientHandler = s -> {};
    /** Told of each summary as it goes out, whether the player's client can take it or not: the GameTests listen here. */
    public static volatile BiConsumer<ServerPlayer, SortieSummary> onSend = (p, s) -> {};

    /** The intel it counts: settled, left on the corpse or voided, by the outcome. */
    public int intelCount() {
        return intel.stream().mapToInt(ItemStack::getCount).sum();
    }

    @Override
    public Type<SortieSummary> type() {
        return TYPE;
    }

    /** Sends it to {@code player}, if their client knows the payload (not, for one, GameTest players). */
    public void sendTo(ServerPlayer player) {
        onSend.accept(player, this);
        if (player.connection != null && player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, this);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // 2: the outcome and the corpse came in (#129).
        event.registrar("2").optional().playToClient(TYPE, STREAM_CODEC, SortieSummary::handle);
    }

    private static void handle(SortieSummary summary, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(summary));
    }
}
