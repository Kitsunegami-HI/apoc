package dev.apoc.guns.wear;

import com.mojang.serialization.Codec;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.guns.armour.Armours;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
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
 * Guns and armour repaired by their owners: with what they hold, on the piece, in any inventory. What gives one back how
 * much is data, for guns {@code data/<namespace>/apoc_guns/repair/<name>.json}: {@code {"minecraft:flint": 0.15}}, and for
 * armour that wears as guns do ({@link Armours#wears}) the same in {@code apoc_guns/armor_repair}. Clients are sent it.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Repairs {
    private static volatile Map<ResourceLocation, Double> now = Map.of(), armour = Map.of();

    static final CodecJsonLoader<Map<ResourceLocation, Double>> LOADER = new CodecJsonLoader<>("apoc_guns/repair", Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 1))) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
            now = merged(entries);
        }
    };
    static final CodecJsonLoader<Map<ResourceLocation, Double>> ARMOUR_LOADER = new CodecJsonLoader<>("apoc_guns/armor_repair", Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 1))) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
            armour = merged(entries);
        }
    };

    private static Map<ResourceLocation, Double> merged(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
        Map<ResourceLocation, Double> all = new HashMap<>();
        entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> entry.getValue().forEach(all::putIfAbsent));
        return Map.copyOf(all);
    }

    private Repairs() {}

    /** How much of it {@code with} gives a gun back; 0 if that is nothing to repair one with. */
    public static double gives(ItemStack with) {
        return with.isEmpty() ? 0 : now.getOrDefault(BuiltInRegistries.ITEM.getKey(with.getItem()), 0.0);
    }

    /** How much of it {@code with} gives back {@code piece}: a gun, or armour, each by its own data. */
    public static double gives(ItemStack with, ItemStack piece) {
        if (!Armours.wears(piece)) return gives(with);
        return with.isEmpty() ? 0 : armour.getOrDefault(BuiltInRegistries.ITEM.getKey(with.getItem()), 0.0);
    }

    /**
     * How much the own repairs of {@code by} (a player, or one not a player, lib 1.34.0) take off what a gun can have again,
     * as a share of what they give it back: the less, the better they are at it (lib 1.55.0 {@link Skills}).
     */
    public static double loss(LivingEntity by) {
        return GunsConfig.ownLoss() * Skills.get().times(by, Skills.REPAIRING, Skills.REPAIR_LOSS);
    }

    /** {@code by} gave a piece back {@code given} by a repair of their own: practice, a point for each hundredth of a new one. */
    public static void did(LivingEntity by, double given) {
        Skills.get().did(by, Skills.REPAIRING, given * 100);
    }

    @SubscribeEvent
    static void stacked(ItemStackedOnOtherEvent event) {
        Slot slot = event.getSlot();
        ItemStack with = event.getCarriedSlotAccess().get();
        Player player = event.getPlayer();
        double gives = gives(with, slot.getItem());
        if (gives <= 0 || !slot.allowModification(player)) return;
        // Not before: some slots give out a copy each time they are asked, and keep the last as they are told of a change.
        double given = GunWear.get().repair(slot.getItem(), gives, loss(player));
        if (given <= 0) return;
        did(player, given);
        slot.setChanged();
        if (!player.hasInfiniteMaterials()) with.shrink(1);
        player.playSound(SoundEvents.SMITHING_TABLE_USE, 0.6F, 1.3F);
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
        event.addListener(ARMOUR_LOADER);
    }

    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Payload payload = new Payload(now, armour);
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        });
    }

    public record Payload(Map<ResourceLocation, Double> gives, Map<ResourceLocation, Double> armour) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("repair"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE), payload -> new HashMap<>(payload.gives()),
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE), payload -> new HashMap<>(payload.armour()),
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void received(Payload payload) {
            now = Map.copyOf(payload.gives);
            Repairs.armour = Map.copyOf(payload.armour);
        }
    }
}
