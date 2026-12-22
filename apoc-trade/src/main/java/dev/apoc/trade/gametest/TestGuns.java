package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunWear;
import dev.apoc.trade.ApocTrade;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** Guns that wear, for the GameTests and the scenes, standing in for apoc-guns: whatever {@link #worn} has made one. */
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestGuns implements GunWear {
    private static final String LEFT = "gametest_left", MOST = "gametest_most";

    private TestGuns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // Beside apoc-companion (its pictures of the integrated screen) that has its own.
        if (!ModList.get().isLoaded("apoc_guns") && !ModList.get().isLoaded("apoc_companion")) ApocServices.provide(GunWear.KEY, new TestGuns(), ApocTrade.MODID);
    }

    /** A gun the value table says is worth 300, worn as {@link #worn} has it. */
    static ItemStack rifle(double left, double most) {
        ItemStack gun = new ItemStack(Items.STRUCTURE_VOID);
        CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putString("GunId", "gametest:rifle"));
        return worn(gun, left, most);
    }

    /** Makes {@code stack} a gun that has {@code left} of what a new one has, and can have {@code most}. */
    public static ItemStack worn(ItemStack stack, double left, double most) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putDouble(LEFT, left);
            tag.putDouble(MOST, most);
        });
        return stack;
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    @Override
    public boolean wears(ItemStack stack) {
        return data(stack).contains(LEFT);
    }

    @Override
    public double left(ItemStack stack) {
        return wears(stack) ? data(stack).getDouble(LEFT) : 1;
    }

    @Override
    public double most(ItemStack stack) {
        return wears(stack) ? data(stack).getDouble(MOST) : 1;
    }

    @Override
    public double repair(ItemStack stack, double amount, double loss) {
        double back = Math.min(amount, (most(stack) - left(stack)) / (1 + loss));
        if (back <= 0) return 0;
        worn(stack, left(stack) + back, most(stack) - loss * back);
        return back;
    }

    @Override
    public void wearTo(ItemStack stack, double left) {
        if (left < left(stack)) worn(stack, left, most(stack));
    }
}
