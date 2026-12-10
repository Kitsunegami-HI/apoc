package dev.apoc.trade.research;

import dev.apoc.trade.shelf.ShelfView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A research as a player sees it.
 *
 * @param gives   what it lets the player craft, and what comes along with it
 * @param doneAt  while it is under way: when it is done, on the server's clock
 * @param done    the player has it
 * @param wanting why it cannot be begun now
 */
public record ResearchView(ResourceLocation id, Component title, Optional<Component> text, List<ShelfView.RewardLine> gives,
                           List<ShelfView.CostLine> costs, int minutes, Optional<Long> doneAt, boolean done, Optional<Component> wanting) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> OPTIONAL_TEXT = ByteBufCodecs.optional(TEXT);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ShelfView.RewardLine>> REWARDS = ShelfView.RewardLine.STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ShelfView.CostLine>> COSTS = ShelfView.CostLine.STREAM_CODEC.apply(ByteBufCodecs.list());

    /** What the merchants of {@code faction} research: what is under way first, what is done last. */
    public static List<ResearchView> build(ServerPlayer player, ResourceLocation faction) {
        List<ResearchView> out = new ArrayList<>();
        Unlock.LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> e.getValue().research()
                .filter(r -> r.faction().equals(faction)).ifPresent(r -> {
                    boolean begun = Unlocks.has(player, e.getKey()) || Unlocks.doneAt(player, e.getKey()).isPresent();
                    if (begun || r.openTo(player) || r.lockedReason().isPresent()) out.add(of(player, e.getKey(), e.getValue(), r));
                }));
        out.sort(Comparator.comparingInt(v -> v.done ? 2 : v.doneAt.isPresent() ? 0 : 1));
        return out;
    }

    private static ResearchView of(ServerPlayer player, ResourceLocation id, Unlock u, Unlock.Research r) {
        Set<Item> crafts = new LinkedHashSet<>();
        for (ResourceLocation recipe : u.recipes()) {
            player.server.getRecipeManager().byKey(recipe).ifPresent(h -> crafts.add(h.value().getResultItem(player.registryAccess()).getItem()));
        }
        List<ShelfView.RewardLine> gives = new ArrayList<>();
        crafts.forEach(item -> gives.add(new ShelfView.RewardLine(new ItemStack(item), item.getDescription())));
        u.reward().ifPresent(reward -> ShelfView.rewardLines(reward, gives));
        ShelfView.Price price = ShelfView.price(player, r.price());
        Optional<Component> wanting = !r.openTo(player) ? r.lockedReason()
                : Unlocks.busy(player, r.faction()) ? Optional.of(Component.translatable("apoc_trade.research.busy")) : price.reason();
        return new ResearchView(id, u.title(), u.text(), gives, price.lines(), r.minutes(), Unlocks.doneAt(player, id), Unlocks.has(player, id), wanting);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, ResearchView> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeResourceLocation(v.id);
                TEXT.encode(buf, v.title);
                OPTIONAL_TEXT.encode(buf, v.text);
                REWARDS.encode(buf, v.gives);
                COSTS.encode(buf, v.costs);
                buf.writeVarInt(v.minutes);
                buf.writeOptional(v.doneAt, (b, at) -> b.writeLong(at));
                buf.writeBoolean(v.done);
                OPTIONAL_TEXT.encode(buf, v.wanting);
            },
            buf -> new ResearchView(buf.readResourceLocation(), TEXT.decode(buf), OPTIONAL_TEXT.decode(buf), REWARDS.decode(buf), COSTS.decode(buf),
                    buf.readVarInt(), buf.readOptional(b -> b.readLong()), buf.readBoolean(), OPTIONAL_TEXT.decode(buf)));
}
