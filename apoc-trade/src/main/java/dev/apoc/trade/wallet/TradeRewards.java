package dev.apoc.trade.wallet;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Reward;
import dev.apoc.trade.ApocTrade;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * The reward types apoc-trade adds to the lib's. Data that uses one from another mod (a raid settlement, a quest) carries
 * {@code "neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_trade"}]}, so it is left out cleanly when
 * apoc-trade is not installed.
 */
public final class TradeRewards {
    private static final Logger LOG = LogUtils.getLogger();
    private static final DeferredRegister<MapCodec<? extends Reward>> REWARDS = DeferredRegister.create(ApocRegistries.REWARD_TYPE, ApocTrade.MODID);
    static final ResourceLocation DEFAULT_REASON = ApocTrade.id("reward");

    static {
        REWARDS.register("money", () -> Money.CODEC);
        REWARDS.register("chance", () -> Chance.CODEC);
    }

    private TradeRewards() {}

    public static void register(IEventBus modBus) {
        REWARDS.register(modBus);
    }

    /**
     * {@code apoc_trade:money}: money into the player's account, wherever they stand.
     * {@code {"type": "apoc_trade:money", "amount": 100, "reason": "apoc_raid:bounty"}}; the reason (what the player is
     * told it was for) defaults to {@code apoc_trade:reward}.
     */
    public record Money(long amount, ResourceLocation reason) implements Reward {
        public static final MapCodec<Money> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.LONG.validate(v -> v > 0 ? DataResult.success(v) : DataResult.error(() -> "amount must be positive: " + v))
                        .fieldOf("amount").forGetter(Money::amount),
                ResourceLocation.CODEC.optionalFieldOf("reason", DEFAULT_REASON).forGetter(Money::reason)
        ).apply(i, Money::new));

        @Override
        public MapCodec<Money> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            if (!TradeWallet.change(player.server, player.getUUID(), amount, reason)) {
                LOG.warn("Could not pay {} into the account of {}: it would overflow", amount, player.getGameProfile().getName());
            }
        }
    }

    /**
     * {@code apoc_trade:chance}: maybe another reward.
     * {@code {"type": "apoc_trade:chance", "chance": 0.1, "reward": {"type": "apoc_trade:unlock", "pieces": 1}}}.
     */
    public record Chance(double chance, Reward reward) implements Reward {
        public static final MapCodec<Chance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 1).fieldOf("chance").forGetter(Chance::chance),
                Reward.CODEC.fieldOf("reward").forGetter(Chance::reward)
        ).apply(i, Chance::new));

        @Override
        public MapCodec<Chance> codec() {
            return CODEC;
        }

        @Override
        public void grant(ServerPlayer player) {
            if (player.getRandom().nextDouble() < chance) reward.grant(player);
        }
    }
}
