package dev.apoc.trade;

import dev.apoc.trade.bounty.Bounty;
import dev.apoc.trade.buyback.BuybackList;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.Pool;
import dev.apoc.trade.merchant.MerchantProfile;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.research.Unlock;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.value.ValueTable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * apoc-trade's data-pack folders, each read with the lib's {@code CodecJsonLoader} ({@code neoforge:conditions} honoured,
 * /reload reads them again). The formats are in the design doc, trade chapter.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class TradeData {
    private TradeData() {}

    @SubscribeEvent
    static void addLoaders(AddReloadListenerEvent event) {
        event.addListener(RecyclerProfile.LOADER);
        event.addListener(Shelf.LOADER);
        event.addListener(MerchantProfile.LOADER);
        event.addListener(Faction.LOADER);
        event.addListener(Place.LOADER);
        event.addListener(Pool.LOADER);
        event.addListener(Commission.LOADER);
        event.addListener(BuybackList.LOADER);
        event.addListener(Unlock.LOADER);
        event.addListener(Bounty.LOADER);
        event.addListener(ValueTable.LOADER);
    }
}
