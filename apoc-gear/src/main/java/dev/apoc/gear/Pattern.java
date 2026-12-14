package dev.apoc.gear;

import com.mojang.serialization.Codec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import io.netty.buffer.ByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * A piece's pattern: the component {@code apoc_gear:pattern}, a name such as {@code "skull"}. Without it, the plain
 * one. Which patterns a piece has is the art's ({@code assets/apoc_gear/patterns/<item>.json}): another worn sheet
 * ({@code textures/models/gear/<item>__<pattern>.png}), icon and name for each. Nothing else about the piece changes, so
 * adding one is art and a line of lang, no code; loot tables and shelves give one with {@code set_components}.
 */
public final class Pattern {
    /** Lower case letters, digits and underscores. */
    public static final Codec<String> CODEC = Codec.STRING.validate(s -> s.matches("[a-z0-9_]+")
            ? com.mojang.serialization.DataResult.success(s) : com.mojang.serialization.DataResult.error(() -> "not a pattern name: " + s));
    public static final StreamCodec<ByteBuf, String> STREAM_CODEC = ByteBufCodecs.STRING_UTF8;

    private Pattern() {}

    public static @Nullable String of(ItemStack stack) {
        return stack.get(ApocGear.PATTERN.get());
    }

    /** {@code stack} in {@code pattern}. */
    public static ItemStack in(ItemStack stack, String pattern) {
        stack.set(ApocGear.PATTERN.get(), pattern);
        return stack;
    }
}
