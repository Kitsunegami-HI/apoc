package dev.apoc.raid.sortie;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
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
 * A sortie that failed grants nothing. The client says when it has shown a death's summary ({@link SummarySeen}); until
 * then the server keeps what it needs to send it again ({@link Debriefs}).
 *
 * @param sortie        the sortie's id
 * @param method        how they got out, such as {@code apoc_raid:fixed_point}; for a sortie that failed, the outcome's id
 * @param durationTicks game ticks from the start to the end
 */
public record SortieSummary(Outcome outcome, UUID sortie, ResourceLocation method, long durationTicks, int kills, Listing carried,
                            Listing intel, Optional<CorpseReport> corpse) implements CustomPacketPayload {
    public static final Type<SortieSummary> TYPE = new Type<>(ApocRaid.id("sortie_summary"));

    /**
     * Items as a summary lists them: stacks no bigger than their item stacks to, at most {@link Settlement#MAX_LISTED} of
     * them ({@link Settlement#listed}); {@code unlisted} more items did not fit in the list.
     */
    public record Listing(List<ItemStack> stacks, int unlisted) {
        public static final Listing NONE = new Listing(List.of(), 0);
        public static final StreamCodec<RegistryFriendlyByteBuf, Listing> STREAM_CODEC = StreamCodec.composite(
                ItemStack.LIST_STREAM_CODEC, Listing::stacks,
                ByteBufCodecs.VAR_INT, Listing::unlisted,
                Listing::new);

        /** Items in all, listed or not. */
        public int count() {
            return stacks.stream().mapToInt(ItemStack::getCount).sum() + unlisted;
        }

        public boolean isEmpty() {
            return stacks.isEmpty() && unlisted == 0;
        }
    }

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
     * @param pos          where it lies, as far as is known: where it was last seen
     * @param mayHaveMoved it was not where it was last seen, though that is loaded: carried off (water, a piston) into a
     *                     chunk that is not, or emptied or destroyed; nothing tells which, so {@code pos} is where it was
     *                     last seen and its time is counted on
     * @param region       the region it lies in, if its dimension is cut into regions
     * @param regionType   that region's type, if it has one
     * @param bearing      how to get there from the ark's anchorage (without the ark, the world spawn), if that is in the
     *                     same dimension
     * @param privateTicks active ticks left in which only the owner and their squad may open it; 0 once anyone may
     * @param lifeTicks    active ticks left before it is gone; 0 once its time is up
     */
    public record CorpseReport(GlobalPos pos, boolean mayHaveMoved, Optional<RegionPos> region, Optional<ResourceLocation> regionType,
                               Optional<Bearing> bearing, long privateTicks, long lifeTicks) {
        public static final StreamCodec<ByteBuf, CorpseReport> STREAM_CODEC = StreamCodec.of(
                (buf, r) -> {
                    GlobalPos.STREAM_CODEC.encode(buf, r.pos);
                    ByteBufCodecs.BOOL.encode(buf, r.mayHaveMoved);
                    ByteBufCodecs.optional(RegionPos.STREAM_CODEC).encode(buf, r.region);
                    ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC).encode(buf, r.regionType);
                    ByteBufCodecs.optional(Bearing.STREAM_CODEC).encode(buf, r.bearing);
                    ByteBufCodecs.VAR_LONG.encode(buf, r.privateTicks);
                    ByteBufCodecs.VAR_LONG.encode(buf, r.lifeTicks);
                },
                buf -> new CorpseReport(GlobalPos.STREAM_CODEC.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                        ByteBufCodecs.optional(RegionPos.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC).decode(buf),
                        ByteBufCodecs.optional(Bearing.STREAM_CODEC).decode(buf), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf)));

        /** Its time is up: it is gone, with whatever was left on it. */
        public boolean gone() {
            return lifeTicks <= 0;
        }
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
                UUIDUtil.STREAM_CODEC.encode(buf, s.sortie);
                ResourceLocation.STREAM_CODEC.encode(buf, s.method);
                ByteBufCodecs.VAR_LONG.encode(buf, s.durationTicks);
                ByteBufCodecs.VAR_INT.encode(buf, s.kills);
                Listing.STREAM_CODEC.encode(buf, s.carried);
                Listing.STREAM_CODEC.encode(buf, s.intel);
                ByteBufCodecs.optional(CorpseReport.STREAM_CODEC).encode(buf, s.corpse);
            },
            buf -> new SortieSummary(Outcome.STREAM_CODEC.decode(buf), UUIDUtil.STREAM_CODEC.decode(buf), ResourceLocation.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), Listing.STREAM_CODEC.decode(buf),
                    Listing.STREAM_CODEC.decode(buf), ByteBufCodecs.optional(CorpseReport.STREAM_CODEC).decode(buf)));

    /** Where the client opens the screen; set by apoc-raid's client side, absent on a dedicated server. */
    public static volatile java.util.function.Consumer<SortieSummary> clientHandler = s -> {};
    /** Told of each summary as it goes out, whether the player's client can take it or not: the GameTests listen here. */
    public static volatile BiConsumer<ServerPlayer, SortieSummary> onSend = (p, s) -> {};
    /**
     * Whether {@code player}'s client takes summaries (and says when it has shown one): a client with apoc-raid. The
     * GameTests' players have none; the tests may say otherwise.
     */
    public static volatile Predicate<ServerPlayer> shownTo = p -> p.connection != null && p.connection.hasChannel(TYPE);

    /** The intel it counts: settled, left on the corpse or voided, by the outcome. */
    public int intelCount() {
        return intel.count();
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
        // 2: the outcome and the corpse came in (#129). 3: the sortie's id, the items left out of the lists, and the
        // client's word that it showed a death's summary. 4: whether the corpse may have moved.
        event.registrar("4").optional()
                .playToClient(TYPE, STREAM_CODEC, SortieSummary::handle)
                .playToServer(SummarySeen.TYPE, SummarySeen.STREAM_CODEC, SummarySeen::handle);
    }

    private static void handle(SortieSummary summary, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(summary));
    }
}
