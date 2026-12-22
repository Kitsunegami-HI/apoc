package dev.apoc.companion.compat.trade;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.trade.senryou.SenryouShop;
import dev.apoc.trade.senryou.SenryouTruckBlock;
import net.minecraft.server.level.ServerPlayer;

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

    /** Her stall is a truck, its box shut by its rear doors. */
    @Override
    public void letOut(CompanionEntity her) {
        SenryouTruckBlock.letOut(her.level(), her);
    }
}
