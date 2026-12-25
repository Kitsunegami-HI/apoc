package dev.apoc.trade.point;

import dev.apoc.trade.ApocTrade;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The icons trade point screens are drawn with, as items of apoc-trade's own ({@code apoc_trade:icon_<name>}), drawn in
 * the money's look, the scrip (design doc, decision 34). Because they are registered items, a client needs apoc-trade
 * installed to join. They only ever sit in a screen's locked slots: no creative tab lists them, and the common tag
 * {@code c:hidden_from_recipe_viewers} keeps them out of JEI and the like.
 *
 * <p>Textures: {@code assets/apoc_trade/textures/item/icon_<name>.png} (16×16), drawn by tools/art; models:
 * {@code assets/apoc_trade/models/item/icon_<name>.json}.
 */
public enum TradeIcon implements ItemLike {
    /** The player's balance. */
    BALANCE("balance"),
    /** The recycler's sell button, when something would sell. */
    SELL("sell"),
    /** The recycler's daily cap. */
    INFO("info"),
    /** Something that cannot be paid or sold here: the sell button with nothing to sell or the cap reached. */
    UNAVAILABLE("unavailable"),
    /** The time to a shelf's next restock. */
    RESTOCK("restock"),
    PREVIOUS("previous"),
    NEXT("next"),
    /** A point whose shelf or recycler profile is not in the loaded data. */
    MISSING("missing"),
    /** The gaps between buttons. */
    FILLER("filler"),
    /** The trade point itself: the screen's emblem. */
    POINT("point"),
    /** Something to look into, floating at a commission's spot. */
    INSPECT("inspect"),
    /** Somewhere to leave a mark, floating there. */
    MARK("mark");

    private final String name;
    private final DeferredItem<Item> item;

    TradeIcon(String name) {
        this.name = name;
        this.item = Registry.ITEMS.registerSimpleItem("icon_" + name, new Item.Properties().stacksTo(1));
    }

    /** The icon's name in tools/art ({@code balance}, {@code sell}…). */
    public String iconName() {
        return name;
    }

    /** The item's id, {@code apoc_trade:icon_<name>}. */
    public ResourceLocation id() {
        return item.getId();
    }

    @Override
    public Item asItem() {
        return item.get();
    }

    /** Registers the icon items; from the mod constructor. */
    public static void register(IEventBus modBus) {
        // Touching values() builds every constant, and with it every item, before the register is handed to the bus.
        if (values().length == 0) throw new IllegalStateException("no trade icons");
        Registry.ITEMS.register(modBus);
    }

    private static final class Registry {
        static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocTrade.MODID);
    }
}
