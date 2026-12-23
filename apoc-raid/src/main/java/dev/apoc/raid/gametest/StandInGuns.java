package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.GunLoot;
import dev.apoc.raid.loot.LootByValue;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * A gun mod as raid's GameTests need one when there is none: a {@link #rifle} fires iron nuggets out of magazines (paper)
 * of five, a {@link #pistol} the same ones out of magazines of its own (books), a {@link #shotgun} gold ones, loose; an iron nugget may be armour piercing (apoc-guns' {@link GunRounds}, when
 * that is not there), a gold one a slug.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInGuns implements GunLoot {
    static final int HOLDS = 5;
    private static final String GUN = "apoc_raid_gametest_gun", ROUND = "apoc_raid_gametest_round";

    private StandInGuns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        LootByValue.guns(new StandInGuns());
        // apoc-mobs has its own.
        if (ModList.get().isLoaded("apoc_guns") || ModList.get().isLoaded("apoc_mobs")) return;
        ApocServices.provide(GunRounds.KEY, new GunRounds() {
            @Override
            public void fill(ItemStack gun, ResourceLocation round) {}

            @Override
            public void mark(ItemStack ammo, ResourceLocation round) {
                if (ammo.is(Items.IRON_NUGGET) && round.getPath().equals("armor_piercing") || ammo.is(Items.GOLD_NUGGET) && round.getPath().equals("slug")) {
                    tag(ammo, ROUND, round.toString());
                }
            }
        }, ApocRaid.MODID);
    }

    static ItemStack rifle() {
        return tag(new ItemStack(Items.STICK), GUN, "rifle");
    }

    static ItemStack pistol() {
        return tag(new ItemStack(Items.BONE), GUN, "pistol");
    }

    static ItemStack shotgun() {
        return tag(new ItemStack(Items.BLAZE_ROD), GUN, "shotgun");
    }

    /** The special round {@code ammo}, or what is in the magazine {@code ammo}, is of; empty for ordinary ones. */
    static String special(ItemStack ammo) {
        return read(ammo, ROUND);
    }

    private static ItemStack tag(ItemStack stack, String key, String to) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(key, to);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static String read(ItemStack stack, String key) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getString(key);
    }

    @Override
    public boolean known(ItemStack stack) {
        return true;
    }

    @Override
    public void found(ItemStack stack, RandomSource random) {}

    @Override
    public ItemStack round(ItemStack gun) {
        Item round = switch (read(gun, GUN)) {
            case "rifle", "pistol" -> Items.IRON_NUGGET;
            case "shotgun" -> Items.GOLD_NUGGET;
            default -> Items.AIR;
        };
        return new ItemStack(round);
    }

    @Override
    public ItemStack magazine(ItemStack gun, ItemStack round) {
        String which = read(gun, GUN);
        if (!which.equals("rifle") && !which.equals("pistol")) return ItemStack.EMPTY;
        // Uncommon, it is guessed to be worth what five of something common are: what is in it.
        ItemStack magazine = tag(new ItemStack(which.equals("rifle") ? Items.PAPER : Items.BOOK), ROUND, special(round));
        magazine.set(DataComponents.RARITY, Rarity.UNCOMMON);
        magazine.set(DataComponents.MAX_STACK_SIZE, 1);
        return magazine;
    }

    @Override
    public int holds(ItemStack magazine) {
        return magazine.is(Items.PAPER) || magazine.is(Items.BOOK) ? HOLDS : 0;
    }
}
