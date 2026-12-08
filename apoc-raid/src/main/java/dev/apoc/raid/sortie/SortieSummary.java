package dev.apoc.raid.sortie;

import dev.apoc.raid.ApocRaid;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A settled sortie, as the summary screen shows it: how the player got out, how long it took, what they killed, the
 * intel settled and what they carried home. Sent to the player as they extract ({@code apoc_raid:sortie_summary}).
 *
 * @param durationTicks game ticks from the start to the extraction
 */
public record SortieSummary(ResourceLocation method, long durationTicks, int kills, List<ItemStack> carried, List<ItemStack> intel)
        implements CustomPacketPayload {
    public static final Type<SortieSummary> TYPE = new Type<>(ApocRaid.id("sortie_summary"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SortieSummary> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, SortieSummary::method,
            ByteBufCodecs.VAR_LONG, SortieSummary::durationTicks,
            ByteBufCodecs.VAR_INT, SortieSummary::kills,
            ItemStack.LIST_STREAM_CODEC, SortieSummary::carried,
            ItemStack.LIST_STREAM_CODEC, SortieSummary::intel,
            SortieSummary::new);

    /** Where the client opens the screen; set by apoc-raid's client side, absent on a dedicated server. */
    public static volatile java.util.function.Consumer<SortieSummary> clientHandler = s -> {};

    @Override
    public Type<SortieSummary> type() {
        return TYPE;
    }

    /** Sends it to {@code player}, if their client knows the payload (not, for one, GameTest players). */
    public void sendTo(ServerPlayer player) {
        if (player.connection != null && player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, this);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, STREAM_CODEC, SortieSummary::handle);
    }

    private static void handle(SortieSummary summary, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(summary));
    }
}
