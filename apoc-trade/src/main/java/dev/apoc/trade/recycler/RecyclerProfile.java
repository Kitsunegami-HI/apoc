package dev.apoc.trade.recycler;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.buyback.BuybackList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * What a recycler pays for scrap, per item: {@code data/<namespace>/apoc_trade/recycler/<path>.json}.
 *
 * <pre>{@code
 * {
 *   "default_price": 1,
 *   "prices": [
 *     {"ingredient": {"tag": "c:ingots"}, "price": 4},
 *     {"ingredient": {"item": "minecraft:dirt"}, "price": 0}
 *   ]
 * }
 * }</pre>
 *
 * The first entry of {@code prices} whose ingredient matches gives the price; {@code default_price} covers the rest.
 * Both are optional and default to 0, and a price of 0 means the recycler does not take the item. A damaged item is worth
 * its price times the share of durability left, rounded down. Items that hold other items (a filled shulker box or
 * bundle) are never taken, so nothing inside is lost by accident; nor is what a merchant buys ({@link BuybackList}).
 */
public record RecyclerProfile(long defaultPrice, List<Price> prices) {
    private static final Codec<Long> PRICE = Codec.LONG.validate(v -> v >= 0 ? DataResult.success(v)
            : DataResult.error(() -> "a price cannot be negative: " + v));

    public record Price(Ingredient ingredient, long price) {
        public static final Codec<Price> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Price::ingredient),
                PRICE.fieldOf("price").forGetter(Price::price)
        ).apply(i, Price::new));
    }

    public static final Codec<RecyclerProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            PRICE.optionalFieldOf("default_price", 0L).forGetter(RecyclerProfile::defaultPrice),
            Price.CODEC.listOf().optionalFieldOf("prices", List.of()).forGetter(RecyclerProfile::prices)
    ).apply(i, RecyclerProfile::new));

    /** The profile a recycler placed without naming one uses; apoc-trade ships it. */
    public static final ResourceLocation DEFAULT = ApocTrade.id("default");

    /** Every profile in the loaded data packs. */
    public static final CodecJsonLoader<RecyclerProfile> LOADER = new CodecJsonLoader<>("apoc_trade/recycler", CODEC) {};

    /** Why a recycler does not take an item. */
    public enum Refusal {
        /** It takes it. */
        NONE,
        /** There is nothing there. */
        EMPTY,
        /** It holds other items (a filled shulker box or bundle): empty it first. */
        HOLDS_ITEMS,
        /** It has no scrap value here. */
        NOT_TAKEN,
        /** It is too worn to be worth anything. */
        WORN_OUT,
        /** Some merchant buys it ({@link BuybackList}). */
        LISTED
    }

    /** What one of {@code stack}'s items fetches here, and if nothing, why. */
    public record Appraisal(long unit, Refusal refusal) {
        public boolean taken() {
            return refusal == Refusal.NONE;
        }
    }

    public Appraisal appraise(ItemStack stack) {
        if (stack.isEmpty()) return new Appraisal(0, Refusal.EMPTY);
        if (holdsItems(stack)) return new Appraisal(0, Refusal.HOLDS_ITEMS);
        if (BuybackList.lists(stack)) return new Appraisal(0, Refusal.LISTED);
        long full = listPrice(stack);
        if (full <= 0) return new Appraisal(0, Refusal.NOT_TAKEN);
        long unit = unitPrice(stack);
        return unit > 0 ? new Appraisal(unit, Refusal.NONE) : new Appraisal(0, Refusal.WORN_OUT);
    }

    private long listPrice(ItemStack stack) {
        for (Price p : prices) {
            if (p.ingredient().test(stack)) return p.price();
        }
        return defaultPrice;
    }

    /** What one of {@code stack}'s items fetches here; 0 if the recycler does not take it. */
    public long unitPrice(ItemStack stack) {
        if (stack.isEmpty() || holdsItems(stack) || BuybackList.lists(stack)) return 0;
        long price = defaultPrice;
        for (Price p : prices) {
            if (p.ingredient().test(stack)) {
                price = p.price();
                break;
            }
        }
        if (price <= 0) return 0;
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
            int max = stack.getMaxDamage();
            int left = Math.max(0, max - stack.getDamageValue());
            // price * left can overflow only for absurd prices; then the damage is simply not counted.
            try {
                price = Math.multiplyExact(price, left) / max;
            } catch (ArithmeticException overflow) {
                // keep the full price
            }
        }
        return price;
    }

    /** Whether it has other items in it (a filled shulker box or bundle). */
    public static boolean holdsItems(ItemStack stack) {
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null && container.nonEmptyStream().findAny().isPresent()) return true;
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return bundle != null && !bundle.isEmpty();
    }
}
