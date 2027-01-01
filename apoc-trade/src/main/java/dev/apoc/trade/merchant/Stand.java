package dev.apoc.trade.merchant;

import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.shelf.Restock;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfMenu;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * A merchant's shop kept by somebody who is no {@link Merchant}: what it sells, whose trust it earns, what it buys and does
 * are still a {@link MerchantProfile}'s. 千両屋 is one, the reserve's desk another; both are kept by apoc-companion's.
 */
public final class Stand {
    private Stand() {}

    /**
     * Opens the shop of {@code profile} for {@code player} under {@code title}, restocked as {@code restock} says, while
     * {@code valid}. False if the data packs have no such profile.
     */
    public static boolean open(ServerPlayer player, ResourceLocation profile, Component title, Restock restock, Predicate<ServerPlayer> valid) {
        MerchantProfile of = MerchantProfile.LOADER.get(profile).orElse(null);
        if (of == null) return false;
        ShelfMenu.open(player, of.shelf(), new Seller(of.faction(), of.buyback(), of.services().stream().filter(MerchantService::available).toList(),
                Optional.of(title), restock, Optional.empty()), valid);
        return true;
    }
}
