package dev.apoc.medical.drug;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.Tags;

/**
 * One item ({@code "minecraft:torch"}) or any item of a tag ({@code "#minecraft:wool"}), as drug data names what a drug is
 * and what a use of it needs. A tag's items are asked for when they matter, not when the data is read: tags come later.
 */
public record ItemKind(Either<TagKey<Item>, Item> what) {
    public static final Codec<ItemKind> CODEC = Codec.either(TagKey.hashedCodec(Registries.ITEM), BuiltInRegistries.ITEM.byNameCodec())
            .xmap(ItemKind::new, ItemKind::what);
    static final StreamCodec<RegistryFriendlyByteBuf, ItemKind> STREAM_CODEC = ByteBufCodecs.<RegistryFriendlyByteBuf, TagKey<Item>, Item>either(
            ResourceLocation.STREAM_CODEC.<TagKey<Item>>map(id -> TagKey.create(Registries.ITEM, id), TagKey::location).cast(),
            ByteBufCodecs.registry(Registries.ITEM)).map(ItemKind::new, ItemKind::what);

    public static ItemKind of(Item item) {
        return new ItemKind(Either.right(item));
    }

    public boolean is(Item item) {
        return what.map(tag -> item.builtInRegistryHolder().is(tag), item::equals);
    }

    public boolean is(ItemStack stack) {
        return !stack.isEmpty() && is(stack.getItem());
    }

    /** The one item it is; empty for a tag. */
    public Optional<Item> only() {
        return what.right();
    }

    /** Every item it is now. */
    public Stream<Item> items() {
        return what.map(tag -> StreamSupport.stream(BuiltInRegistries.ITEM.getTagOrEmpty(tag).spliterator(), false).map(Holder::value), Stream::of);
    }

    /** Whether one of its items is {@code such}. */
    public boolean any(Predicate<Item> such) {
        return items().anyMatch(such);
    }

    /** What the player is told it is: the item's name, or the tag's ({@code tag.item.<namespace>.<path>}). */
    public Component name() {
        return what.map(tag -> Component.translatable(Tags.getTagTranslationKey(tag)), Item::getDescription);
    }
}
