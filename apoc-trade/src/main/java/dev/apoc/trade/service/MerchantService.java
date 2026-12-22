package dev.apoc.trade.service;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.shelf.Seller;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a merchant does for money: to a thing the player has ({@link ItemService}: a {@link Service}, {@link GunRepair};
 * {@link Insure}), or to someone ({@link Treat}).
 */
public interface MerchantService {
    /** The action posted as a {@link PlayerActionEvent} before a service. */
    ResourceLocation ACTION = ApocTrade.id("service");

    /** What it goes by: a merchant does no two of the same. */
    String id();

    /** Whether it is done at all, with the mods there are. */
    default boolean available() {
        return true;
    }

    /** What it could do for {@code player} at {@code seller}'s now: a row for each thing or person, by {@link ServiceView#slot}. */
    List<ServiceView> offers(ServerPlayer player, Seller seller);

    /**
     * Does it to what a row named ({@code slot}) at {@code seller}'s, for {@code expected} (what the screen showed); why
     * not, if not.
     */
    Optional<Component> serve(ServerPlayer player, Seller seller, int slot, long expected);

    /** What it was done to, once done: the thing, or who. */
    Component doneTo(ServerPlayer player, int slot);

    static Component title(String id) {
        return Component.translatable("apoc_trade.service." + id);
    }

    /** Why another mod will not have {@code player} served now ({@link #ACTION}), if it will not. */
    static Optional<Component> refused(ServerPlayer player) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (!check.isCanceled()) return Optional.empty();
        return Optional.of(Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused")));
    }
}
