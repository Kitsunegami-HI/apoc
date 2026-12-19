package dev.apoc.trade.shelf;

import dev.apoc.trade.service.MerchantService;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Who sells from a shelf, and how: the faction whose trust trading there earns, the list it buys by, what it does for
 * money, the name the screen goes by (the shelf's {@code title} if none) and when the shelf restocks.
 */
public record Seller(Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services,
                     Optional<Component> title, Restock restock) {
    /** A shelf on its own: at a trade point, by the clock. */
    public static final Seller NONE = new Seller(Optional.empty(), Optional.empty(), List.of(), Optional.empty(), Restock.CLOCK);

    /** A merchant's, by the clock, under the shelf's title. */
    public static Seller of(Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services) {
        return new Seller(faction, buyback, services, Optional.empty(), Restock.CLOCK);
    }
}
