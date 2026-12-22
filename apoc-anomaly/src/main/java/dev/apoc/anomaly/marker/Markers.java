package dev.apoc.anomaly.marker;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The markers building templates put anomalies and relics in with. */
public final class Markers {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocAnomaly.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocAnomaly.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocAnomaly.MODID);

    public static final DeferredBlock<MarkerBlock> ANOMALY = BLOCKS.register("anomaly_marker",
            () -> new MarkerBlock(unseen(), () -> Markers.ANOMALY_ITEM.get(), AnomalyMarkerBlockEntity::new));
    public static final DeferredItem<BlockItem> ANOMALY_ITEM = ITEMS.registerSimpleBlockItem(ANOMALY);
    public static final DeferredBlock<MarkerBlock> RELIC = BLOCKS.register("relic_marker",
            () -> new MarkerBlock(unseen(), () -> Markers.RELIC_ITEM.get(), RelicMarkerBlockEntity::new));
    public static final DeferredItem<BlockItem> RELIC_ITEM = ITEMS.registerSimpleBlockItem(RELIC);

    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<AnomalyMarkerBlockEntity>> ANOMALY_ENTITY = BLOCK_ENTITIES.register("anomaly_marker",
            () -> BlockEntityType.Builder.of(AnomalyMarkerBlockEntity::new, ANOMALY.get()).build(null));
    @SuppressWarnings("DataFlowIssue") // as above
    public static final Supplier<BlockEntityType<RelicMarkerBlockEntity>> RELIC_ENTITY = BLOCK_ENTITIES.register("relic_marker",
            () -> BlockEntityType.Builder.of(RelicMarkerBlockEntity::new, RELIC.get()).build(null));

    private Markers() {}

    private static BlockBehaviour.Properties unseen() {
        return BlockBehaviour.Properties.of().noCollission().replaceable().noOcclusion().strength(-1, 3_600_000).noLootTable();
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }
}
