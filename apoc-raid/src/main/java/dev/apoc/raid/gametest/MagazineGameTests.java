package dev.apoc.raid.gametest;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.compat.guns.MagazineLoot;
import dev.apoc.raid.loot.LootPool;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With apoc-guns installed, and Timeless and Classics Zero, which it needs ({@link GunModTests}): its magazines, found and made. */
@PrefixGameTestTemplate(false)
public final class MagazineGameTests {
    private MagazineGameTests() {}

    /** Every magazine there is may be found where a gun it fits may, loaded with anything from nothing to all it holds. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty")
    public static void magazinesAreFoundWhereTheirGunsAre(GameTestHelper h) {
        Map<String, Integer> all = all(h);
        Map<Set<?>, Set<String>> guns = new HashMap<>();
        for (LootPool pool : LootPool.LOADER.entries().values()) {
            for (LootPool.Entry entry : pool.items()) {
                IGun gun = IGun.getIGunOrNull(entry.item());
                if (gun != null) TimelessAPI.getCommonGunIndex(gun.getGunId(entry.item())).ifPresent(index -> guns.computeIfAbsent(Set.copyOf(pool.structures()), s -> new HashSet<>())
                        .add(index.getGunData().getAmmoId() + " " + index.getType()));
            }
        }
        Map<String, Set<String>> found = new HashMap<>();
        MagazineLoot loot = new MagazineLoot();
        RandomSource random = RandomSource.create(1);
        LootPool.LOADER.entries().forEach((id, pool) -> {
            for (LootPool.Entry entry : pool.items()) {
                if (!isMagazine(entry.item())) continue;
                String which = which(entry.item());
                int holds = all.getOrDefault(which, 0);
                h.assertTrue(MagazineLoot.rounds(entry.item()) == holds, id + " has " + MagazineLoot.rounds(entry.item()) + " rounds in the magazine " + which + ", which holds " + holds);
                h.assertTrue(guns.get(Set.copyOf(pool.structures())).contains(which.substring(0, which.lastIndexOf(' '))), id + " has the magazine " + which + ", and there is no gun for it");
                found.computeIfAbsent(pool.sort(), s -> new TreeSet<>()).add(which);
                Set<Integer> loads = new TreeSet<>();
                for (int i = 0; i < 1000; i++) {
                    ItemStack stack = entry.item().copy();
                    loot.found(stack, random);
                    h.assertTrue(which(stack).equals(which), "the magazine " + which + " has become " + which(stack));
                    loads.add(MagazineLoot.rounds(stack));
                }
                h.assertTrue(loads.contains(0) && loads.contains(1) && loads.contains(holds) && loads.stream().allMatch(n -> n >= 0 && n <= holds), "the magazine " + which + " has had " + loads + " rounds in it");
            }
        });
        for (String sort : List.of("ammo", "weapon")) h.assertTrue(all.keySet().equals(found.get(sort)), "of " + all.keySet() + ", as " + sort + " there are " + found.get(sort));
        h.succeed();
    }

    /** What goes into a magazine makes that one, and no other; and with apoc-trade it is worth what the pools say. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty")
    public static void everyMagazineIsMadeInItsOwnWay(GameTestHelper h) {
        Set<String> made = new TreeSet<>();
        for (RecipeHolder<CraftingRecipe> recipe : h.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!recipe.id().getNamespace().equals(ApocRaid.MODID) || !recipe.id().getPath().startsWith("magazine/")) continue;
            List<ItemStack> grid = new ArrayList<>();
            for (Ingredient in : recipe.value().getIngredients()) {
                h.assertTrue(in.getItems().length == 1, recipe.id() + " wants one of " + in.getItems().length + " things");
                grid.add(in.getItems()[0].copy());
            }
            while (grid.size() < 9) grid.add(ItemStack.EMPTY);
            CraftingInput input = CraftingInput.of(3, 3, grid);
            List<ResourceLocation> makes = h.getLevel().getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, h.getLevel()).stream().map(RecipeHolder::id).toList();
            h.assertTrue(makes.equals(List.of(recipe.id())), "what makes " + recipe.id() + " makes " + makes);
            ItemStack magazine = recipe.value().assemble(input, h.getLevel().registryAccess());
            h.assertTrue(isMagazine(magazine) && MagazineLoot.rounds(magazine) == 0, recipe.id() + " makes " + magazine.getComponents());
            h.assertTrue(made.add(which(magazine)), "there are two ways to make the magazine " + which(magazine));
        }
        h.assertTrue(made.equals(all(h).keySet()), "of " + all(h).keySet() + " there can be made " + made);
        if (ModList.get().isLoaded("apoc_trade")) {
            for (LootPool pool : LootPool.LOADER.entries().values()) {
                for (LootPool.Entry entry : pool.items()) {
                    if (isMagazine(entry.item())) h.assertTrue(Math.abs(ItemValues.of(entry.item()) - entry.worth().orElseThrow()) < 0.01,
                            "the magazine " + which(entry.item()) + " is worth " + ItemValues.of(entry.item()) + ", not " + entry.worth());
                }
            }
        }
        h.succeed();
    }

    /** Every magazine there is, and how many rounds it holds: apoc-guns' creative tab has them all, full. */
    private static Map<String, Integer> all(GameTestHelper h) {
        CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(ResourceLocation.fromNamespaceAndPath("apoc_guns", "rounds"));
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess()));
        Map<String, Integer> all = tab.getDisplayItems().stream().filter(MagazineGameTests::isMagazine)
                .collect(Collectors.toMap(MagazineGameTests::which, MagazineLoot::rounds));
        h.assertTrue(all.size() == 75, "there are " + all.size() + " magazines");
        return all;
    }

    private static boolean isMagazine(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(MagazineLoot.MAGAZINE);
    }

    /** Which magazine it is: calibre, kind and size. */
    private static String which(ItemStack magazine) {
        JsonObject which = json(magazine, BuiltInRegistries.DATA_COMPONENT_TYPE.get(MagazineLoot.MAGAZINE));
        return which.get("ammo").getAsString() + " " + which.get("kind").getAsString() + " " + (which.has("size") ? which.get("size").getAsString() : "standard");
    }

    private static <T> JsonObject json(ItemStack stack, DataComponentType<T> type) {
        return type.codecOrThrow().encodeStart(JsonOps.INSTANCE, stack.get(type)).getOrThrow().getAsJsonObject();
    }
}
