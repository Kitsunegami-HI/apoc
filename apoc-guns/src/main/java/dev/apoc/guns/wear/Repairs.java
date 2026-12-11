package dev.apoc.guns.wear;

import com.mojang.serialization.Codec;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.GunWear;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Guns repaired by their owners: with what they hold, on the gun, in any inventory. What gives one back how much is data,
 * {@code data/<namespace>/apoc_guns/repair/<name>.json}: {@code {"minecraft:flint": 0.15}}. Clients are sent it.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Repairs {
    private static volatile Map<ResourceLocation, Double> now = Map.of();

    static final CodecJsonLoader<Map<ResourceLocation, Double>> LOADER = new CodecJsonLoader<>("apoc_guns/repair", Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 1))) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
            Map<ResourceLocation, Double> all = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> entry.getValue().forEach(all::putIfAbsent));
            now = Map.copyOf(all);
        }
    };

    private Repairs() {}

    /** How much of it {@code with} gives a gun back; 0 if that is nothing to repair one with. */
    public static double gives(ItemStack with) {
        return with.isEmpty() ? 0 : now.getOrDefault(BuiltInRegistries.ITEM.getKey(with.getItem()), 0.0);
    }

    /** How much {@code player}'s own repairs take off what a gun can have again, as a share of what they give it back. */
    public static double loss(Player player) {
        return GunsConfig.ownLoss(); // where a player's skill is to come in
    }

    @SubscribeEvent
    static void stacked(ItemStackedOnOtherEvent event) {
        Slot slot = event.getSlot();
        ItemStack with = event.getCarriedSlotAccess().get();
        Player player = event.getPlayer();
        double gives = gives(with);
        if (gives <= 0 || !slot.allowModification(player)) return;
        // Not before: some slots give out a copy each time they are asked, and keep the last as they are told of a change.
        if (GunWear.get().repair(slot.getItem(), gives, loss(player)) <= 0) return;
        slot.setChanged();
        if (!player.hasInfiniteMaterials()) with.shrink(1);
        player.playSound(SoundEvents.SMITHING_TABLE_USE, 0.6F, 1.3F);
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Payload payload = new Payload(now);
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        });
    }

    public record Payload(Map<ResourceLocation, Double> gives) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("repair"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE), payload -> new HashMap<>(payload.gives()),
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void received(Payload payload) {
            now = Map.copyOf(payload.gives);
        }
    }
}
