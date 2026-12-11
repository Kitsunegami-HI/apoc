package dev.apoc.trade.service;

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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * A service a merchant could do now to something the player has.
 *
 * @param service its id
 * @param slot    where the thing is in the player's inventory, worn and in the off hand too
 * @param outcome what will come of it
 * @param costs   {@code price}, and what the player has of it
 * @param wanting why it cannot be paid
 */
public record ServiceView(String service, int slot, List<Component> outcome, long price, List<ShelfView.CostLine> costs, Optional<Component> wanting) {
    /** What merchants offering {@code services} could do for {@code player}, one service after another. */
    public static List<ServiceView> build(ServerPlayer player, List<MerchantService> services) {
        List<ServiceView> out = new ArrayList<>();
        Inventory inv = player.getInventory();
        for (MerchantService service : services) {
            for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                ItemStack stack = inv.getItem(slot);
                if (!service.applies(stack)) continue;
                long price = service.price(stack);
                ShelfView.Price paying = ShelfView.price(player, Service.costs(price));
                out.add(new ServiceView(service.id(), slot, service.outcome(stack), price, paying.lines(), paying.reason()));
            }
        }
        return out;
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, ServiceView> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ServiceView::service,
            ByteBufCodecs.VAR_INT, ServiceView::slot,
            ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list()), ServiceView::outcome,
            ByteBufCodecs.VAR_LONG, ServiceView::price,
            ShelfView.CostLine.STREAM_CODEC.apply(ByteBufCodecs.list()), ServiceView::costs,
            ByteBufCodecs.optional(ComponentSerialization.TRUSTED_STREAM_CODEC), ServiceView::wanting,
            ServiceView::new);
}
