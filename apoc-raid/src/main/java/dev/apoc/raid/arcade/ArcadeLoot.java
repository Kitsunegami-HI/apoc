package dev.apoc.raid.arcade;

import dev.apoc.raid.ApocRaid;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers playable mini-game treasures: "The World" 2009 PSP handheld console and the Neon Pachinko Parlor Machine.
 */
public final class ArcadeLoot {
    public static final ResourceLocation CONSOLE_ACTION = ApocRaid.id("console_play");
    public static final ResourceLocation PACHINKO_ACTION = ApocRaid.id("pachinko_play");
    public static final ResourceLocation PACHINKO_WALLET_REASON = ApocRaid.id("pachinko");

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocRaid.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);

    public static final Supplier<DataComponentType<PocketWorldData>> POCKET_WORLD = COMPONENTS.register("pocket_world",
            () -> DataComponentType.<PocketWorldData>builder()
                    .persistent(PocketWorldData.CODEC)
                    .networkSynchronized(PocketWorldData.STREAM_CODEC)
                    .build());

    public static final DeferredBlock<TheWorldConsoleBlock> CONSOLE_BLOCK = BLOCKS.register("the_world_console", TheWorldConsoleBlock::new);
    public static final DeferredItem<TheWorldConsoleItem> CONSOLE_ITEM = ITEMS.register("the_world_console",
            () -> new TheWorldConsoleItem(CONSOLE_BLOCK.get(), new Item.Properties().rarity(Rarity.EPIC).stacksTo(1)));
    public static final Supplier<BlockEntityType<TheWorldConsoleBlockEntity>> CONSOLE_BE = BLOCK_ENTITIES.register("the_world_console",
            () -> BlockEntityType.Builder.of(TheWorldConsoleBlockEntity::new, CONSOLE_BLOCK.get()).build(null));

    public static final DeferredBlock<PachinkoBlock> PACHINKO_BLOCK = BLOCKS.register("pachinko_machine", PachinkoBlock::new);
    public static final DeferredItem<PachinkoItem> PACHINKO_ITEM = ITEMS.register("pachinko_machine",
            () -> new PachinkoItem(PACHINKO_BLOCK.get(), new Item.Properties().rarity(Rarity.EPIC).stacksTo(1)));
    public static final Supplier<BlockEntityType<PachinkoBlockEntity>> PACHINKO_BE = BLOCK_ENTITIES.register("pachinko_machine",
            () -> BlockEntityType.Builder.of(PachinkoBlockEntity::new, PACHINKO_BLOCK.get()).build(null));

    private ArcadeLoot() {}

    public static void register(IEventBus modBus) {
        ArcadeSession.register(modBus);
        COMPONENTS.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(ArcadeLoot::addToCreativeTab);
        modBus.addListener(ArcadePayloads::register);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(CONSOLE_ITEM.get());
            event.accept(PACHINKO_ITEM.get());
        }
    }
}
