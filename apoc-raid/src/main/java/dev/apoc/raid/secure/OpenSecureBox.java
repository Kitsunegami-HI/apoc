package dev.apoc.raid.secure;

import dev.apoc.raid.ApocRaid;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The client asks for the player's {@link SecureBox} to be opened ({@code apoc_raid:open_secure_box}). */
public record OpenSecureBox() implements CustomPacketPayload {
    public static final OpenSecureBox INSTANCE = new OpenSecureBox();
    public static final Type<OpenSecureBox> TYPE = new Type<>(ApocRaid.id("open_secure_box"));
    private static final StreamCodec<RegistryFriendlyByteBuf, OpenSecureBox> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<OpenSecureBox> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, STREAM_CODEC, OpenSecureBox::handle);
    }

    private static void handle(OpenSecureBox payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) SecureBoxMenu.open(player);
        });
    }
}
