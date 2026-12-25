package dev.apoc.trade.commission;

import dev.apoc.trade.place.Bearings;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A commission as a player sees it.
 *
 * @param kind    what sort it is, if not a plain one
 * @param giver   whose merchants take it
 * @param where   where the building it is for is, if it is for one
 * @param ready   whether all of it is done or can be handed in here and now
 * @param wanting why nothing can be handed in yet
 */
public record CommissionView(ResourceLocation id, Component title, Component giver, Optional<Component> kind, Optional<Component> text, Optional<Component> where,
                             List<Step> steps, boolean accepted, boolean ready, Optional<Component> wanting, List<ShelfView.RewardLine> rewards) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;

    /**
     * One of its goals.
     *
     * @param done  how much of {@code count} is done, what they could hand in here and now counted
     * @param now   whether it is to be done now, and not only after another
     * @param given whether it is settled: nothing of it is still on them, to be handed in
     */
    public record Step(Component text, int done, int count, boolean now, boolean given) {
        static final StreamCodec<RegistryFriendlyByteBuf, Step> STREAM_CODEC = StreamCodec.composite(
                TEXT, Step::text, ByteBufCodecs.VAR_INT, Step::done, ByteBufCodecs.VAR_INT, Step::count, ByteBufCodecs.BOOL, Step::now, ByteBufCodecs.BOOL, Step::given, Step::new);

        public boolean finished() {
            return done >= count;
        }
    }

    /** What a merchant of {@code faction} has for {@code player}. */
    public static List<CommissionView> build(ServerPlayer player, ResourceLocation faction) {
        List<CommissionView> out = new ArrayList<>();
        for (ResourceLocation id : Commissions.offered(player, faction)) {
            Commission.LOADER.get(id).ifPresent(c -> out.add(of(player, id, c)));
        }
        return out;
    }

    /** What {@code player} has taken on, of all merchants. */
    public static List<CommissionView> taken(ServerPlayer player) {
        List<CommissionView> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Commission> e : Commissions.taken(player).entrySet()) out.add(of(player, e.getKey(), e.getValue()));
        return out;
    }

    private static CommissionView of(ServerPlayer player, ResourceLocation id, Commission c) {
        Optional<Component> kind = c.promotes() > 0 ? Optional.of(Component.translatable("apoc_trade.commission.promotion", c.promotes()))
                : c.offer().pool().flatMap(Pool.LOADER::get).flatMap(Pool::name);
        List<ShelfView.RewardLine> rewards = new ArrayList<>();
        c.reward().ifPresent(r -> ShelfView.rewardLines(r, rewards));
        if (c.trust() > 0) {
            rewards.add(new ShelfView.RewardLine(new ItemStack(Items.PAPER),
                    Component.translatable("apoc_trade.commission.trust", Trust.name(c.faction()), c.trust())));
        }
        Optional<Place> place = c.where();
        boolean accepted = Commissions.accepted(player, id);
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < c.goals().size(); i++) {
            Goal g = c.goals().get(i);
            steps.add(new Step(g.describe(player, place), Commissions.progress(player, id, c, i), g.count(), Commissions.reached(player, id, c, i), Commissions.given(player, id, c, i)));
        }
        Optional<Component> wanting = Commissions.wanting(player, id, c);
        return new CommissionView(id, c.title(), Commissions.takenBy(c), kind, c.text(), place.flatMap(p -> where(player, id, p, accepted)), steps, accepted, wanting.isEmpty(),
                Commissions.canHandIn(player, id, c) ? Optional.empty() : wanting, rewards);
    }

    /** Of one not taken on, where the one is they would be sent to. */
    private static Optional<Component> where(ServerPlayer player, ResourceLocation id, Place place, boolean accepted) {
        Optional<Site> site = accepted ? Commissions.site(player, id) : Places.find(player.server, place);
        return site.map(s -> Bearings.to(player, place, s));
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, CommissionView> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeResourceLocation(v.id);
                TEXT.encode(buf, v.title);
                TEXT.encode(buf, v.giver);
                writeOptional(buf, v.kind);
                writeOptional(buf, v.text);
                writeOptional(buf, v.where);
                buf.writeVarInt(v.steps.size());
                for (Step s : v.steps) Step.STREAM_CODEC.encode(buf, s);
                buf.writeBoolean(v.accepted);
                buf.writeBoolean(v.ready);
                writeOptional(buf, v.wanting);
                buf.writeVarInt(v.rewards.size());
                for (ShelfView.RewardLine r : v.rewards) ShelfView.RewardLine.STREAM_CODEC.encode(buf, r);
            },
            buf -> {
                ResourceLocation id = buf.readResourceLocation();
                Component title = TEXT.decode(buf), giver = TEXT.decode(buf);
                Optional<Component> kind = readOptional(buf), text = readOptional(buf), where = readOptional(buf);
                List<Step> steps = new ArrayList<>();
                for (int n = buf.readVarInt(); n > 0; n--) steps.add(Step.STREAM_CODEC.decode(buf));
                boolean accepted = buf.readBoolean(), ready = buf.readBoolean();
                Optional<Component> wanting = readOptional(buf);
                List<ShelfView.RewardLine> rewards = new ArrayList<>();
                for (int n = buf.readVarInt(); n > 0; n--) rewards.add(ShelfView.RewardLine.STREAM_CODEC.decode(buf));
                return new CommissionView(id, title, giver, kind, text, where, steps, accepted, ready, wanting, rewards);
            });

    private static void writeOptional(RegistryFriendlyByteBuf buf, Optional<Component> text) {
        buf.writeBoolean(text.isPresent());
        text.ifPresent(t -> TEXT.encode(buf, t));
    }

    private static Optional<Component> readOptional(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? Optional.of(TEXT.decode(buf)) : Optional.empty();
    }
}
