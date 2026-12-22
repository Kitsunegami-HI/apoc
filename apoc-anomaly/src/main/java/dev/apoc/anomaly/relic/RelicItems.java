package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.bolt.BoltItem;
import dev.apoc.anomaly.bolt.ThrownBolt;
import dev.apoc.anomaly.marker.Markers;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/** The relics, the bolt, and what each is when it is not in an inventory. */
public final class RelicItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocAnomaly.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocAnomaly.MODID);

    /** 辉光二十面体 */
    public static final DeferredItem<RelicItem> GLOW_ICOSAHEDRON = ITEMS.registerItem("glow_icosahedron", RelicItem::new, new Item.Properties().rarity(Rarity.EPIC));
    /** 瓶中黑云 */
    public static final DeferredItem<RelicItem> BOTTLED_CLOUD = ITEMS.registerItem("bottled_cloud", BottledCloudItem::new, new Item.Properties().rarity(Rarity.EPIC));
    /** 螺栓 */
    public static final DeferredItem<BoltItem> BOLT = ITEMS.registerItem("bolt", BoltItem::new);

    public static final Supplier<EntityType<LyingRelic>> LYING = ENTITIES.register("lying_relic",
            () -> EntityType.Builder.<LyingRelic>of(LyingRelic::new, MobCategory.MISC).sized(0.4f, 0.4f).eyeHeight(0.2f).fireImmune().clientTrackingRange(6).updateInterval(20)
                    .build("lying_relic"));
    public static final Supplier<EntityType<ThrownBolt>> THROWN_BOLT = ENTITIES.register("bolt",
            () -> EntityType.Builder.<ThrownBolt>of(ThrownBolt::new, MobCategory.MISC).sized(0.2f, 0.2f).clientTrackingRange(4).updateInterval(5).build("bolt"));

    private RelicItems() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((NewRegistryEvent event) -> event.register(RelicEffect.TYPES));
        modBus.addListener((RegisterDataMapTypesEvent event) -> event.register(Relic.MAP));
        Effects.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(RelicItems::tabs);
    }

    private static void tabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(BOLT.get());
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) ITEMS.getEntries().stream().map(Supplier::get).filter(i -> i instanceof RelicItem).forEach(event::accept);
        if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
            event.accept(Markers.ANOMALY_ITEM.get());
            event.accept(Markers.RELIC_ITEM.get());
        }
    }
}
