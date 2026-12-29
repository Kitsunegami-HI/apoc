package dev.apoc.ark.item;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.Machinery;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.cabin.CabinDesign;
import dev.apoc.ark.cabin.CabinLayout;
import java.util.EnumMap;
import java.util.Map;
import dev.apoc.ark.block.ArkStyleBlocks;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** apoc-ark's items. */
public final class ArkItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocArk.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocArk.MODID);
    public static final Supplier<CreativeModeTab> ARK_BUILDING = TABS.register("ark_building", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.apoc_ark.ark_building"))
            .icon(() -> ArkStyleBlocks.RUNE_PANEL.get().asItem().getDefaultInstance())
            .displayItems((params, output) -> ArkStyleBlocks.BUILDING_BLOCKS.forEach(block -> output.accept(block.get())))
            .build());

    public static final DeferredItem<ArkBeaconItem> ARK_BEACON = ITEMS.register("ark_beacon",
            () -> new ArkBeaconItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    /** Places both halves of the pod, like a door. */
    public static final DeferredItem<BlockItem> LANDING_POD = ITEMS.register("landing_pod",
            () -> new DoubleHighBlockItem(ArkBlocks.LANDING_POD.get(), new Item.Properties()));
    public static final DeferredItem<BlockItem> LANDING_POD_BASE = ITEMS.registerSimpleBlockItem(ArkBlocks.LANDING_POD_BASE);
    public static final DeferredItem<BlockItem> WAREHOUSE_CABINET = ITEMS.registerSimpleBlockItem(ArkBlocks.WAREHOUSE_CABINET);
    public static final DeferredItem<BlockItem> DELIVERY_MACHINE = ITEMS.registerSimpleBlockItem(ArkBlocks.DELIVERY_MACHINE);
    public static final DeferredItem<BlockItem> FERRY_DESK = ITEMS.registerSimpleBlockItem(ArkBlocks.FERRY_DESK);
    public static final DeferredItem<BlockItem> BRIDGE_CONSOLE = ITEMS.registerSimpleBlockItem(ArkBlocks.BRIDGE_CONSOLE);
    public static final DeferredItem<BlockItem> CHART_TABLE = ITEMS.registerSimpleBlockItem(ArkBlocks.CHART_TABLE);
    public static final DeferredItem<BlockItem> RECOVERY_POD = ITEMS.registerSimpleBlockItem(ArkBlocks.RECOVERY_POD);
    public static final DeferredItem<BlockItem> CABIN_LIFT = ITEMS.registerSimpleBlockItem(ArkBlocks.CABIN_LIFT);
    public static final DeferredItem<BlockItem> REPAIR_STATION = ITEMS.registerSimpleBlockItem(ArkBlocks.REPAIR_STATION);
    /** The ark's fuel ({@code #apoc_ark:fuel}): used on the chart table, it goes into the tank. */
    public static final DeferredItem<Item> FUEL_CANISTER = ITEMS.registerSimpleItem("fuel_canister", new Item.Properties().stacksTo(16));
    /** Used up by a landing pod launched for a point of the player's choosing ({@code PodLaunches}). */
    public static final DeferredItem<Item> DROP_POD = ITEMS.registerSimpleItem("drop_pod");
    /** A cabin boat ({@code CabinBoat}), as the mechanic sells her. */
    public static final DeferredItem<BoatKeyItem> BOAT_KEY = ITEMS.register("boat_key", () -> new BoatKeyItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final Map<CabinDesign, DeferredItem<Item>> PATTERNS = patterns();

    private static Map<CabinDesign, DeferredItem<Item>> patterns() {
        Map<CabinDesign, DeferredItem<Item>> patterns = new EnumMap<>(CabinDesign.class);
        for (CabinDesign d : CabinDesign.values()) {
            if (d.pattern) patterns.put(d, ITEMS.registerSimpleItem("cabin_" + d.id(), new Item.Properties().rarity(Rarity.UNCOMMON)));
        }
        return Map.copyOf(patterns);
    }

    public static final DeferredItem<Item> CABIN_PERMIT = ITEMS.registerSimpleItem("cabin_permit", new Item.Properties().rarity(Rarity.RARE));
    public static final Map<CabinLayout, DeferredItem<Item>> BLUEPRINTS = Map.of(
            CabinLayout.LIBRARY, ITEMS.registerSimpleItem("cabin_library", new Item.Properties().rarity(Rarity.RARE)),
            CabinLayout.PALACE, ITEMS.registerSimpleItem("cabin_palace", new Item.Properties().rarity(Rarity.RARE)));

    private ArkItems() {}

    public static void register(IEventBus modBus) {
        ArkStyleBlocks.BUILDING_BLOCKS.forEach(ITEMS::registerSimpleBlockItem);
        ITEMS.registerSimpleBlockItem(Machinery.MAIN_GUN);
        ITEMS.registerSimpleBlockItem(Machinery.ENGINE);
        ITEMS.registerSimpleBlockItem(Machinery.THRUSTER);
        ITEMS.register(modBus);
        TABS.register(modBus);
        modBus.addListener(ArkItems::addToTabs);
    }

    private static void addToTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(DROP_POD);
            event.accept(BOAT_KEY);
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) event.accept(FUEL_CANISTER);
        // A testing tool and fixtures for builders: in the operator items tab, not the survival ones.
        if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
            event.accept(ARK_BEACON);
            event.accept(LANDING_POD);
            event.accept(LANDING_POD_BASE);
            event.accept(WAREHOUSE_CABINET);
            event.accept(DELIVERY_MACHINE);
            event.accept(FERRY_DESK);
            event.accept(CHART_TABLE);
            event.accept(BRIDGE_CONSOLE);
            event.accept(Machinery.MAIN_GUN.get());
            event.accept(Machinery.ENGINE.get());
            event.accept(Machinery.THRUSTER.get());
            event.accept(CABIN_LIFT);
            event.accept(RECOVERY_POD);
            event.accept(REPAIR_STATION);
        }
    }
}
