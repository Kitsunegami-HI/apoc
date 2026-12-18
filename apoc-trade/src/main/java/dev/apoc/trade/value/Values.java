package dev.apoc.trade.value;

import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * What things are worth: what the {@link ValueTable}s say, and for the rest, what they are made of. A recipe's result is
 * worth what went in (the cheapest that would do), and a share more for the work, or for what is cooked or brewed, a
 * wage for the time; of several recipes, by the cheapest. Worked out the first time anyone asks after the data loads.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Values implements ItemValues {
    /** Rounds of working values out through recipes: a longer chain of them than this is not followed. */
    private static final int ROUNDS = 100;
    /** How long a brewing stand takes, in tens of seconds, and how many bottles it does at once. */
    private static final double BREWING = PotionBrewing.BREWING_TIME_SECONDS / 10.0, BOTTLES = 3;

    /**
     * What one of a thing is worth.
     *
     * @param how the recipe that makes it, in words; empty if the data says so itself
     */
    public record Price(double value, String how) {
        public static Price set(double value) {
            return new Price(value, "");
        }

        public boolean worked() {
            return !how.isEmpty();
        }
    }

    /** A thing made by recipe that other things share their item with: they are told apart by their custom data. */
    public record Variant(ItemStack example, CompoundTag data, Price price) {}

    private record Worked(Map<Item, Price> items, Map<Item, List<ValueTable.Special>> special, Map<Item, List<Variant>> variants,
                          Map<Holder<Potion>, Price> potions) {
        double of(Item item) {
            Price p = items.get(item);
            return p == null ? 0 : p.value();
        }
    }

    @Nullable
    private static volatile Worked worked;

    @Override
    public double value(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Price price = price(stack);
        if (price == null) return 0;
        return price.value() * left(stack) * stack.getCount();
    }

    /** How much of what {@code stack} would be worth unworn it is worth: as much as it has left of what a new one has. */
    public static double left(ItemStack stack) {
        GunWear guns = GunWear.get();
        if (guns.wears(stack)) return guns.left(stack);
        return stack.isDamageableItem() ? (stack.getMaxDamage() - stack.getDamageValue()) / (double) stack.getMaxDamage() : 1;
    }

    /** What one of {@code stack} is worth, unworn; null if nobody knows. */
    @Nullable
    public static Price price(ItemStack stack) {
        Worked w = worked();
        for (ValueTable.Special s : w.special.getOrDefault(stack.getItem(), List.of())) if (s.item().test(stack)) return Price.set(s.value());
        Price item = w.items.get(stack.getItem());
        if (item != null && !item.worked()) return item;
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        for (Variant v : w.variants.getOrDefault(stack.getItem(), List.of())) if (data.matchedBy(v.data())) return v.price();
        Price potion = stack.get(DataComponents.POTION_CONTENTS) instanceof PotionContents c && c.potion().isPresent() ? potion(w, stack.getItem(), c.potion().get()) : null;
        return potion != null ? potion : item;
    }

    /** What one of {@code stack} is worth, unworn; 0 if nobody knows. */
    public static double each(ItemStack stack) {
        Price price = price(stack);
        return price == null ? 0 : price.value();
    }

    @Nullable
    private static Price potion(Worked w, Item item, Holder<Potion> potion) {
        Price plain = w.potions.get(potion);
        if (plain == null || item == Items.POTION) return plain;
        double splash = plain.value() + (w.of(Items.GUNPOWDER) + BREWING * rules().wage()) / BOTTLES;
        double lingering = splash + (w.of(Items.DRAGON_BREATH) + BREWING * rules().wage()) / BOTTLES;
        if (item == Items.SPLASH_POTION) return new Price(splash, plain.how());
        if (item == Items.LINGERING_POTION) return new Price(lingering, plain.how());
        if (item == Items.TIPPED_ARROW) return new Price((w.of(Items.ARROW) + lingering / 8) * (1 + rules().step()), plain.how());
        return null;
    }

    /** What is told apart by its custom data: those made by recipe. */
    public static Map<Item, List<Variant>> variants() {
        return worked().variants;
    }

    /** The potions that have a value. */
    public static Set<Holder<Potion>> potions() {
        return worked().potions.keySet();
    }

    /** {@code value} as it reads: to a hundredth. */
    public static String text(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static TradeConfig.ValueRules rules() {
        return TradeConfig.rules().values();
    }

    private static Worked worked() {
        Worked w = worked;
        if (w == null) worked = w = work();
        return w;
    }

    private static Worked work() {
        Worked w = new Worked(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        read(w);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            make(w, server);
            brew(w, server.potionBrewing());
        }
        return w;
    }

    /** What the data says. */
    private static void read(Worked w) {
        Map<Item, Price> tagged = new HashMap<>();
        ValueTable.LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            e.getValue().values().forEach((id, value) -> {
                if (!id.tag()) {
                    BuiltInRegistries.ITEM.getOptional(id.id()).ifPresent(item -> w.items.putIfAbsent(item, Price.set(value)));
                    return;
                }
                TagKey<Item> tag = TagKey.create(Registries.ITEM, id.id());
                // A tag the data packs no longer have still lists what was in it.
                for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) if (item.is(tag)) tagged.putIfAbsent(item.value(), Price.set(value));
            });
            for (ValueTable.Special s : e.getValue().special()) {
                for (Holder<Item> item : s.item().items().orElseThrow()) w.special.computeIfAbsent(item.value(), i -> new ArrayList<>()).add(s);
            }
        });
        // Of an item's special values, the more particular first: a calibre's special round before the calibre.
        for (List<ValueTable.Special> specials : w.special.values()) specials.sort(Comparator.comparingInt(Values::checks).reversed());
        tagged.forEach(w.items::putIfAbsent);
    }

    /** How much of an item a special value checks: its components and its other predicates. The more, the more particular. */
    static int checks(ValueTable.Special special) {
        return special.item().components().asPatch().size() + special.item().subPredicates().size();
    }

    /** What recipes make of it. */
    private static void make(Worked w, MinecraftServer server) {
        Set<Item> set = new HashSet<>(w.items.keySet());
        List<Recipes.Making> makings = new ArrayList<>(), variants = new ArrayList<>();
        Set<Item> plain = new HashSet<>();
        for (Recipes.Making m : Recipes.all(server)) {
            if (m.result().has(DataComponents.CUSTOM_DATA)) {
                variants.add(m);
            } else if (!set.contains(m.result().getItem())) {
                makings.add(m);
                if (m.result().isComponentsPatchEmpty()) plain.add(m.result().getItem());
            }
        }
        // What some recipe makes with a difference (armour with a trim) is not what the item is worth, if another makes it plain.
        makings.removeIf(m -> !m.result().isComponentsPatchEmpty() && plain.contains(m.result().getItem()));

        boolean cheaper = true;
        for (int round = 0; cheaper && round < ROUNDS; round++) {
            cheaper = false;
            for (Recipes.Making m : makings) {
                double cost = cost(w, m);
                Price known = w.items.get(m.result().getItem());
                if (Double.isInfinite(cost) || known != null && known.value() <= cost + 1e-9) continue;
                w.items.put(m.result().getItem(), new Price(cost, m.id().toString()));
                cheaper = true;
            }
        }
        for (Recipes.Making m : variants) {
            double cost = cost(w, m);
            if (Double.isInfinite(cost)) continue;
            CompoundTag data = ids(m.result().get(DataComponents.CUSTOM_DATA).copyTag());
            List<Variant> known = w.variants.computeIfAbsent(m.result().getItem(), i -> new ArrayList<>());
            if (known.stream().anyMatch(v -> v.data().equals(data) && v.price().value() <= cost)) continue;
            known.removeIf(v -> v.data().equals(data));
            known.add(new Variant(m.result(), data, new Price(cost, m.id().toString())));
        }
    }

    /** What of {@code data} says which thing it is (a gun's id, not how many rounds are in it): the ids in it, or if there are none, all of it. */
    private static CompoundTag ids(CompoundTag data) {
        CompoundTag ids = data.copy();
        for (String key : data.getAllKeys()) if (!data.getString(key).contains(":")) ids.remove(key);
        return ids.isEmpty() ? data : ids;
    }

    /** What one of what {@code m} makes costs to make; infinite if what goes in has no value. */
    private static double cost(Worked w, Recipes.Making m) {
        double sum = 0;
        for (SizedIngredient input : m.inputs()) sum += cheapest(w, input.ingredient(), m.grid()) * input.count();
        sum = m.ticks() > 0 ? sum + m.ticks() / 200.0 * rules().wage() : sum * (1 + rules().step());
        return Math.max(0, sum) / m.result().getCount();
    }

    private static double cheapest(Worked w, Ingredient ingredient, boolean grid) {
        double least = Double.POSITIVE_INFINITY;
        for (ItemStack option : ingredient.getItems()) {
            Price p = w.items.get(option.getItem());
            if (p == null) continue;
            least = Math.min(least, p.value() - (grid ? w.of(option.getCraftingRemainingItem().getItem()) : 0));
        }
        return least;
    }

    /** What potions are worth, of the bottle of water and what goes into it. */
    private static void brew(Worked w, PotionBrewing brewing) {
        w.potions.put(Potions.WATER, new Price(w.of(Items.GLASS_BOTTLE), "minecraft:glass_bottle"));
        List<ItemStack> ingredients = w.items.keySet().stream().map(ItemStack::new).filter(brewing::isPotionIngredient).toList();
        boolean cheaper = true;
        for (int round = 0; cheaper && round < ROUNDS; round++) {
            cheaper = false;
            for (Map.Entry<Holder<Potion>, Price> from : List.copyOf(w.potions.entrySet())) {
                ItemStack bottle = PotionContents.createItemStack(Items.POTION, from.getKey());
                for (ItemStack ingredient : ingredients) {
                    Holder<Potion> to = brewing.mix(ingredient, bottle).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion().orElse(null);
                    if (to == null || to.equals(from.getKey())) continue;
                    double cost = from.getValue().value() + (w.of(ingredient.getItem()) + BREWING * rules().wage()) / BOTTLES;
                    Price known = w.potions.get(to);
                    if (known != null && known.value() <= cost + 1e-9) continue;
                    ResourceLocation id = BuiltInRegistries.ITEM.getKey(ingredient.getItem());
                    w.potions.put(to, new Price(cost, "brewing " + id));
                    cheaper = true;
                }
            }
        }
    }

    /** The data is new: work it out anew. */
    static void forget() {
        worked = null;
    }

    @SubscribeEvent
    static void onTags(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) forget();
    }

    /** Before the first chest is opened rather than then. */
    @SubscribeEvent
    static void onStart(ServerStartedEvent event) {
        worked();
    }
}
