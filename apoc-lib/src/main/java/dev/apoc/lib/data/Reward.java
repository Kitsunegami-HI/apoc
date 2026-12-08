package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerPlayer;

/**
 * Something a player is given: on extraction, for a commission, from research, by a quest. Written as data,
 * {@code {"type": "apoc:item", ...}}; mods add types to {@link ApocRegistries#REWARD_TYPES} (apoc-trade adds money
 * and unlocks).
 */
public interface Reward {
    Codec<Reward> CODEC = Codec.lazyInitialized(() -> ApocRegistries.REWARD_TYPES.byNameCodec().dispatch(Reward::codec, c -> c));

    MapCodec<? extends Reward> codec();

    void grant(ServerPlayer player);
}
