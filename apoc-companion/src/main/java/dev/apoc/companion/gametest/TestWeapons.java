package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.brain.Weapons;
import java.util.Locale;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * TaCZ's guns, as far as the squad brain asks what class of weapon one holds, for the GameTests (which run without
 * TaCZ): a crossbow marked with a class ({@link #of}) is a weapon of that class, and still shoots as a crossbow. Not in
 * the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestWeapons {
    private static final String MARK = "apoc_companion_test_weapon";

    private TestWeapons() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        Weapons.register(stack -> {
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            if (data == null || !data.contains(MARK)) return null;
            return WeaponClass.valueOf(data.copyTag().getString(MARK).toUpperCase(Locale.ROOT));
        });
    }

    /** A crossbow that the brain takes for a weapon of {@code kind}; nothing in hand for none. */
    public static ItemStack of(WeaponClass kind) {
        if (kind == WeaponClass.NONE) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(Items.CROSSBOW);
        CompoundTag tag = new CompoundTag();
        tag.putString(MARK, kind.key());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }
}
