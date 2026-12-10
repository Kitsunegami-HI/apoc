package dev.apoc.trade.commission;

import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A commission as a player sees it.
 *
 * @param kind     what sort it is, if not a plain one
 * @param task     what to do
 * @param progress how much of {@code goal} is done
 * @param wanting  why it cannot be handed in yet
 */
public record CommissionView(ResourceLocation id, Component title, Optional<Component> kind, Optional<Component> text, Component task,
                             int progress, int goal, boolean accepted, Optional<Component> wanting, List<ShelfView.RewardLine> rewards) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;

    public static List<CommissionView> build(ServerPlayer player, ResourceLocation faction) {
        List<CommissionView> out = new ArrayList<>();
        for (ResourceLocation id : Commissions.offered(player, faction)) {
            Commission.LOADER.get(id).ifPresent(c -> out.add(of(player, id, c)));
        }
        return out;
    }

    private static CommissionView of(ServerPlayer player, ResourceLocation id, Commission c) {
        Optional<Component> kind = c.daily() ? Optional.of(Component.translatable("apoc_trade.commission.daily"))
                : c.promotes() > 0 ? Optional.of(Component.translatable("apoc_trade.commission.promotion", c.promotes())) : Optional.empty();
        List<ShelfView.RewardLine> rewards = new ArrayList<>();
        c.reward().ifPresent(r -> ShelfView.rewardLines(r, rewards));
        if (c.trust() > 0) {
            rewards.add(new ShelfView.RewardLine(new ItemStack(Items.PAPER),
                    Component.translatable("apoc_trade.commission.trust", Trust.name(c.faction()), c.trust())));
        }
        return new CommissionView(id, c.title(), kind, c.text(), c.task().describe(player), Commissions.progress(player, id, c), c.task().goal(),
                Commissions.accepted(player, id), Commissions.wanting(player, id, c), rewards);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, CommissionView> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeResourceLocation(v.id);
                TEXT.encode(buf, v.title);
                writeOptional(buf, v.kind);
                writeOptional(buf, v.text);
                TEXT.encode(buf, v.task);
                buf.writeVarInt(v.progress);
                buf.writeVarInt(v.goal);
                buf.writeBoolean(v.accepted);
                writeOptional(buf, v.wanting);
                buf.writeVarInt(v.rewards.size());
                for (ShelfView.RewardLine r : v.rewards) {
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, r.icon());
                    TEXT.encode(buf, r.text());
                }
            },
            buf -> {
                ResourceLocation id = buf.readResourceLocation();
                Component title = TEXT.decode(buf);
                Optional<Component> kind = readOptional(buf);
                Optional<Component> text = readOptional(buf);
                Component task = TEXT.decode(buf);
                int progress = buf.readVarInt();
                int goal = buf.readVarInt();
                boolean accepted = buf.readBoolean();
                Optional<Component> wanting = readOptional(buf);
                List<ShelfView.RewardLine> rewards = new ArrayList<>();
                for (int n = buf.readVarInt(); n > 0; n--) {
                    rewards.add(new ShelfView.RewardLine(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), TEXT.decode(buf)));
                }
                return new CommissionView(id, title, kind, text, task, progress, goal, accepted, wanting, rewards);
            });

    private static void writeOptional(RegistryFriendlyByteBuf buf, Optional<Component> text) {
        buf.writeBoolean(text.isPresent());
        text.ifPresent(t -> TEXT.encode(buf, t));
    }

    private static Optional<Component> readOptional(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? Optional.of(TEXT.decode(buf)) : Optional.empty();
    }
}
