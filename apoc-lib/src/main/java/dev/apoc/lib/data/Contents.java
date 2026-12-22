package dev.apoc.lib.data;

import dev.apoc.lib.tag.ApocTags;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * What an item has other items in it by: the game's container (a shulker box, apoc-gear's rigs and backpacks), a bundle's
 * contents, and any component in {@link ApocTags.Components#HOLDS_ITEMS} whose value is an {@link ItemContainerContents}
 * (a mod's own box). For whoever has to know that there is something in it: not to buy it as if it were empty, to look for
 * what is packed away. Only what lies in it itself, not what is in that. Lib 1.44.0.
 */
public final class Contents {
    private Contents() {}

    /** The items in {@code stack}, copies; none for one that holds nothing. */
    public static Stream<ItemStack> of(ItemStack stack) {
        return stack.getComponents().stream().flatMap(Contents::in);
    }

    /** Whether there is anything in {@code stack}. */
    public static boolean any(ItemStack stack) {
        return of(stack).findAny().isPresent();
    }

    /** Empties {@code stack}, as it is. */
    public static void clear(ItemStack stack) {
        for (TypedDataComponent<?> c : stack.getComponents().stream().filter(c -> in(c).findAny().isPresent()).toList()) stack.remove(c.type());
    }

    private static Stream<ItemStack> in(TypedDataComponent<?> component) {
        DataComponentType<?> type = component.type();
        if (component.value() instanceof BundleContents bundle) return type == DataComponents.BUNDLE_CONTENTS ? StreamSupport.stream(bundle.itemsCopy().spliterator(), false) : Stream.empty();
        if (!(component.value() instanceof ItemContainerContents items)) return Stream.empty();
        return type == DataComponents.CONTAINER || BuiltInRegistries.DATA_COMPONENT_TYPE.wrapAsHolder(type).is(ApocTags.Components.HOLDS_ITEMS) ? items.nonEmptyStream() : Stream.empty();
    }
}
