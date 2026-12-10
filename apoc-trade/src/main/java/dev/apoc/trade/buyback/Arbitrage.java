package dev.apoc.trade.buyback;

import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.wallet.TradeRewards;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Looks for money from nothing in the loaded data: something bought off the shelves, or made by recipe from what is,
 * that sells for more than it cost (to a buyback list on a good day, over a shelf, or to a recycler). What has to be
 * gathered is not counted, nor is what limits how often (daily caps, limits, full groups): a loop is a loop. It goes by
 * kinds of item, and does not see to special recipes (dyeing), fuel, or the bottles and buckets recipes give back.
 */
public final class Arbitrage {
    /** Rounds of working costs out through recipes: a longer chain of them than this is not followed. */
    private static final int ROUNDS = 30;

    /** A way to turn some things and money into others, or into money. */
    private record Way(String name, double money, List<Input> inputs, Map<Item, Integer> outputs, double pays) {}

    private record Input(Ingredient ingredient, int count) {}

    /** The least a thing costs, and how it comes. */
    private record Price(double cost, String how) {}

    private Arbitrage() {}

    /** The loops found, in words, among the shelves, lists and recyclers whose ids pass {@code which}. */
    public static List<String> find(MinecraftServer server, Predicate<ResourceLocation> which) {
        List<Way> ways = new ArrayList<>();
        Shelf.LOADER.entries().forEach((id, shelf) -> {
            if (!which.test(id)) return;
            for (int i = 0; i < shelf.offers().size(); i++) ways.add(offer(id + " " + shelf.key(i), shelf.offers().get(i)));
        });
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) recipe(server, holder, ways);

        Map<Item, Price> prices = new HashMap<>();
        for (int round = 0; round < ROUNDS; round++) {
            boolean cheaper = false;
            for (Way way : ways) {
                double cost = cost(way, prices);
                if (Double.isInfinite(cost)) continue;
                for (Map.Entry<Item, Integer> out : way.outputs().entrySet()) {
                    double each = cost / out.getValue();
                    Price known = prices.get(out.getKey());
                    if (known != null && known.cost() <= each + 1e-9) continue;
                    prices.put(out.getKey(), new Price(each, way.name()));
                    cheaper = true;
                }
            }
            if (!cheaper) break;
        }

        List<String> found = new ArrayList<>();
        for (Way way : ways) {
            double cost = cost(way, prices);
            if (way.pays() > cost + 1e-6) found.add("%s pays %.2f for what costs %.2f".formatted(way.name(), way.pays(), cost));
        }
        prices.forEach((item, price) -> best(item, which).forEach((where, pays) -> {
            if (pays > price.cost() + 1e-6) {
                found.add("%s costs %.2f (%s) and sells for %.2f (%s)".formatted(BuiltInRegistries.ITEM.getKey(item), price.cost(), price.how(), pays, where));
            }
        }));
        found.sort(null);
        return found;
    }

    private static double cost(Way way, Map<Item, Price> prices) {
        double sum = way.money();
        for (Input input : way.inputs()) {
            double least = Double.POSITIVE_INFINITY;
            for (ItemStack option : input.ingredient().getItems()) {
                Price p = prices.get(option.getItem());
                if (p != null) least = Math.min(least, p.cost());
            }
            sum += least * input.count();
        }
        return sum;
    }

    private static Way offer(String name, Shelf.Offer offer) {
        List<Input> inputs = new ArrayList<>();
        double money = 0;
        for (Cost cost : offer.price()) money += price(cost, inputs);
        Map<Item, Integer> outputs = new HashMap<>();
        for (ItemStack stack : offer.goods()) outputs.merge(stack.getItem(), stack.getCount(), Integer::sum);
        return new Way(name, money, inputs, outputs, pays(offer.reward()));
    }

    /** The money {@code cost} asks; the items go to {@code inputs}. */
    private static double price(Cost cost, List<Input> inputs) {
        if (cost instanceof Costs.Money money) return money.amount();
        if (cost instanceof Costs.Fallback fallback) return price(fallback.chosen(), inputs);
        if (cost instanceof Costs.Items items) inputs.add(new Input(items.ingredient(), items.count()));
        double sum = 0;
        if (cost instanceof Costs.AllOf all) for (Cost c : all.costs()) sum += price(c, inputs);
        return sum;
    }

    private static double pays(Reward reward) {
        if (reward instanceof TradeRewards.Money money) return money.amount();
        return reward instanceof Rewards.All all ? all.rewards().stream().mapToDouble(Arbitrage::pays).sum() : 0;
    }

    private static void recipe(MinecraftServer server, RecipeHolder<?> holder, List<Way> ways) {
        Recipe<?> recipe = holder.value();
        ItemStack result = recipe.getResultItem(server.registryAccess());
        if (recipe.isSpecial() || result.isEmpty()) return;
        List<Input> inputs = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) if (!ingredient.isEmpty()) inputs.add(new Input(ingredient, 1));
        if (!inputs.isEmpty()) ways.add(new Way("recipe " + holder.id(), 0, inputs, Map.of(result.getItem(), result.getCount()), 0));
    }

    /** Where {@code item} sells, and for how much. */
    private static Map<String, Double> best(Item item, Predicate<ResourceLocation> which) {
        ItemStack stack = new ItemStack(item);
        Map<String, Double> out = new HashMap<>();
        BuybackList.LOADER.entries().forEach((id, list) -> {
            if (!which.test(id)) return;
            for (BuybackList.Group group : list.groups().values()) {
                for (BuybackList.Entry e : group.items()) {
                    if (!e.ingredient().test(stack)) continue;
                    double pays = Buyback.mayBeUrgent(e) ? e.price() * TradeConfig.rules().market().urgentPrice() : e.price();
                    out.merge("list " + id, pays, Math::max);
                }
            }
        });
        RecyclerProfile.LOADER.entries().forEach((id, profile) -> {
            if (which.test(id)) out.put("recycler " + id, (double) profile.unitPrice(stack));
        });
        return out;
    }
}
