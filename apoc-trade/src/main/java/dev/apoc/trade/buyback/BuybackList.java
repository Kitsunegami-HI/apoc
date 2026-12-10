package dev.apoc.trade.buyback;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * What a merchant buys: {@code data/<namespace>/apoc_trade/buyback/<path>.json}, named by the merchant's
 * {@code buyback}.
 *
 * <pre>{@code
 * {
 *   "groups": {
 *     "metal": {
 *       "full": 600,
 *       "items": [
 *         {"ingredient": {"item": "minecraft:iron_ingot"}, "price": 4},
 *         {"ingredient": {"item": "minecraft:copper_ingot"}, "price": 1.25}
 *       ]
 *     }
 *   }
 * }
 * }</pre>
 *
 * {@code price} is for one, whole; the first entry that matches an item counts. The things of a group fill it together,
 * for everyone on the server: as it fills to {@code full} (in money's worth) its prices fall, and at that it takes no
 * more until it has emptied a little ({@link Market}). Recyclers take nothing that is on a list.
 */
public record BuybackList(Map<String, Group> groups) {
    public record Entry(Ingredient ingredient, double price) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Entry::ingredient),
                Codec.doubleRange(0, 1_000_000).fieldOf("price").forGetter(Entry::price)
        ).apply(i, Entry::new));
    }

    public record Group(int full, List<Entry> items) {
        static final Codec<Group> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("full").forGetter(Group::full),
                Entry.CODEC.listOf().fieldOf("items").forGetter(Group::items)
        ).apply(i, Group::new));
    }

    public static final Codec<BuybackList> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Group.CODEC).fieldOf("groups").forGetter(BuybackList::groups)
    ).apply(i, BuybackList::new));

    public static final CodecJsonLoader<BuybackList> LOADER = new CodecJsonLoader<>("apoc_trade/buyback", CODEC) {};

    /** Whether any list has {@code stack}, wherever it is bought. */
    public static boolean lists(ItemStack stack) {
        for (Map.Entry<ResourceLocation, BuybackList> list : LOADER.entries().entrySet()) {
            // The GameTests' lists are not to change what other tests' recyclers take.
            if (!list.getKey().getPath().startsWith("gametest/") && list.getValue().has(stack)) return true;
        }
        return false;
    }

    private boolean has(ItemStack stack) {
        for (Group group : groups.values()) for (Entry e : group.items()) if (e.ingredient().test(stack)) return true;
        return false;
    }
}
