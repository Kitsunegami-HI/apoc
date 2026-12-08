package dev.apoc.ark.item;

import dev.apoc.ark.ApocArk;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** apoc-ark's items. */
public final class ArkItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocArk.MODID);

    public static final DeferredItem<ArkBeaconItem> ARK_BEACON = ITEMS.register("ark_beacon",
            () -> new ArkBeaconItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    private ArkItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(ArkItems::addToTabs);
    }

    private static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        // A testing tool: in the operator items tab, not the survival ones.
        if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) event.accept(ARK_BEACON);
    }
}
