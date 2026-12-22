package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

/**
 * apoc-gear's rig and backpack as trade's GameTests and screen scenes need them (lib {@code GearQuery.carrierSlot}),
 * provided when apoc-gear is not there: one given them with {@link #carrying} wears a rig and a backpack of so many
 * slots, which take anything but what holds things, as apoc-gear's; nothing else is worn but the glasses {@link #glasses}
 * gives. By the wearer's id, so on a
 * single-player client the screen sees what the server's menus do. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestGear implements GearQuery {
    private static final Map<UUID, ItemStackHandler> RIGS = new ConcurrentHashMap<>(), BACKPACKS = new ConcurrentHashMap<>();

    private static final Map<UUID, ItemStack> GLASSES = new ConcurrentHashMap<>();

    private TestGear() {}

    /** Puts {@code glasses} on {@code wearer}'s eyes. */
    static void glasses(LivingEntity wearer, ItemStack glasses) {
        GLASSES.put(wearer.getUUID(), glasses);
    }

    /** Not beside apoc-mobs either, whose GameTests stand in for apoc-gear themselves. */
    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_gear") && !ModList.get().isLoaded("apoc_mobs")) {
            ApocServices.provide(GearQuery.KEY, new TestGear(), ApocTrade.MODID);
        }
    }

    /** Puts a rig of {@code rig} slots and a backpack of {@code backpack} on {@code wearer}, empty; 0 for none. */
    public static void carrying(LivingEntity wearer, int rig, int backpack) {
        RIGS.remove(wearer.getUUID());
        BACKPACKS.remove(wearer.getUUID());
        if (rig > 0) RIGS.put(wearer.getUUID(), new Inside(rig));
        if (backpack > 0) BACKPACKS.put(wearer.getUUID(), new Inside(backpack));
    }

    /** What is in {@code wearer}'s rig ({@link #RIG}) or backpack, given with {@link #carrying}; null for none. */
    public static @Nullable ItemStackHandler inside(LivingEntity wearer, int carrier) {
        return (carrier == RIG ? RIGS : BACKPACKS).get(wearer.getUUID());
    }

    @Override
    public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
        ItemStackHandler inside = inside(wearer, carrier);
        if (inside == null || cell >= inside.getSlots()) return ABSENT.carrierSlot(wearer, carrier, cell, x, y);
        return new SlotItemHandler(inside, cell, x, y);
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        ItemStackHandler rig = inside(wearer, RIG), backpack = inside(wearer, BACKPACK);
        return new CombinedInvWrapper(rig != null ? rig : new ItemStackHandler(0), backpack != null ? backpack : new ItemStackHandler(0));
    }

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        List<ItemStack> worn = new java.util.ArrayList<>(ABSENT.worn(wearer));
        worn.set(EYES, GLASSES.getOrDefault(wearer.getUUID(), ItemStack.EMPTY));
        return worn;
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        return ABSENT.takeOff(wearer);
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
        return stack;
    }

    /** A rig's or a backpack's inside: nothing that holds things goes in. */
    private static final class Inside extends ItemStackHandler {
        Inside(int slots) {
            super(slots);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.canFitInsideContainerItems() && stack.getCapability(Capabilities.ItemHandler.ITEM) == null;
        }
    }
}
