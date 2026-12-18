package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.buyback.Arbitrage;
import dev.apoc.trade.buyback.Market;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.slf4j.Logger;

/**
 * Development only (not in the jar), for {@link CompanionScenes}' {@code shop} shots ({@code -PcompanionScenes=shop}, with
 * {@code -PcompanionWith=apoc-trade} and the mods her goods are of): what of apoc-trade they touch, so that nothing of it is
 * loaded in a run without apoc-trade. 千両屋 put down, her at her post; her shelf priced, line by line, in the log, and any
 * way to make money off the shelves; then her screen, her shop at tier one and at tier four, and selling to her.
 */
final class ShopScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static final ResourceLocation SHELF = ApocTrade.id("senryou"), FACTION = ApocTrade.id("senryou");

    private ShopScenes() {}

    /** Puts 千両屋 down with its nose to the north at {@code corner} (its template's corner), without its marker. */
    static void stall(ServerLevel level, BlockPos corner) {
        level.getStructureManager().get(ApocTrade.id("senryou_ya")).ifPresent(t -> t.placeInWorld(level, corner, corner,
                new StructurePlaceSettings().addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK), level.random, 2));
    }

    /** Her shelf as it is here, priced line by line, and what no shelf, list or recycler must allow: money from nothing. */
    static void audit(ServerPlayer player) {
        Shelf shelf = Shelf.LOADER.get(SHELF).orElse(null);
        if (shelf == null) {
            LOG.info("apoc-companion shop scenes: her shelf did not load");
            return;
        }
        LOG.info("apoc-companion shop scenes: her shelf has {} lines", shelf.offers().size());
        for (int i = 0; i < shelf.offers().size(); i++) {
            Shelf.Offer o = shelf.offers().get(i);
            long money = 0;
            for (Cost c : o.price()) money += c instanceof Costs.Money m ? m.amount() : 0;
            String tier = o.condition().map(Object::toString).orElse("tier 1");
            LOG.info("apoc-companion shop scenes: {} = {} ({} x{}, limit {}, chance {}, {})", shelf.key(i), money, o.goods(), o.multiplier().orElse(1.5),
                    o.limit().orElse(-1), o.chance().map(String::valueOf).orElse("-"), tier);
        }
        List<String> loops = Arbitrage.find(player.server, id -> true);
        LOG.info("apoc-companion shop scenes: {} ways to money from nothing{}", loops.size(), loops.isEmpty() ? "" : ": " + loops);
    }

    /** {@code player} with {@code money}, and {@code trust} of hers; her rare lines {@code rare}ly or always there. */
    static void customer(ServerPlayer player, long money, long trust, boolean rare) {
        Accounts accounts = Accounts.get(player.server);
        accounts.adjust(player.getUUID(), money - accounts.total(player.getUUID()));
        Trust t = Trust.get(player.server);
        t.add(player.getUUID(), FACTION, trust - t.traded(player.getUUID(), FACTION));
        Shelf.drawLots(rare ? (shelf, key, period) -> 0 : (shelf, key, period) -> 0.99);
        Market.get(player.server).clear();
    }

    /** Loot to sell: what the scavengers buy, and some they do not. */
    static void loot(ServerPlayer player) {
        var inv = player.getInventory();
        inv.clearContent();
        String[] what = {"minecraft:diamond", "apoc_raid:dog_tags", "apoc_raid:encrypted_drive", "apoc_raid:field_phone", "apoc_raid:radio_parts",
                "minecraft:emerald", "apoc_raid:scrap_wiring", "minecraft:dirt"};
        int[] count = {3, 6, 1, 2, 4, 5, 12, 20};
        for (int i = 0; i < what.length; i++) {
            var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(what[i])).orElse(Items.AIR);
            if (item != Items.AIR) inv.setItem(9 + i, new ItemStack(item, count[i]));
        }
    }

    /** Asks her to trade, as her screen's button does. */
    static void trade(ServerPlayer player, CompanionEntity her) {
        Shopfront.get().open(player, her);
    }

    // --- on the client, on the shop's screen

    /** Clicks along the tab row until tab {@code tab} is selected. */
    static void tab(int tab) {
        if (!(MC.screen instanceof UiScreen s)) return;
        TabBar bar = widget(s, TabBar.class);
        if (bar == null) return;
        for (int x = bar.getX() + 10; x < bar.getRight() - 10 && bar.selected() != tab; x += 4) bar.mouseClicked(x, bar.getY() + 4, 0);
    }

    /** Selects row {@code row} of the list. */
    static void row(int row) {
        if (!(MC.screen instanceof UiScreen s)) return;
        ScrollList<?> list = widget(s, ScrollList.class);
        if (list == null) return;
        UiSkin skin = UiSkin.get();
        double x = list.getX() + list.getWidth() / 3.0, y = list.getY() + skin.metric(UiSkin.HEADER_HEIGHT) + skin.rowHeight() * (row + 0.5);
        s.mouseClicked(x, y, 0);
        s.mouseReleased(x, y, 0);
    }

    /** Picks inventory slot {@code slot} in the grid, as the player would to sell it. */
    static void pick(int slot) {
        if (!(MC.screen instanceof UiScreen s)) return;
        ItemGrid grid = widget(s, ItemGrid.class);
        if (grid == null) return;
        Rect r = grid.cellRect(slot < 9 ? slot + 27 : slot - 9);
        s.mouseClicked(r.centreX(), r.centreY(), 0);
        s.mouseReleased(r.centreX(), r.centreY(), 0);
    }

    private static <T> T widget(UiScreen s, Class<T> type) {
        for (GuiEventListener w : s.children()) if (type.isInstance(w)) return type.cast(w);
        return null;
    }
}
