package dev.apoc.gear.loadout;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.GearSync;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** What the inventory screen asks of the server: to open it (in vanilla's place), and to sort the backpack or the rig. */
public final class LoadoutPackets {
    private LoadoutPackets() {}

    public static void register(IEventBus modBus) {
        // Optional: a client with apoc-gear still joins a server without it, and has the vanilla inventory there.
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToServer(Open.TYPE, Open.STREAM_CODEC, (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) LoadoutMenu.open(player);
                })
                .playToServer(Sort.TYPE, Sort.STREAM_CODEC, (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) sort(player);
                })
                .playToServer(DumpCarrier.TYPE, DumpCarrier.STREAM_CODEC, (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) CarrierDump.dumpWorn(player, payload.kind());
                })
                .playToClient(GearSync.TYPE, GearSync.STREAM_CODEC, (payload, context) -> GearSync.received(payload, context.player())));
    }

    /** Open the inventory screen. */
    public enum Open implements CustomPacketPayload {
        INSTANCE;

        public static final Type<Open> TYPE = new Type<>(ApocGear.id("open_loadout"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    /** Sort the backpack (the inventory's open rows and the backpack's own), and the rig's slots on their own. */
    public enum Sort implements CustomPacketPayload {
        INSTANCE;

        public static final Type<Sort> TYPE = new Type<>(ApocGear.id("sort_loadout"));
        public static final StreamCodec<ByteBuf, Sort> STREAM_CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<Sort> type() {
            return TYPE;
        }
    }

    /** Unload the player's worn rig or backpack and dump its emptied shell plus contents into the open container. */
    public record DumpCarrier(Carrier.Kind kind) implements CustomPacketPayload {
        public static final Type<DumpCarrier> TYPE = new Type<>(ApocGear.id("dump_carrier"));
        public static final StreamCodec<ByteBuf, DumpCarrier> STREAM_CODEC =
                Carrier.Kind.STREAM_CODEC.map(DumpCarrier::new, DumpCarrier::kind);

        @Override
        public Type<DumpCarrier> type() {
            return TYPE;
        }
    }

    /** Sorts {@code player}'s backpack, and their rig on its own, if they have the inventory screen open. */
    public static void sort(ServerPlayer player) {
        if (!(player.containerMenu instanceof LoadoutMenu menu)) return;
        sort(menu, false);
        sort(menu, true);
    }

    /**
     * Gathers what is in the slots in use there, joins what stacks, and lays it out again from the first: by item, the
     * fuller stacks first, each in the first free slot that takes it; what the backpack's own slots refuse (a shulker box)
     * goes first, into the inventory's. What will not go back (nothing should not) is dropped.
     */
    static void sort(LoadoutMenu menu, boolean rig) {
        int from = rig ? LoadoutMenu.RIG : LoadoutMenu.MAIN, to = rig ? LoadoutMenu.SECURE : LoadoutMenu.RIG;
        List<Slot> slots = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = from; i < to; i++) {
            Slot slot = menu.getSlot(i);
            if (!slot.isActive()) continue;
            slots.add(slot);
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            slot.set(ItemStack.EMPTY);
            join(stacks, stack.copy());
        }
        stacks.sort(Comparator.<ItemStack, String>comparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                .thenComparing(s -> s.getHoverName().getString()).thenComparing(ItemStack::getCount, Comparator.reverseOrder()));
        List<ItemStack> first = new ArrayList<>(), then = new ArrayList<>();
        for (ItemStack stack : stacks) (CarrierInventory.holdsThings(stack) ? first : then).add(stack);
        first.addAll(then);
        for (ItemStack stack : first) {
            for (Slot slot : slots) {
                if (stack.isEmpty()) break;
                if (!slot.hasItem() && slot.mayPlace(stack)) slot.set(stack.split(slot.getMaxStackSize(stack)));
            }
            if (!stack.isEmpty()) menu.owner().drop(stack, false);
        }
        menu.broadcastChanges();
    }

    private static void join(List<ItemStack> stacks, ItemStack stack) {
        for (ItemStack in : stacks) {
            if (stack.isEmpty()) return;
            if (ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
                int moved = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                in.grow(moved);
                stack.shrink(moved);
            }
        }
        if (!stack.isEmpty()) stacks.add(stack);
    }
}
