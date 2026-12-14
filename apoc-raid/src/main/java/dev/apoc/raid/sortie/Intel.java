package dev.apoc.raid.sortie;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.Worn;
import dev.apoc.raid.secure.SecureBox;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Intel (design doc: core loop): items in {@code #apoc:intel}. Picked up during a sortie, intel is stamped with the
 * sortie's id ({@link #STAMP}); only intel stamped with the sortie a player extracts from is settled, through the
 * {@link Definition} the data packs give for it ({@code data/<namespace>/apoc_raid/intel/<name>.json}: which items, and
 * the lib {@link Reward} each one is worth). Settled intel with a definition is used up; intel without one stays, its
 * stamp cleared. Giving a sortie up voids the intel stamped with it, wherever it lies ({@link SortieLedger}): void
 * intel is never stamped or settled again. Only intel of a sortie that ended in death takes a new stamp.
 *
 * <p>Stamping happens as intel is picked up from the ground, and whenever the player closes a container (a loot
 * container, a corpse, any other): the intel they have ({@link #slots}) that may take their stamp ({@link #stampWith})
 * takes it then. Intel from a dead teammate's corpse so becomes the looter's.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Intel {
    /** On an intel stack: the sortie it was picked up in, and whether that sortie was given up. */
    public record Stamp(UUID sortie, boolean voided) {
        public static final Codec<Stamp> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("sortie").forGetter(Stamp::sortie),
                Codec.BOOL.optionalFieldOf("void", false).forGetter(Stamp::voided)
        ).apply(i, Stamp::new));
        public static final StreamCodec<ByteBuf, Stamp> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Stamp::sortie,
                ByteBufCodecs.BOOL, Stamp::voided,
                Stamp::new);
    }

    /** What some intel settles into. */
    public record Definition(HolderSet<Item> items, Reward reward) {
        public static final Codec<Definition> CODEC = RecordCodecBuilder.create(i -> i.group(
                RegistryCodecs.homogeneousList(Registries.ITEM).fieldOf("items").forGetter(Definition::items),
                Reward.CODEC.fieldOf("reward").forGetter(Definition::reward)
        ).apply(i, Definition::new));
    }

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);

    public static final Supplier<DataComponentType<Stamp>> STAMP = COMPONENTS.registerComponentType("intel",
            b -> b.persistent(Stamp.CODEC).networkSynchronized(Stamp.STREAM_CODEC));
    /** apoc-raid's own intel, neutral: field notes worth some experience unless a data pack says otherwise. */
    public static final DeferredItem<Item> FIELD_NOTES = ITEMS.registerSimpleItem("field_notes", new Item.Properties().rarity(Rarity.RARE));

    public static final CodecJsonLoader<Definition> DEFINITIONS = new CodecJsonLoader<>("apoc_raid/intel", Definition.CODEC) {};

    private Intel() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
    }

    public static boolean isIntel(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ApocTags.Items.INTEL);
    }

    public static Optional<Stamp> stamp(ItemStack stack) {
        return Optional.ofNullable(stack.get(STAMP.get()));
    }

    /** Whether {@code stack} is intel picked up in {@code sortie} and still good. */
    public static boolean stampedWith(ItemStack stack, UUID sortie) {
        Stamp stamp = stack.get(STAMP.get());
        return stamp != null && !stamp.voided() && stamp.sortie().equals(sortie) && isIntel(stack);
    }

    /**
     * Stamps {@code stack} with {@code sortie} if it is intel nobody else's sortie still holds: unstamped, or stamped
     * with a sortie that ended in death (decided item 27: stamped as it is picked up). Intel of an abandoned sortie is
     * void wherever it turns up, and is marked so here; intel of a sortie still out, or one that extracted, keeps its
     * stamp. Returns whether it was stamped.
     */
    public static boolean stampWith(MinecraftServer server, ItemStack stack, UUID sortie) {
        if (!isIntel(stack)) return false;
        Stamp stamp = stack.get(STAMP.get());
        if (stamp != null) {
            if (stamp.voided() || stamp.sortie().equals(sortie)) return false;
            Optional<SortieLedger.Ending> ending = SortieLedger.of(server).ending(stamp.sortie());
            if (ending.isEmpty() || ending.get() == SortieLedger.Ending.EXTRACTED) return false;
            if (ending.get() == SortieLedger.Ending.ABANDONED) {
                stack.set(STAMP.get(), new Stamp(stamp.sortie(), true));
                return false;
            }
        }
        stack.set(STAMP.get(), new Stamp(sortie, false));
        return true;
    }

    /**
     * Where the player's intel is stamped, settled and voided: their inventory, their secure box, and what their chest rig
     * and backpack hold (apoc-gear, lib 1.18.0).
     */
    static IItemHandlerModifiable slots(ServerPlayer player) {
        return new CombinedInvWrapper(new InvWrapper(player.getInventory()), SecureBox.of(player), Worn.query().carried(player));
    }

    /** Stamps all the intel in the player's inventory and secure box with their sortie, if they are on one. */
    public static void stampInventory(ServerPlayer player) {
        Sortie sortie = Sorties.current(player);
        if (sortie.active()) stampAll(player, sortie.id());
    }

    /** Stamps all the intel the player has (inventory, secure box, rig and backpack) with {@code sortie}, by {@link #stampWith}. */
    static void stampAll(ServerPlayer player, UUID sortie) {
        IItemHandlerModifiable slots = slots(player);
        for (int i = 0; i < slots.getSlots(); i++) stampWith(player.server, slots.getStackInSlot(i), sortie);
    }

    /** Voids the player's intel that was stamped with {@code sortie}; returns copies of what it voided. */
    static List<ItemStack> voidAll(ServerPlayer player, UUID sortie) {
        IItemHandlerModifiable slots = slots(player);
        List<ItemStack> voided = new ArrayList<>();
        for (int i = 0; i < slots.getSlots(); i++) {
            ItemStack stack = slots.getStackInSlot(i);
            if (!stampedWith(stack, sortie)) continue;
            stack.set(STAMP.get(), new Stamp(sortie, true));
            voided.add(stack.copy());
        }
        return voided;
    }

    /** The first definition (by file id) that covers {@code stack}. */
    public static Optional<Definition> definitionOf(ItemStack stack) {
        return DEFINITIONS.entries().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .filter(d -> stack.is(d.items()))
                .findFirst();
    }

    @SubscribeEvent
    static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        Sortie sortie = Sorties.current(player);
        if (sortie.active()) stampWith(player.server, event.getItemEntity().getItem(), sortie.id());
    }

    @SubscribeEvent
    static void onClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) stampInventory(player);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(DEFINITIONS);
    }
}
