package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerPlayer;

/**
 * A test on a player at the moment it is asked (unlike {@code neoforge:conditions}, which are tested once, when data
 * loads): whether a shelf shows, a commission is offered, a research is open. Written as data,
 * {@code {"type": "apoc:advancement", ...}}.
 */
public interface Condition {
    Codec<Condition> CODEC = Codec.lazyInitialized(() -> ApocRegistries.CONDITION_TYPES.byNameCodec().dispatch(Condition::codec, c -> c));

    MapCodec<? extends Condition> codec();

    boolean test(ServerPlayer player);
}
