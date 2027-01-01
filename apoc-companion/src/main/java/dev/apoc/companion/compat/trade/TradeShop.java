package dev.apoc.companion.compat.trade;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.merchant.Stand;
import dev.apoc.trade.senryou.SenryouShop;
import dev.apoc.trade.senryou.SenryouTruckBlock;
import dev.apoc.trade.shelf.Restock;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.value.Values;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Her shop is apoc-trade's 千両屋 ({@link SenryouShop}): its shelf under her name, stocked as the stall where she keeps shop
 * is. Only touched with apoc-trade there ({@link Shopfront#get}); apoc-companion builds against it and does not ship it.
 */
public final class TradeShop implements Shopfront {
    private TradeShop() {}

    public static Shopfront create() {
        return new TradeShop();
    }

    @Override
    public boolean present() {
        return true;
    }

    @Override
    public void open(ServerPlayer player, CompanionEntity her) {
        SenryouShop.open(player, her.getDisplayName(), her.shopOr(her.blockPosition()), p -> Shopfront.dealing(p, her));
    }

    private static final ResourceLocation RESERVE = ApocTrade.id("reserve");

    @Override
    public void openReserve(ServerPlayer player, CompanionEntity her) {
        Stand.open(player, RESERVE, her.getDisplayName(), Restock.CLOCK, p -> Recruiting.atDesk(p, her));
    }

    @Override
    public int trust(ServerPlayer player) {
        return Trust.level(player, RESERVE);
    }

    @Override
    public Optional<Component> trustLine(ServerPlayer player) {
        long has = Trust.get(player.server).traded(player.getUUID(), RESERVE);
        int level = Trust.level(player, RESERVE);
        java.util.List<Long> steps = dev.apoc.trade.trust.Faction.LOADER.get(RESERVE).map(dev.apoc.trade.trust.Faction::trust).orElse(java.util.List.of());
        // Hers is earned in the field more than over the counter: not told as money.
        if (Trust.due(player, RESERVE) > 0 || level > steps.size()) return Trust.line(player, RESERVE);
        return Optional.of(Component.translatable("apoc_companion.reserve.trust", level, steps.get(level - 1) - has));
    }

    @Override
    public Optional<Component> broughtHome(ServerPlayer player, int trust, boolean alive) {
        int before = Trust.level(player, RESERVE);
        Trust.get(player.server).add(player.getUUID(), RESERVE, trust);
        Commissions.broughtHome(player, alive);
        Component risen = Trust.risen(player, RESERVE, before, Component.empty());
        return risen.getSiblings().isEmpty() ? Optional.empty() : Optional.of(risen.getSiblings().getLast());
    }

    @Override
    public double retail(ItemStack stack) {
        return Values.each(stack) * stack.getCount() * TradeConfig.rules().values().shelf();
    }

    /** Her stall is a truck, its box shut by its rear doors. */
    @Override
    public void letOut(CompanionEntity her) {
        SenryouTruckBlock.letOut(her.level(), her);
    }
}
