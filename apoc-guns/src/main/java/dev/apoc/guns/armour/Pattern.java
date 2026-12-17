package dev.apoc.guns.armour;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.guns.ApocGuns;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * An armour piece's camouflage pattern: the component {@code apoc_guns:pattern}, a name such as {@code "desert"} or
 * {@code "snow"}. Without it, the plain woodland one. Which patterns a piece has is listed by the art
 * ({@code assets/apoc_guns/patterns/<item>.json}): another worn sheet ({@code textures/models/armor/<item>__<pattern>.png}),
 * icon and name for each.
 */
public final class Pattern {
    public static final Codec<String> CODEC = Codec.STRING.validate(s -> s.matches("[a-z0-9_]+")
            ? DataResult.success(s) : DataResult.error(() -> "not a pattern name: " + s));
    public static final StreamCodec<ByteBuf, String> STREAM_CODEC = ByteBufCodecs.STRING_UTF8;
    private static volatile Map<ResourceLocation, List<String>> known = Map.of();

    private Pattern() {}

    public static @Nullable String of(ItemStack stack) {
        return stack.get(ApocGuns.PATTERN.get());
    }

    public static ItemStack in(ItemStack stack, String pattern) {
        stack.set(ApocGuns.PATTERN.get(), pattern);
        return stack;
    }

    public static void setKnown(Map<ResourceLocation, List<String>> patterns) {
        known = Map.copyOf(patterns);
    }

    /** The item property {@code apoc_guns:pattern}: 0 plain (or unlisted), else 1-based index in its pattern list. */
    public static float index(ItemStack stack) {
        String pattern = of(stack);
        if (pattern == null) return 0;
        int i = known.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()), List.of()).indexOf(pattern);
        return i + 1;
    }

    /** {@code stack}'s pattern if its item lists it, else null (drawn plain). */
    public static @Nullable String listed(ItemStack stack) {
        return index(stack) > 0 ? of(stack) : null;
    }
}
