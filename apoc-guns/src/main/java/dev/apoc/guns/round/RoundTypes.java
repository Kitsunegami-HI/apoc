package dev.apoc.guns.round;

import dev.apoc.guns.ApocGuns;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The special rounds there are; clients are sent them, to name and colour them. */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class RoundTypes {
    private static volatile Map<ResourceLocation, RoundType> types = Map.of();

    public static final CodecJsonLoader<RoundType> LOADER = new CodecJsonLoader<>("apoc_guns/round", RoundType.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, RoundType> entries) {
            types = entries;
        }
    };

    private RoundTypes() {}

    public static Map<ResourceLocation, RoundType> all() {
        return types;
    }

    public static Optional<RoundType> get(ResourceLocation id) {
        return Optional.ofNullable(types.get(id));
    }

    /** A round's name, in its colour; the ordinary one's, for none. */
    public static Component name(Optional<ResourceLocation> round) {
        return round.<Component>map(id -> RoundType.name(id).withStyle(style -> style.withColor(get(id).map(RoundType::color).orElse(null))))
                .orElseGet(() -> Component.translatable("round.apoc_guns.ordinary"));
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Payload payload = new Payload(types);
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        });
    }

    public record Payload(Map<ResourceLocation, RoundType> types) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("rounds"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.fromCodec(RoundType.CODEC)), Payload::types,
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void received(Payload payload) {
            RoundTypes.types = Map.copyOf(payload.types);
        }
    }
}
