package dev.apoc.trade.service;

import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * A service a merchant could do now to something the player has, or to someone.
 *
 * @param service its id
 * @param slot    where the thing is in the player's inventory, worn and in the off hand too; for a service done to
 *                someone ({@code who}), their entity id
 * @param outcome what will come of it
 * @param costs   {@code price}, and what the player has of it
 * @param wanting why it cannot be done or paid
 * @param who     whom it is done to, by name; empty for a thing
 * @param worn    the thing, where it is not in the inventory but worn in one of apoc-gear's slots; else empty
 */
public record ServiceView(String service, int slot, List<Component> outcome, long price, List<ShelfView.CostLine> costs, Optional<Component> wanting,
                          Optional<Component> who, ItemStack worn) {
    /** For a thing in the inventory, or for someone. */
    public ServiceView(String service, int slot, List<Component> outcome, long price, List<ShelfView.CostLine> costs, Optional<Component> wanting, Optional<Component> who) {
        this(service, slot, outcome, price, costs, wanting, who, ItemStack.EMPTY);
    }

    /** What {@code seller} could do for {@code player}, one service after another. */
    public static List<ServiceView> build(ServerPlayer player, Seller seller) {
        List<ServiceView> out = new ArrayList<>();
        for (MerchantService service : seller.services()) out.addAll(service.offers(player, seller));
        return out;
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> LINES = ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ShelfView.CostLine>> COSTS = ShelfView.CostLine.STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, Optional<Component>> TEXT = ByteBufCodecs.optional(ComponentSerialization.TRUSTED_STREAM_CODEC);

    public static final StreamCodec<RegistryFriendlyByteBuf, ServiceView> STREAM_CODEC = StreamCodec.of((buf, v) -> {
        ByteBufCodecs.STRING_UTF8.encode(buf, v.service());
        ByteBufCodecs.VAR_INT.encode(buf, v.slot());
        LINES.encode(buf, v.outcome());
        ByteBufCodecs.VAR_LONG.encode(buf, v.price());
        COSTS.encode(buf, v.costs());
        TEXT.encode(buf, v.wanting());
        TEXT.encode(buf, v.who());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, v.worn());
    }, buf -> new ServiceView(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), LINES.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
            COSTS.decode(buf), TEXT.decode(buf), TEXT.decode(buf), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)));
}
