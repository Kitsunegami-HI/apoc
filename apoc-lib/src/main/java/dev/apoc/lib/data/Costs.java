package dev.apoc.lib.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/** The cost types every apoc mod can count on. */
public final class Costs {
    private static final Codec<List<Cost>> LIST = Codec.lazyInitialized(() -> Cost.CODEC.listOf(1, Integer.MAX_VALUE));

    private Costs() {}

    /** {@code apoc:items}: a number of items matching an ingredient, from the main inventory and the off hand. */
    public record Items(Ingredient ingredient, int count) implements Cost {
        public static final MapCodec<Items> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(Items::ingredient),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Items::count)
        ).apply(i, Items::new));

        @Override
        public MapCodec<Items> codec() {
            return CODEC;
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            int have = 0;
            Inventory inv = player.getInventory();
            for (NonNullList<ItemStack> list : List.of(inv.items, inv.offhand)) {
                for (ItemStack s : list) {
                    if (ingredient.test(s)) have += s.getCount();
                    if (have >= count) return true;
                }
            }
            return false;
        }

        @Override
        public boolean pay(ServerPlayer player) {
            if (!canPay(player)) return false;
            int left = count;
            Inventory inv = player.getInventory();
            for (NonNullList<ItemStack> list : List.of(inv.items, inv.offhand)) {
                for (ItemStack s : list) {
                    if (left == 0) break;
                    if (!ingredient.test(s)) continue;
                    int take = Math.min(left, s.getCount());
                    s.shrink(take);
                    left -= take;
                }
            }
            inv.setChanged();
            return true;
        }

        @Override
        public Component describe() {
            ItemStack[] options = ingredient.getItems();
            Component name = options.length == 0 ? Component.literal("?") : options[0].getHoverName();
            return Component.translatable("apoc.cost.items", count, name);
        }
    }

    /** {@code apoc:experience_levels}: experience levels. */
    public record ExperienceLevels(int levels) implements Cost {
        public static final MapCodec<ExperienceLevels> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("levels").forGetter(ExperienceLevels::levels)
        ).apply(i, ExperienceLevels::new));

        @Override
        public MapCodec<ExperienceLevels> codec() {
            return CODEC;
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return player.experienceLevel >= levels;
        }

        @Override
        public boolean pay(ServerPlayer player) {
            if (!canPay(player)) return false;
            player.giveExperienceLevels(-levels);
            return true;
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc.cost.experience_levels", levels);
        }
    }

    /** {@code apoc:money}: money from the {@link Wallet}; not {@link #available()} without one. */
    public record Money(long amount) implements Cost {
        public static final MapCodec<Money> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.LONG.validate(v -> v > 0 ? com.mojang.serialization.DataResult.success(v)
                        : com.mojang.serialization.DataResult.error(() -> "amount must be positive: " + v)).fieldOf("amount").forGetter(Money::amount)
        ).apply(i, Money::new));

        @Override
        public MapCodec<Money> codec() {
            return CODEC;
        }

        @Override
        public boolean available() {
            return Wallet.present();
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return available() && Wallet.get().balance(player.getUUID()) >= amount;
        }

        @Override
        public boolean pay(ServerPlayer player) {
            return available() && Wallet.get().withdraw(player.getUUID(), amount, ApocLib.id("cost"));
        }

        @Override
        public Component describe() {
            return Component.translatable("apoc.cost.money", amount);
        }
    }

    /**
     * {@code apoc:all_of}: every one of several costs. All are checked before any is taken; a payment that still fails
     * part way (another mod's wallet refusing at the last moment) is logged by that mod, not undone here.
     */
    public record AllOf(List<Cost> costs) implements Cost {
        public static final MapCodec<AllOf> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                LIST.fieldOf("costs").forGetter(AllOf::costs)
        ).apply(i, AllOf::new));

        @Override
        public MapCodec<AllOf> codec() {
            return CODEC;
        }

        @Override
        public boolean available() {
            return costs.stream().allMatch(Cost::available);
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return costs.stream().allMatch(c -> c.canPay(player));
        }

        @Override
        public boolean pay(ServerPlayer player) {
            if (!canPay(player)) return false;
            boolean all = true;
            for (Cost c : costs) all &= c.pay(player);
            return all;
        }

        @Override
        public Component describe() {
            return join(costs, "apoc.cost.and");
        }
    }

    /** {@code apoc:any_of}: the player pays the first of several costs that is available and that they can pay. */
    public record AnyOf(List<Cost> costs) implements Cost {
        public static final MapCodec<AnyOf> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                LIST.fieldOf("costs").forGetter(AnyOf::costs)
        ).apply(i, AnyOf::new));

        @Override
        public MapCodec<AnyOf> codec() {
            return CODEC;
        }

        @Override
        public boolean available() {
            return costs.stream().anyMatch(Cost::available);
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return costs.stream().anyMatch(c -> c.available() && c.canPay(player));
        }

        @Override
        public boolean pay(ServerPlayer player) {
            for (Cost c : costs) {
                if (c.available() && c.canPay(player)) return c.pay(player);
            }
            return false;
        }

        @Override
        public Component describe() {
            return join(costs.stream().filter(Cost::available).toList(), "apoc.cost.or");
        }
    }

    /**
     * {@code apoc:fallback}: {@code primary} when it is available, otherwise {@code fallback}. A price in money that
     * becomes an item price when apoc-trade is not installed: {@code {"primary": money, "fallback": items}}.
     */
    public record Fallback(Cost primary, Cost fallback) implements Cost {
        public static final MapCodec<Fallback> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.lazyInitialized(() -> Cost.CODEC).fieldOf("primary").forGetter(Fallback::primary),
                Codec.lazyInitialized(() -> Cost.CODEC).fieldOf("fallback").forGetter(Fallback::fallback)
        ).apply(i, Fallback::new));

        public Cost chosen() {
            return primary.available() ? primary : fallback;
        }

        @Override
        public MapCodec<Fallback> codec() {
            return CODEC;
        }

        @Override
        public boolean available() {
            return chosen().available();
        }

        @Override
        public boolean canPay(ServerPlayer player) {
            return chosen().canPay(player);
        }

        @Override
        public boolean pay(ServerPlayer player) {
            return chosen().pay(player);
        }

        @Override
        public Component describe() {
            return chosen().describe();
        }
    }

    private static Component join(List<Cost> costs, String separatorKey) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < costs.size(); i++) {
            if (i > 0) out.append(Component.translatable(separatorKey));
            out.append(costs.get(i).describe());
        }
        return out;
    }
}
