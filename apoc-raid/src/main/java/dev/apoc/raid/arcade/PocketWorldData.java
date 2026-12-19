package dev.apoc.raid.arcade;

import com.mojang.serialization.Codec;
import java.util.Arrays;
import java.util.Base64;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Value-typed wrapper around the 288-byte packed pocket Minecraft world stored on "The World" handheld console.
 * Implements value-based {@code equals} and {@code hashCode} as required by Minecraft 1.21 {@code DataComponents}.
 */
public record PocketWorldData(byte[] bytes) {
    public static final Codec<PocketWorldData> CODEC = Codec.STRING.xmap(
            s -> new PocketWorldData(Base64.getDecoder().decode(s)),
            d -> Base64.getEncoder().encodeToString(d.bytes));

    public static final StreamCodec<RegistryFriendlyByteBuf, PocketWorldData> STREAM_CODEC =
            ByteBufCodecs.byteArray(PocketMcGame.PACKED_BYTES).map(PocketWorldData::new, PocketWorldData::bytes).cast();

    public PocketWorldData {
        bytes = (bytes != null && bytes.length == PocketMcGame.PACKED_BYTES)
                ? Arrays.copyOf(bytes, bytes.length)
                : new PocketMcGame().pack();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PocketWorldData other && Arrays.equals(bytes, other.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }
}
