package dev.apoc.raid.sortie;

import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The client's word that it showed the summary of the sortie {@code sortie}, which ended in death
 * ({@code apoc_raid:summary_seen}). Until it comes the server keeps what it needs to send the summary again when the
 * player next logs in ({@link Debriefs#seen}). It is a receipt, not something the player does, so it does not go through
 * the lib's {@code PlayerActionEvent}: holding it back would only show the summary again.
 */
public record SummarySeen(UUID sortie) implements CustomPacketPayload {
    public static final Type<SummarySeen> TYPE = new Type<>(ApocRaid.id("summary_seen"));
    public static final StreamCodec<ByteBuf, SummarySeen> STREAM_CODEC = UUIDUtil.STREAM_CODEC.map(SummarySeen::new, SummarySeen::sortie);

    @Override
    public Type<SummarySeen> type() {
        return TYPE;
    }

    static void handle(SummarySeen seen, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) Debriefs.seen(player, seen.sortie());
        });
    }
}
