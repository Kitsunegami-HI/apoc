package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * What a client needs to know of the drugs to use them: per item, how long using it takes, how it looks, its tier and
 * what it is used on (for the tooltip), and which parts it goes on, what a use takes and what it costs (the medical
 * screen). Sent on joining and on every reload ({@code OnDatapackSyncEvent}); everything else stays on the server.
 */
public final class DrugSync {
    /** One drug as the client sees it. */
    public record Info(int useTicks, Drug.Animation animation, Drug.Tier tier, Drug.Target target, PartRule rule, Extra extra) {
        static final StreamCodec<RegistryFriendlyByteBuf, Info> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Info::useTicks,
                ByteBufCodecs.idMapper(i -> Drug.Animation.values()[i], Drug.Animation::ordinal), Info::animation,
                ByteBufCodecs.idMapper(i -> Drug.Tier.values()[i], Drug.Tier::ordinal), Info::tier,
                ByteBufCodecs.idMapper(i -> Drug.Target.values()[i], Drug.Target::ordinal), Info::target,
                PartRule.STREAM_CODEC, Info::rule,
                Extra.STREAM_CODEC, Info::extra,
                Info::new);

        static Info of(Drug drug) {
            return new Info(drug.useTicks(), drug.animation(), drug.tier(), drug.target(), PartRule.of(drug), new Extra(drug.count(), drug.needs(), drug.note()));
        }

        /** Why {@code user} cannot use {@code stack} as this drug now, for want of something; null if they can. */
        public @Nullable Component lacks(Player user, ItemStack stack) {
            return Drug.lacks(user, stack, extra.count, extra.needs);
        }

        /** What the medical screen says of it: what it costs. */
        public Optional<Component> note() {
            return extra.note;
        }
    }

    /** What a use takes besides one of the item, and what is said of it ({@link Drug#count}, {@link Drug#needs}, {@link Drug#note}). */
    public record Extra(int count, Optional<ItemKind> needs, Optional<Component> note) {
        static final StreamCodec<RegistryFriendlyByteBuf, Extra> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Extra::count,
                ByteBufCodecs.optional(ItemKind.STREAM_CODEC), Extra::needs,
                ByteBufCodecs.optional(ComponentSerialization.TRUSTED_STREAM_CODEC), Extra::note,
                Extra::new);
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
        drugs.forEach((id, drug) -> drug.item().items().forEach(item -> {
            // An item named by one drug and in the tag of another is the first ({@link Drugs#idOf}).
            if (id.equals(Drugs.idOf(item))) out.put(BuiltInRegistries.ITEM.getKey(item), Info.of(drug));
        }));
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

    /** On the client: every item that is a drug. */
    public static java.util.List<Item> items() {
        return client.keySet().stream().map(BuiltInRegistries.ITEM::get).toList();
    }

    /** Forgets what the last server sent (leaving a world). */
    public static void clearClient() {
        client = Map.of();
    }
}
