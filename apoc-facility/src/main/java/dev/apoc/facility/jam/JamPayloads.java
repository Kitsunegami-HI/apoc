package dev.apoc.facility.jam;

import dev.apoc.facility.ApocFacility;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The jammed doors on the wire, and what a client knows of them: those of the chunks it has. */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class JamPayloads {
    private static final Map<ChunkPos, Map<BlockPos, ResourceLocation>> KNOWN = new ConcurrentHashMap<>();

    private JamPayloads() {}

    /** The doors of {@code chunk} that are jammed now, each by the block it goes by, and what jams it: all of them. */
    public record InChunk(ChunkPos chunk, Map<BlockPos, ResourceLocation> doors) implements CustomPacketPayload {
        public static final Type<InChunk> TYPE = new Type<>(ApocFacility.id("door_jams"));
        public static final StreamCodec<ByteBuf, InChunk> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG.map(ChunkPos::new, ChunkPos::toLong), InChunk::chunk,
                ByteBufCodecs.map(HashMap::new, BlockPos.STREAM_CODEC, ResourceLocation.STREAM_CODEC), InChunk::doors,
                InChunk::new);

        @Override
        public Type<InChunk> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocFacility.MODID).versioned("1").playToClient(InChunk.TYPE, InChunk.STREAM_CODEC, (told, context) -> {
            if (told.doors().isEmpty()) KNOWN.remove(told.chunk());
            else KNOWN.put(told.chunk(), Map.copyOf(told.doors()));
        });
    }

    // ---- On the client.

    public static boolean any() {
        return !KNOWN.isEmpty();
    }

    static Optional<ResourceLocation> by(BlockPos door) {
        Map<BlockPos, ResourceLocation> doors = KNOWN.get(new ChunkPos(door));
        return doors == null ? Optional.empty() : Optional.ofNullable(doors.get(door));
    }

    /** Every jammed door the client knows of. */
    public static void each(BiConsumer<BlockPos, ResourceLocation> door) {
        KNOWN.values().forEach(doors -> doors.forEach(door));
    }

    /** The client lets go of {@code chunk}. */
    public static void forget(ChunkPos chunk) {
        KNOWN.remove(chunk);
    }

    /** The client leaves the dimension. */
    public static void forgetAll() {
        KNOWN.clear();
    }
}
