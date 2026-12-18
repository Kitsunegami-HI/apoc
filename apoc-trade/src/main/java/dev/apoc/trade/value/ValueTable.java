package dev.apoc.trade.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

/**
 * What things are worth, as data packs say: {@code data/<namespace>/apoc_trade/value/<path>.json}.
 *
 * <pre>{@code
 * {
 *   "values": {
 *     "minecraft:iron_ingot": 4,
 *     "#minecraft:logs": 1.25
 *   },
 *   "special": [
 *     {"item": {"items": "tacz:modern_kinetic_gun", "predicates": {"minecraft:custom_data": {"GunId": "tacz:ak47"}}}, "value": 300}
 *   ]
 * }
 * }</pre>
 *
 * {@code values} is by item, or {@code #tag} of them; one that is in no mod installed is passed over. {@code special} is
 * for items that are many things in one: {@code item} is a vanilla item predicate, and has to name its {@code items}. A
 * special one comes before an item, an item before a tag; of several specials for an item, the one that checks more of
 * it first (more {@code components} and {@code predicates}: a calibre's armour-piercing round before the calibre), then
 * the first by the files' ids; of several plain ones, the first by the files' ids.
 */
public record ValueTable(Map<ExtraCodecs.TagOrElementLocation, Double> values, List<Special> special) {
    private static final Codec<Double> VALUE = Codec.doubleRange(0, 1e12);

    public record Special(ItemPredicate item, double value) {
        static final Codec<Special> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemPredicate.CODEC.validate(p -> p.items().isPresent() ? DataResult.success(p) : DataResult.error(() -> "a special value has to name its items"))
                        .fieldOf("item").forGetter(Special::item),
                VALUE.fieldOf("value").forGetter(Special::value)
        ).apply(i, Special::new));
    }

    public static final Codec<ValueTable> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(ExtraCodecs.TAG_OR_ELEMENT_ID, VALUE).optionalFieldOf("values", Map.of()).forGetter(ValueTable::values),
            Special.CODEC.listOf().optionalFieldOf("special", List.of()).forGetter(ValueTable::special)
    ).apply(i, ValueTable::new));

    public static final CodecJsonLoader<ValueTable> LOADER = new CodecJsonLoader<>("apoc_trade/value", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, ValueTable> entries) {
            Values.forget();
        }
    };
}
