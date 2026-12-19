package dev.apoc.trade.shelf;

import dev.apoc.trade.service.MerchantService;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * Who sells from a shelf, and how: the faction whose trust trading there earns, the list it buys by, what it does for
 * money, the name the screen goes by (the shelf's {@code title} if none), when the shelf restocks, and the merchant
 * standing there, if one does (a service done to people near him, a treatment, counts from him).
 */
public record Seller(Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services,
                     Optional<Component> title, Restock restock, Optional<Entity> merchant) {
    /** A shelf on its own: at a trade point, by the clock. */
    public static final Seller NONE = new Seller(Optional.empty(), Optional.empty(), List.of(), Optional.empty(), Restock.CLOCK, Optional.empty());

    /** A merchant's, by the clock, under the shelf's title; nobody standing there. */
    public static Seller of(Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services) {
        return new Seller(faction, buyback, services, Optional.empty(), Restock.CLOCK, Optional.empty());
    }

    /** {@code merchant}'s, by the clock, under the shelf's title. */
    public static Seller of(Optional<ResourceLocation> faction, Optional<ResourceLocation> buyback, List<MerchantService> services, Entity merchant) {
        return new Seller(faction, buyback, services, Optional.empty(), Restock.CLOCK, Optional.of(merchant));
    }
}
