package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.ApocTrade;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What things are worth: the odd ones here are {@code data/apoc_trade/apoc_trade/value/gametest/oddities.json}. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class ValueTests {
    private static final String EMPTY = "gametest/empty";

    private static void worth(GameTestHelper h, ItemStack stack, double value) {
        h.assertTrue(Math.abs(ItemValues.of(stack) - value) < 1e-6, stack + " should be worth " + value + ", not " + ItemValues.of(stack));
    }

    /** By the item, or a tag of it, times how many, by how worn; nothing for what is not known. */
    @GameTest(template = EMPTY)
    public static void thingsAreWorthWhatTheDataSays(GameTestHelper h) {
        worth(h, new ItemStack(Items.IRON_INGOT), 4);
        worth(h, new ItemStack(Items.IRON_INGOT, 5), 20);
        worth(h, new ItemStack(Items.OAK_LOG, 4), 5);
        worth(h, new ItemStack(Items.WHITE_BANNER), 7);
        worth(h, new ItemStack(Items.BLACK_BANNER), 8);
        worth(h, new ItemStack(Items.COMMAND_BLOCK), 0);
        worth(h, ItemStack.EMPTY, 0);
        ItemStack worn = new ItemStack(Items.CARROT_ON_A_STICK);
        worth(h, worn, 50);
        worn.setDamageValue(worn.getMaxDamage() / 5);
        worth(h, worn, 40);
        h.succeed();
    }

    /** One item that is many things: by what it holds, among whatever else it does. */
    @GameTest(template = EMPTY)
    public static void specialOnesAreToldApart(GameTestHelper h) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("GunCurrentAmmoCount", 30);
        ItemStack gun = new ItemStack(Items.BARRIER);
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 2);
        tag.putString("GunId", "gametest:rifle");
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 300);
        h.succeed();
    }
}
