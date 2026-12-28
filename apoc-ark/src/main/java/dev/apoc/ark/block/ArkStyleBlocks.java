package dev.apoc.ark.block;

import dev.apoc.ark.ApocArk;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GlazedTerracottaBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The hull materials, in building-tab order with each cut beside its full block. */
public final class ArkStyleBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);

    public static final DeferredBlock<Block> IVORY_PANEL = BLOCKS.registerSimpleBlock("ark_ivory_panel", masonry(MapColor.QUARTZ));
    public static final DeferredBlock<StairBlock> IVORY_PANEL_STAIRS = BLOCKS.register("ark_ivory_panel_stairs",
            () -> new StairBlock(IVORY_PANEL.get().defaultBlockState(), masonry(MapColor.QUARTZ)));
    public static final DeferredBlock<SlabBlock> IVORY_PANEL_SLAB = BLOCKS.register("ark_ivory_panel_slab",
            () -> new SlabBlock(masonry(MapColor.QUARTZ)));
    public static final DeferredBlock<Block> IVORY_PANEL_TRIMMED = BLOCKS.registerSimpleBlock("ark_ivory_panel_trimmed", masonry(MapColor.QUARTZ));
    public static final DeferredBlock<Block> RUNE_PANEL = BLOCKS.registerSimpleBlock("ark_rune_panel",
            masonry(MapColor.QUARTZ).lightLevel(state -> 6));
    public static final DeferredBlock<Block> STONE_TILES = BLOCKS.registerSimpleBlock("ark_stone_tiles", masonry(MapColor.TERRACOTTA_WHITE));
    public static final DeferredBlock<StairBlock> STONE_TILES_STAIRS = BLOCKS.register("ark_stone_tiles_stairs",
            () -> new StairBlock(STONE_TILES.get().defaultBlockState(), masonry(MapColor.TERRACOTTA_WHITE)));
    public static final DeferredBlock<SlabBlock> STONE_TILES_SLAB = BLOCKS.register("ark_stone_tiles_slab",
            () -> new SlabBlock(masonry(MapColor.TERRACOTTA_WHITE)));
    // Like patterned terracotta, the inlay turns with the builder so the guide can run along either axis.
    public static final DeferredBlock<GlazedTerracottaBlock> STONE_TILES_INLAID = BLOCKS.register("ark_stone_tiles_inlaid",
            () -> new GlazedTerracottaBlock(masonry(MapColor.TERRACOTTA_WHITE)));
    public static final DeferredBlock<GlazedTerracottaBlock> STONE_TILES_CORNER = BLOCKS.register("ark_stone_tiles_corner",
            () -> new GlazedTerracottaBlock(masonry(MapColor.TERRACOTTA_WHITE)));
    public static final DeferredBlock<Block> COMPASS_TILES = BLOCKS.registerSimpleBlock("ark_compass_tiles",
            masonry(MapColor.TERRACOTTA_WHITE).lightLevel(state -> 6));
    public static final DeferredBlock<Block> POLISHED_STONE = BLOCKS.registerSimpleBlock("ark_polished_stone", masonry(MapColor.TERRACOTTA_WHITE));
    public static final DeferredBlock<SlabBlock> POLISHED_STONE_SLAB = BLOCKS.register("ark_polished_stone_slab",
            () -> new SlabBlock(masonry(MapColor.TERRACOTTA_WHITE)));
    public static final DeferredBlock<Block> GRAPHITE_FRAME = BLOCKS.registerSimpleBlock("ark_graphite_frame",
            masonry(MapColor.COLOR_GRAY).sound(SoundType.METAL));
    public static final DeferredBlock<ArkPillarBlock> PILLAR = BLOCKS.register("ark_pillar",
            () -> new ArkPillarBlock(masonry(MapColor.QUARTZ)));
    public static final DeferredBlock<TransparentBlock> GLASS = BLOCKS.register("ark_glass", () -> new TransparentBlock(glass()));
    // A half turn exchanges the two shoulders of a three-block fanlight.
    public static final DeferredBlock<ArkArchBlock> ARCH_SHOULDER = BLOCKS.register("ark_arch_shoulder",
            () -> new ArkArchBlock(glass().requiresCorrectToolForDrops()));
    public static final DeferredBlock<ArkArchBlock> ARCH_KEYSTONE = BLOCKS.register("ark_arch_keystone",
            () -> new ArkArchBlock(glass().requiresCorrectToolForDrops()));
    public static final DeferredBlock<IronBarsBlock> GLASS_PANE = BLOCKS.register("ark_glass_pane", () -> new IronBarsBlock(glass()));
    public static final DeferredBlock<IronBarsBlock> RAILING = BLOCKS.register("ark_railing",
            () -> new IronBarsBlock(masonry(MapColor.GOLD).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ArkLightPanelBlock> LIGHT_PANEL = BLOCKS.register("ark_light_panel",
            () -> new ArkLightPanelBlock(masonry(MapColor.QUARTZ).lightLevel(state -> 15)));
    public static final DeferredBlock<ArkLampBlock> LAMP = BLOCKS.register("ark_lamp",
            () -> new ArkLampBlock(masonry(MapColor.QUARTZ).noOcclusion().lightLevel(state -> 14)));
    public static final DeferredBlock<Block> HAZARD_FLOOR = BLOCKS.registerSimpleBlock("ark_hazard_floor",
            masonry(MapColor.COLOR_GRAY).sound(SoundType.METAL));

    public static final DeferredBlock<Block> BRIDGE_MARBLE = BLOCKS.registerSimpleBlock("bridge_marble", masonry(MapColor.QUARTZ));
    public static final DeferredBlock<BridgeDetail> BRIDGE_BORDER = BLOCKS.register("bridge_border",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion()));
    public static final DeferredBlock<Block> BRIDGE_COFFER = BLOCKS.registerSimpleBlock("bridge_coffer", masonry(MapColor.QUARTZ));
    public static final DeferredBlock<BridgeDetail> BRIDGE_BEAM = BLOCKS.register("bridge_beam",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion().lightLevel(s -> 15)));
    public static final DeferredBlock<BridgeDetail> BRIDGE_CHAIR = BLOCKS.register("bridge_chair",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion()));
    public static final DeferredBlock<BridgeDetail> BRIDGE_RAIL = BLOCKS.register("bridge_rail",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion()));
    public static final DeferredBlock<BridgeDetail> BRIDGE_WINDOW = BLOCKS.register("bridge_window",
            () -> new BridgeDetail(glass()));
    public static final DeferredBlock<BridgeDetail> BRIDGE_VAULT = BLOCKS.register("bridge_vault",
            () -> new BridgeDetail(glass()));
    public static final DeferredBlock<BridgeDetail> BRIDGE_PIER = BLOCKS.register("bridge_pier",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion().lightLevel(s -> 9)));
    public static final DeferredBlock<BridgeDetail> BRIDGE_DIAL = BLOCKS.register("bridge_dial",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion().lightLevel(s -> 15)));

    public static final DeferredBlock<BridgeDetail> BRIDGE_CHAMFER = BLOCKS.register("bridge_chamfer",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion()));
    public static final DeferredBlock<BridgeDetail> BRIDGE_ARMS = BLOCKS.register("bridge_arms",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion().lightLevel(s -> 11)));
    public static final DeferredBlock<BridgeDetail> BRIDGE_FASCIA = BLOCKS.register("bridge_fascia",
            () -> new BridgeDetail(masonry(MapColor.QUARTZ).noOcclusion()));

    public static final List<DeferredBlock<? extends Block>> BUILDING_BLOCKS = List.of(
            IVORY_PANEL, IVORY_PANEL_STAIRS, IVORY_PANEL_SLAB, IVORY_PANEL_TRIMMED, RUNE_PANEL,
            STONE_TILES, STONE_TILES_STAIRS, STONE_TILES_SLAB, STONE_TILES_INLAID, STONE_TILES_CORNER, COMPASS_TILES,
            POLISHED_STONE, POLISHED_STONE_SLAB, GRAPHITE_FRAME, PILLAR, GLASS, ARCH_SHOULDER, ARCH_KEYSTONE,
            GLASS_PANE, RAILING, LIGHT_PANEL, LAMP, HAZARD_FLOOR,
            BRIDGE_MARBLE, BRIDGE_BORDER, BRIDGE_COFFER, BRIDGE_BEAM, BRIDGE_CHAIR, BRIDGE_RAIL,
            BRIDGE_WINDOW, BRIDGE_VAULT, BRIDGE_PIER, BRIDGE_DIAL, BRIDGE_CHAMFER, BRIDGE_ARMS, BRIDGE_FASCIA);

    private ArkStyleBlocks() {}

    private static BlockBehaviour.Properties masonry(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(2.5f, 6f).requiresCorrectToolForDrops().sound(SoundType.STONE);
    }

    private static BlockBehaviour.Properties glass() {
        return BlockBehaviour.Properties.of().strength(0.3f).sound(SoundType.GLASS).noOcclusion()
                .isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)
                .isRedstoneConductor((state, level, pos) -> false).isValidSpawn((state, level, pos, type) -> false);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
