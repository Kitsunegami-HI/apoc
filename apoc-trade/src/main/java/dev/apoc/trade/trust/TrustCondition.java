package dev.apoc.trade.trust;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.trade.ApocTrade;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * {@code apoc_trade:trust}: the {@link Faction} trusts the player to the level or further.
 * {@code {"type": "apoc_trade:trust", "faction": "apoc_trade:clinic", "level": 2}}. Any mod's data may use it, with
 * {@code "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_trade"}]}.
 */
public record TrustCondition(ResourceLocation faction, int level) implements Condition {
    public static final MapCodec<TrustCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceLocation.CODEC.fieldOf("faction").forGetter(TrustCondition::faction),
            ExtraCodecs.POSITIVE_INT.fieldOf("level").forGetter(TrustCondition::level)
    ).apply(i, TrustCondition::new));

    private static final DeferredRegister<MapCodec<? extends Condition>> CONDITIONS =
            DeferredRegister.create(ApocRegistries.CONDITION_TYPE, ApocTrade.MODID);

    static {
        CONDITIONS.register("trust", () -> CODEC);
    }

    public static void register(IEventBus modBus) {
        CONDITIONS.register(modBus);
    }

    @Override
    public MapCodec<TrustCondition> codec() {
        return CODEC;
    }

    @Override
    public boolean test(ServerPlayer player) {
        return Trust.level(player, faction) >= level;
    }

    /** What to tell a player who does not meet {@code condition}, if it is of this type. */
    public static Optional<Component> wanting(Optional<Condition> condition) {
        return condition.map(c -> c instanceof TrustCondition trust ? trust.wanting() : null);
    }

    /** What to tell a player who does not meet it. */
    public Component wanting() {
        return Component.translatable("apoc_trade.trust.wanting", Trust.name(faction), level);
    }
}
