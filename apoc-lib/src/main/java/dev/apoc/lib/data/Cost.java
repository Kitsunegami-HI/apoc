package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a player pays: a price at a shelf, a service, a research. Written as data, {@code {"type": "apoc:items", ...}}.
 * A price that should be money when apoc-trade is installed and items when it is not is an {@code apoc:fallback} of
 * the two.
 */
public interface Cost {
    Codec<Cost> CODEC = Codec.lazyInitialized(() -> ApocRegistries.COST_TYPES.byNameCodec().dispatch(Cost::codec, c -> c));

    MapCodec<? extends Cost> codec();

    /** Whether this cost can be paid at all here: money cannot without a wallet. */
    default boolean available() {
        return true;
    }

    boolean canPay(ServerPlayer player);

    /** Takes the cost if the player can pay all of it; false, and nothing taken, otherwise. */
    boolean pay(ServerPlayer player);

    /** The cost as a player reads it. */
    Component describe();
}
