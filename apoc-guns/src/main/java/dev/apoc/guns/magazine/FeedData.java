package dev.apoc.guns.magazine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.guns.ApocGuns;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** What data says of guns and their magazines, where what {@link Capacities} makes of them is not it. Clients are sent it. */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class FeedData {
    /**
     * In {@code data/<namespace>/apoc_guns/feed/<name>.json}.
     *
     * @param magazine whether these guns take magazines; those that do not are loaded as TaCZ has it
     * @param kind     the kind of magazines they take, if it is not the kind of gun they are
     */
    public record Guns(List<ResourceLocation> guns, boolean magazine, Optional<String> kind) {
        static final Codec<Guns> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.listOf().fieldOf("guns").forGetter(Guns::guns),
                Codec.BOOL.fieldOf("magazine").forGetter(Guns::magazine),
                Codec.STRING.optionalFieldOf("kind").forGetter(Guns::kind)
        ).apply(i, Guns::new));
    }

    /** How many rounds a family's magazines hold; 0 for a size there is not to be. In {@code data/<namespace>/apoc_guns/magazine/<name>.json}. */
    public record Sizes(ResourceLocation ammo, String kind, Optional<Integer> standard, Optional<Integer> extended, Optional<Integer> drum) {
        static final Codec<Sizes> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("ammo").forGetter(Sizes::ammo),
                Codec.STRING.fieldOf("kind").forGetter(Sizes::kind),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("standard").forGetter(Sizes::standard),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("extended").forGetter(Sizes::extended),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("drum").forGetter(Sizes::drum)
        ).apply(i, Sizes::new));
    }

    private static volatile Payload now = new Payload(List.of(), List.of());

    static final CodecJsonLoader<Guns> GUNS = new CodecJsonLoader<>("apoc_guns/feed", Guns.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Guns> entries) {
            now = new Payload(List.copyOf(entries.values()), now.sizes);
        }
    };
    static final CodecJsonLoader<Sizes> SIZES = new CodecJsonLoader<>("apoc_guns/magazine", Sizes.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Sizes> entries) {
            now = new Payload(now.guns, List.copyOf(entries.values()));
        }
    };

    private FeedData() {}

    public static Payload now() {
        return now;
    }

    @SubscribeEvent
    static void addLoaders(AddReloadListenerEvent event) {
        event.addListener(GUNS);
        event.addListener(SIZES);
    }

    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Payload payload = now;
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        });
    }

    public record Payload(List<Guns> guns, List<Sizes> sizes) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("feed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodec(Guns.CODEC.listOf()), Payload::guns,
                ByteBufCodecs.fromCodec(Sizes.CODEC.listOf()), Payload::sizes,
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void received(Payload payload) {
            now = payload;
        }
    }
}
