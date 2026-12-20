package dev.apoc.meme;

import dev.apoc.lib.event.PlayerActionEvent;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/** Clients may report one colour, never the owner, dose count, effect, target position or elapsed time. */
public record SkinSample(int seatId, int rgb) implements CustomPacketPayload {
    public static final Type<SkinSample> TYPE = new Type<>(ApocMeme.id("skin_sample"));
    public static final StreamCodec<ByteBuf, SkinSample> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SkinSample::seatId, ByteBufCodecs.INT, SkinSample::rgb, SkinSample::new);

    @Override public Type<SkinSample> type() { return TYPE; }

    public void receive(Player player) {
        if (player.getVehicle() instanceof BathSeat seat && seat.getId() == seatId && seat.needsSample()
                && rgb >= 0 && rgb <= 0xFFFFFF && PlayerActionEvent.allowed(player, TYPE.id())) seat.sample(rgb);
    }
}
