package dev.apoc.trade.senryou;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.merchant.Stand;
import dev.apoc.trade.shelf.Restock;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * 千両屋's shop (design doc: the trader 千两; the lead, 2026-12-18 and 2026-12-19), which apoc-companion's 千两 keeps: right-
 * clicked, she shows her own screen, whose "trade" opens this ({@link #open}). The shop is always hers: the stall itself
 * sells nothing.
 *
 * <ul>
 *   <li>What she sells, how far she trusts a player and what she buys are her merchant profile, {@link #PROFILE}: her
 *   shelf, of four tiers, each a level of her faction's trust. Only spending at her shop earns it
 *   ({@code "spending_only"}): her trust stands for her favour until there is an affection system, which is to replace
 *   it. She buys by the scavengers' list, at their prices and in their market.</li>
 *   <li>Her stock goes with the stall: what was bought counts against the offers' limits for as long as she keeps shop
 *   at the same place ({@link Restock#stall}, by her post), and not with time. apoc-ark puts the stall down anew in each
 *   landing area, and her at her post in it; so each landing area she is stocked afresh, and her rare lines
 *   ({@code chance}) are rolled again.</li>
 * </ul>
 */
public final class SenryouShop {
    /** Her merchant profile: name, shelf, faction, buy-back list. */
    public static final ResourceLocation PROFILE = ApocTrade.id("senryou");

    private SenryouShop() {}

    /**
     * Opens her shop for {@code player}, from her: under {@code title} (her name), stocked as the stall where she keeps
     * shop, at {@code post}, while {@code valid}. False if the data packs have no profile for her.
     */
    public static boolean open(ServerPlayer player, Component title, BlockPos post, Predicate<ServerPlayer> valid) {
        return Stand.open(player, PROFILE, title, Restock.stall(GlobalPos.of(player.level().dimension(), post.immutable())), valid);
    }
}
