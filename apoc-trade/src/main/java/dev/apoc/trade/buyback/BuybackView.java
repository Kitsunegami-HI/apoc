package dev.apoc.trade.buyback;

import java.util.List;
import java.util.function.IntUnaryOperator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * What a merchant buys now, and for how much, as a player sees it: the same numbers give the same prices on both sides
 * ({@link #sale}).
 *
 * @param lowest the share of the price a full group still pays
 * @param slots  for each of the player's slots ({@code PlayerSlots}), what one of it fetches
 */
public record BuybackView(double lowest, List<Group> groups, List<Line> lines, List<Quote> slots) {
    /** How full a group is ({@code fill} of {@code full}). */
    public record Group(int fill, int full) {
        static final StreamCodec<RegistryFriendlyByteBuf, Group> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Group::fill, ByteBufCodecs.VAR_INT, Group::full, Group::new);
    }

    /** A thing on the list: {@code price} for one while its group is empty; 0 if that depends on which one. */
    public record Line(ItemStack icon, double price, int group, boolean urgent) {
        static final StreamCodec<RegistryFriendlyByteBuf, Line> STREAM_CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_STREAM_CODEC, Line::icon, ByteBufCodecs.DOUBLE, Line::price, ByteBufCodecs.VAR_INT, Line::group,
                ByteBufCodecs.BOOL, Line::urgent, Line::new);
    }

    /** What one of a slot's items fetches while the group is empty; {@link #NONE} if it is not bought. */
    public record Quote(double price, int group) {
        public static final Quote NONE = new Quote(0, -1);
        static final StreamCodec<RegistryFriendlyByteBuf, Quote> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Quote::price, ByteBufCodecs.INT, Quote::group, Quote::new);

        public boolean bought() {
            return group >= 0;
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, BuybackView> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, BuybackView::lowest,
            Group.STREAM_CODEC.apply(ByteBufCodecs.list()), BuybackView::groups,
            Line.STREAM_CODEC.apply(ByteBufCodecs.list()), BuybackView::lines,
            Quote.STREAM_CODEC.apply(ByteBufCodecs.list()), BuybackView::slots,
            BuybackView::new);

    public boolean isFull(int group) {
        return groups.get(group).fill() >= groups.get(group).full();
    }

    /** What something of {@code price} fetches now. */
    public double now(double price, int group) {
        return price * share(group, groups.get(group).fill());
    }

    private double share(int group, double fill) {
        return 1 - (1 - lowest) * fill / groups.get(group).full();
    }

    /** What selling some slots comes to: the money, how many of each are taken, and the worth that goes into each group. */
    public record Sale(long money, int[] take, double[] worth) {}

    /** Sells the slots in order, one at a time, each bringing its group's price down, until the groups are full. */
    public Sale sale(List<Integer> picked, IntUnaryOperator count) {
        double money = 0;
        int[] take = new int[picked.size()];
        double[] worth = new double[groups.size()];
        for (int i = 0; i < take.length; i++) {
            Quote q = slots.get(picked.get(i));
            if (!q.bought()) continue;
            Group group = groups.get(q.group());
            while (take[i] < count.applyAsInt(picked.get(i)) && group.fill() + worth[q.group()] < group.full()) {
                money += q.price() * share(q.group(), group.fill() + worth[q.group()]);
                worth[q.group()] += q.price();
                take[i]++;
            }
        }
        // Whole money, but not a coin short for a sum that came out a hair under.
        return new Sale((long) Math.floor(money + 1e-6), take, worth);
    }
}
