package dev.apoc.raid.nest;

import dev.apoc.raid.ApocRaid;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What nests are made of: the veins, the core, the marker that brings one, and their sounds. */
public final class Nesting {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocRaid.MODID);

    /** Breaks at a blow, gives nothing, and does not burn as wood does: fire is told of by {@link dev.apoc.lib.event.FireEvent}. */
    public static final DeferredBlock<VeinBlock> VEINS = BLOCKS.register("nest_veins",
            () -> new VeinBlock(BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM).noCollission().noOcclusion().strength(0.2f)
                    .sound(SoundType.HONEY_BLOCK).noLootTable().pushReaction(PushReaction.DESTROY)));
    public static final DeferredItem<BlockItem> VEINS_ITEM = ITEMS.registerSimpleBlockItem(VEINS);

    public static final DeferredBlock<NestMarkerBlock> MARKER = BLOCKS.register("nest_marker",
            () -> new NestMarkerBlock(BlockBehaviour.Properties.of().noCollission().replaceable().noOcclusion().strength(-1, 3_600_000).noLootTable()));
    public static final DeferredItem<BlockItem> MARKER_ITEM = ITEMS.registerSimpleBlockItem(MARKER);
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<NestMarkerBlockEntity>> MARKER_ENTITY = BLOCK_ENTITIES.register("nest_marker",
            () -> BlockEntityType.Builder.of(NestMarkerBlockEntity::new, MARKER.get()).build(null));

    /** Of no spawn cap's, and none of the director's. */
    public static final Supplier<EntityType<NestCore>> CORE = ENTITIES.register("nest_core",
            () -> EntityType.Builder.<NestCore>of(NestCore::new, MobCategory.MISC).sized(1, 0.9f).eyeHeight(0.5f).clientTrackingRange(8).updateInterval(10)
                    .build("nest_core"));

    public static final Supplier<SoundEvent> HEARTBEAT = sound("heartbeat"), SCREAM = sound("scream"), TEAR = sound("tear"), HURT = sound("hurt"),
            BURST = sound("burst");

    private Nesting() {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register("nest." + name, () -> SoundEvent.createVariableRangeEvent(ApocRaid.id("nest." + name)));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(CORE.get(), NestCore.attributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
                event.accept(MARKER_ITEM.get());
                event.accept(VEINS_ITEM.get());
            }
        });
    }
}
