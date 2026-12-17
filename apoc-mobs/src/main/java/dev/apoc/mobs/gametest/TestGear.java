package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.mobs.ApocMobs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/** apoc-gear's slots for the GameTests, standing in for apoc-gear ({@link GearQuery}): what each wears, in memory. */
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestGear implements GearQuery {
    private static final Map<LivingEntity, List<ItemStack>> WORN = Collections.synchronizedMap(new WeakHashMap<>());

    private TestGear() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_gear")) ApocServices.provide(GearQuery.KEY, new TestGear(), ApocMobs.MODID);
    }

    private static List<ItemStack> of(LivingEntity wearer) {
        return WORN.computeIfAbsent(wearer, w -> new ArrayList<>(Collections.nCopies(SLOTS, ItemStack.EMPTY)));
    }

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        return List.copyOf(of(wearer));
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        return new ItemStackHandler(0);
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        List<ItemStack> worn = of(wearer), off = List.copyOf(worn);
        Collections.fill(worn, ItemStack.EMPTY);
        return off;
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
        List<ItemStack> worn = of(wearer);
        if (!worn.get(slot).isEmpty()) return stack;
        worn.set(slot, stack.copy());
        return ItemStack.EMPTY;
    }
}
