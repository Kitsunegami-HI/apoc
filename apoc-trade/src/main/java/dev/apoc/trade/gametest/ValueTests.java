package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.command.ValueCommands;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.value.Recipes;
import dev.apoc.trade.value.Values;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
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

    /** A gun that wears: by how much it has left of what a new one has, whatever it can be repaired to; to a recycler too. */
    @GameTest(template = EMPTY)
    public static void wornGunsAreWorthLess(GameTestHelper h) {
        worth(h, TestGuns.rifle(1, 1), 300);
        worth(h, TestGuns.rifle(0.5, 0.8), 150);
        worth(h, TestGuns.rifle(0, 0.8), 0);
        double scrap = RecyclerProfile.LOADER.get(RecyclerProfile.DEFAULT).orElseThrow().unitPrice(TestGuns.rifle(0.5, 0.8));
        h.assertTrue(Math.abs(scrap - 30) < 1e-6, "a fifth of half of 300 is 30, not " + scrap);
        h.succeed();
    }

    /** One item that is many things: by what it holds, among whatever else it does. */
    @GameTest(template = EMPTY)
    public static void specialOnesAreToldApart(GameTestHelper h) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("GunCurrentAmmoCount", 30);
        ItemStack gun = new ItemStack(Items.STRUCTURE_VOID);
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 2);
        tag.putString("GunId", "gametest:rifle");
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 300);
        h.succeed();
    }

    /**
     * Of two special values that both fit, the one that checks more of the thing comes first, whichever file it is in (a
     * calibre's special round before the calibre; here, a gleaming rifle, in a file after the rifle's).
     */
    @GameTest(template = EMPTY)
    public static void theMoreParticularValueComesFirst(GameTestHelper h) {
        CompoundTag tag = new CompoundTag();
        tag.putString("GunId", "gametest:rifle");
        ItemStack rifle = new ItemStack(Items.STRUCTURE_VOID);
        rifle.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, rifle, 300);
        rifle.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        worth(h, rifle, 450);
        rifle.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
        worth(h, rifle, 300);
        h.succeed();
    }

    /** What is made is worth what goes in and the work: from the crafting grid, the furnace, the smithing table, through several of them. */
    @GameTest(template = EMPTY)
    public static void madeThingsAreWorthWhatGoesIn(GameTestHelper h) {
        worth(h, new ItemStack(Items.BREAD), 3 * 0.4 * 1.05);
        worth(h, new ItemStack(Items.IRON_BLOCK), 9 * 4 * 1.05);
        worth(h, new ItemStack(Items.OAK_PLANKS), 1.25 * 1.05 / 4);
        double stick = 2 * 1.25 * 1.05 / 4 * 1.05 / 4;
        worth(h, new ItemStack(Items.DIAMOND_SWORD), (25 * 2 + stick) * 1.05);
        worth(h, new ItemStack(Items.GLASS), 0.05 + 0.1);
        double ingot = (40 * 4 + 6 * 4) * 1.05;
        worth(h, new ItemStack(Items.NETHERITE_SWORD), (60 + (25 * 2 + stick) * 1.05 + ingot) * 1.05);
        // The milk's buckets come back.
        double sugar = 0.3 * 1.05, bucket = 3 * 4 * 1.05;
        worth(h, new ItemStack(Items.CAKE), (3 * (13 - bucket) + 2 * sugar + 0.3 + 3 * 0.4) * 1.05);
        // Trimming armour does not make any.
        h.assertTrue(Recipes.all(h.getLevel().getServer()).stream().noneMatch(m -> m.id().getPath().endsWith("_trim")), "a trim makes armour");
        h.assertFalse(Values.price(new ItemStack(Items.IRON_INGOT)).worked(), "iron is worked out, though the data says");
        h.assertTrue(Values.price(new ItemStack(Items.BREAD)).how().equals("minecraft:bread"), "bread is made by " + Values.price(new ItemStack(Items.BREAD)).how());
        h.succeed();
    }

    /** A potion, of the bottle and what went into it; thrown, or on an arrow. */
    @GameTest(template = EMPTY)
    public static void potionsAreWorthWhatGoesIn(GameTestHelper h) {
        double bottle = 0.15 * 1.05, stage = 0.2 / 3, awkward = bottle + 1 / 3.0 + stage, regeneration = awkward + 15 / 3.0 + stage;
        worth(h, PotionContents.createItemStack(Items.POTION, Potions.WATER), bottle);
        worth(h, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), awkward);
        worth(h, PotionContents.createItemStack(Items.POTION, Potions.REGENERATION), regeneration);
        worth(h, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.REGENERATION), regeneration + 3 / 3.0 + stage);
        double arrow = Values.price(new ItemStack(Items.ARROW)).value();
        worth(h, PotionContents.createItemStack(Items.TIPPED_ARROW, Potions.REGENERATION),
                (arrow + (regeneration + 3 / 3.0 + stage + 12 / 3.0 + stage) / 8) * 1.05);
        h.succeed();
    }

    /** One item that is many things, made by recipes of their own: told apart by their ids, whatever else they hold. */
    @GameTest(template = EMPTY)
    public static void madeSpecialOnesAreToldApart(GameTestHelper h) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Rounds", 5);
        tag.putString("GunId", "gametest:carbine");
        ItemStack gun = new ItemStack(Items.DEBUG_STICK);
        worth(h, gun, 0);
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 2 * 4 * 1.05);
        tag.putString("GunId", "gametest:musket");
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        worth(h, gun, 0);
        h.succeed();
    }

    /** The table an operator writes out has everything in it, whether set, worked out or neither. */
    @GameTest(template = EMPTY)
    public static void theTableHasEverything(GameTestHelper h) {
        List<String> rows = ValueCommands.rows(h.getLevel().getServer());
        for (String row : new String[] {"minecraft:iron_ingot,Iron Ingot,4,set,", "minecraft:bread,Bread,1.26,worked out,minecraft:bread", "minecraft:bedrock,Bedrock,,none,"}) {
            h.assertTrue(rows.contains(row), "no " + row);
        }
        h.assertTrue(rows.stream().anyMatch(r -> r.startsWith("minecraft:potion minecraft:healing,")), "no potion of healing");
        h.assertTrue(rows.stream().anyMatch(r -> r.contains("gametest:rifle") && r.contains(",300,set,")), "no rifle");
        h.assertTrue(rows.stream().anyMatch(r -> r.contains("gametest:carbine") && r.contains(",8.4,worked out,")), "no carbine");
        h.assertTrue(rows.size() > BuiltInRegistries.ITEM.size(), "only " + rows.size());
        h.succeed();
    }
}
