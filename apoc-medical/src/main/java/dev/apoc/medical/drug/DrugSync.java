package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * What a client needs to know of the drugs to use them: per item, how long using it takes, how it looks, whether it can
 * be interrupted, its tier and what it is used on (for the tooltip), and which parts it goes on (the medical screen). Sent on joining and on every reload
 * ({@code OnDatapackSyncEvent}); everything else stays on the server.
 */
public final class DrugSync {
    /** One drug as the client sees it. */
    public record Info(int useTicks, Drug.Animation animation, boolean interruptible, Drug.Tier tier, Drug.Target target, PartRule rule) {
        static final StreamCodec<RegistryFriendlyByteBuf, Info> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Info::useTicks,
                ByteBufCodecs.idMapper(i -> Drug.Animation.values()[i], Drug.Animation::ordinal), Info::animation,
                ByteBufCodecs.BOOL, Info::interruptible,
                ByteBufCodecs.idMapper(i -> Drug.Tier.values()[i], Drug.Tier::ordinal), Info::tier,
                ByteBufCodecs.idMapper(i -> Drug.Target.values()[i], Drug.Target::ordinal), Info::target,
                PartRule.STREAM_CODEC, Info::rule,
                Info::new);

        static Info of(Drug drug) {
            return new Info(drug.useTicks(), drug.animation(), drug.interruptible(), drug.tier(), drug.target(), PartRule.of(drug));
        }
    }

    /** Every drug item, by item id. */
    public record Payload(Map<ResourceLocation, Info> drugs) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocMedical.id("drugs"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, Info.STREAM_CODEC), Payload::drugs,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** On the client: what the server last sent. */
    private static volatile Map<ResourceLocation, Info> client = Map.of();

    private DrugSync() {}

    static Payload payload(Map<ResourceLocation, Drug> drugs) {
        Map<ResourceLocation, Info> out = new HashMap<>();
        drugs.values().forEach(d -> out.put(BuiltInRegistries.ITEM.getKey(d.item()), Info.of(d)));
        return new Payload(out);
    }

    /** Packet handler (client). */
    public static void received(Payload payload) {
        client = Map.copyOf(payload.drugs());
    }

    /**
     * What the item is as a drug: the server's own data where there is a server (dedicated or the one inside a single
     * player game), else what the server sent (a client in multiplayer). Both are the same data.
     */
    public static @Nullable Info info(Item item) {
        // A client that left a single player world still holds that server's tables: only a running server's count.
        if (ServerLifecycleHooks.getCurrentServer() != null) {
            ResourceLocation id = Drugs.idOf(item);
            Drug drug = id == null ? null : Drugs.get(id);
            if (drug != null) return Info.of(drug);
        }
        return client.get(BuiltInRegistries.ITEM.getKey(item));
    }

    /** Forgets what the last server sent (leaving a world). */
    public static void clearClient() {
        client = Map.of();
    }
}
