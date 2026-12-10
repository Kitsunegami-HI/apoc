package dev.apoc.trade.value;

import dev.apoc.lib.service.ItemValues;
import dev.apoc.trade.ApocTrade;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/** What things are worth, worked out of the {@link ValueTable}s the first time anyone asks after they load. */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Values implements ItemValues {
    private record Worked(Map<Item, Double> items, Map<Item, List<ValueTable.Special>> special) {}

    @Nullable
    private static volatile Worked worked;

    @Override
    public double value(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        double each = each(stack);
        if (stack.isDamageableItem()) each *= (stack.getMaxDamage() - stack.getDamageValue()) / (double) stack.getMaxDamage();
        return each * stack.getCount();
    }

    /** One of it, unworn. */
    private static double each(ItemStack stack) {
        Worked w = worked();
        for (ValueTable.Special s : w.special.getOrDefault(stack.getItem(), List.of())) if (s.item().test(stack)) return s.value();
        return w.items.getOrDefault(stack.getItem(), 0.0);
    }

    private static Worked worked() {
        Worked w = worked;
        if (w == null) worked = w = work();
        return w;
    }

    private static Worked work() {
        List<ValueTable> tables = ValueTable.LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
        Map<Item, Double> items = new HashMap<>();
        Map<Item, Double> tagged = new HashMap<>();
        Map<Item, List<ValueTable.Special>> special = new HashMap<>();
        for (ValueTable table : tables) {
            table.values().forEach((id, value) -> {
                if (!id.tag()) {
                    BuiltInRegistries.ITEM.getOptional(id.id()).ifPresent(item -> items.putIfAbsent(item, value));
                    return;
                }
                TagKey<Item> tag = TagKey.create(Registries.ITEM, id.id());
                // A tag the data packs no longer have still lists what was in it.
                for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) if (item.is(tag)) tagged.putIfAbsent(item.value(), value);
            });
            for (ValueTable.Special s : table.special()) {
                for (Holder<Item> item : s.item().items().orElseThrow()) special.computeIfAbsent(item.value(), i -> new ArrayList<>()).add(s);
            }
        }
        tagged.forEach(items::putIfAbsent);
        return new Worked(items, special);
    }

    /** The data is new: work it out anew. */
    static void forget() {
        worked = null;
    }

    @SubscribeEvent
    static void onTags(TagsUpdatedEvent event) {
        forget();
    }
}
